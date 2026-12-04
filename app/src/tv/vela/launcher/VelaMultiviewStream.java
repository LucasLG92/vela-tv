package tv.vela.launcher;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import java.util.List;
import java.util.Map;

/** One multiview tile. The board owns audio focus and calls the view on the main thread. */
final class VelaMultiviewStream extends FrameLayout implements AutoCloseable {
    interface Listener {
        void ready();
        void failed();
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SurfaceView surface;
    private final LiveTvData.Channel selected;
    private final boolean main;
    private final Listener listener;
    private final Runnable timeout = this::fail;
    private final TvSignalFallback.Progress progress = new TvSignalFallback.Progress();
    private ExoPlayer player;
    private Thread resolver;
    private boolean audible, ready, closed;
    private int starts;
    private double aspect;

    VelaMultiviewStream(Context context, LiveTvData.Channel channel, TvSignalFallback.Signal preferred,
                        boolean main, Listener listener) {
        super(context);
        this.selected = channel;
        this.main = main;
        this.listener = listener;
        setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(context);
        addView(surface, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));

        // Always defer the first event until the owner has installed this tile.
        ui.post(() -> {
            if (closed) return;
            ui.postDelayed(timeout, TvSignalFallback.START_TIMEOUT_MS);
            if (selected == null || selected.antenna()) fail();
            else if (preferred != null && LiveTvData.httpUrl(preferred.url)) start(preferred);
            else resolve(selected, null);
        });
    }

    private void resolve(LiveTvData.Channel variant, String skip) {
        Context context = getContext().getApplicationContext();
        resolver = new Thread(() -> {
            TvSignalFallback signals = new TvSignalFallback(variant);
            TvSignalFallback.Resolver source = ch -> {
                List<String> urls = ch.xtreamId.isEmpty() ? ch.streams : new XtreamClient(context).streams(ch);
                return VelaPlaybackPolicy.order(context, selected, ch, urls);
            };
            TvSignalFallback.Signal next = signals.next(source, true);
            if (next != null && next.url.equals(skip)) next = signals.next(source, true);
            if (Thread.currentThread().isInterrupted()) return;
            final TvSignalFallback.Signal result = next;
            ui.post(() -> {
                resolver = null;
                if (closed) return;
                if (result == null) fail();
                else start(result);
            });
        }, "Vela-Multiview-Source");
        resolver.start();
    }

    private void start(TvSignalFallback.Signal signal) {
        try {
            starts++;
            Context context = getContext();
            int bufferBytes = (main ? 4 : 2) * 1024 * 1024;
            DefaultLoadControl buffers = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1200, 4000, 350, 800)
                    .setTargetBufferBytes(bufferBytes).setPrioritizeTimeOverSizeThresholds(false).build();
            AudioAttributes audio = new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build();
            DefaultRenderersFactory renderers = new DefaultRenderersFactory(context).setEnableDecoderFallback(false);
            ExoPlayer current = new ExoPlayer.Builder(context, renderers)
                    .setLooper(ui.getLooper()).setAudioAttributes(audio, false)
                    .setPriority(C.PRIORITY_PLAYBACK_PRELOAD)
                    .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
                    .setUsePlatformDiagnostics(false).setLoadControl(buffers).build();
            player = current;
            current.setVolume(audible ? 1f : 0f);
            TrackSelectionParameters.Builder tracks = current.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
            if (!main) tracks.setMaxVideoSize(1280, 720).setMaxVideoBitrate(2_500_000);
            current.setTrackSelectionParameters(tracks.build());
            current.setVideoSurfaceView(surface);
            current.addListener(new Player.Listener() {
                @Override public void onVideoSizeChanged(VideoSize size) {
                    if (current != player || size.width <= 0 || size.height <= 0) return;
                    float ratio = size.pixelWidthHeightRatio;
                    aspect = (double) size.width / size.height * (Float.isFinite(ratio) && ratio > 0 ? ratio : 1);
                    requestLayout();
                }
                @Override public void onRenderedFirstFrame() {
                    if (current == player) markReady();
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    if (current != player || !playing) return;
                    Tracks active = current.getCurrentTracks();
                    if (active.isTypeSelected(C.TRACK_TYPE_AUDIO) && !active.containsType(C.TRACK_TYPE_VIDEO)) markReady();
                }
                @Override public void onPlaybackStateChanged(int state) {
                    if (current == player && state == Player.STATE_ENDED) fail();
                }
                @Override public void onPlayerError(PlaybackException error) {
                    if (current != player) return;
                    if (!ready && starts == 1 && alternateFormat(error)) {
                        releasePlayer();
                        resolve(signal.channel, signal.url);
                    } else fail();
                }
            });
            Map<String, String> headers = VelaStreamHeaders.transport(VelaStreamHeaders.forSignal(signal.channel, signal.url));
            DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                    .setUserAgent(headers.get("User-Agent")).setDefaultRequestProperties(headers)
                    .setConnectTimeoutMs(5000).setReadTimeoutMs(6000);
            DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(http).setLoadErrorHandlingPolicy(LOAD_ERRORS);
            current.setMediaSource(sources.createMediaSource(MediaItem.fromUri(signal.url)));
            current.prepare();
            current.play();
        } catch (RuntimeException unavailable) {
            fail();
        }
    }

    // One alternate URL can repair a missing or mislabelled format. A full account or exhausted
    // decoder ends this tile without opening any other connection or borrowing another engine.
    private static boolean alternateFormat(PlaybackException error) {
        return VelaDvrPlayer.classify(error) == VelaPlaybackRecovery.Failure.MISSING
                || error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                || error.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE;
    }

    private static final DefaultLoadErrorHandlingPolicy LOAD_ERRORS = new DefaultLoadErrorHandlingPolicy(1) {
        @Override public FallbackSelection getFallbackSelectionFor(FallbackOptions options, LoadErrorInfo info) {
            return null;
        }
        @Override public long getRetryDelayMsFor(LoadErrorInfo info) {
            if (info.errorCount > 1 || info.exception instanceof HttpDataSource.InvalidResponseCodeException
                    || super.getRetryDelayMsFor(info) == C.TIME_UNSET) return C.TIME_UNSET;
            return 1000;
        }
    };

    private void markReady() {
        if (closed || ready) return;
        ready = true;
        // Android 15+ can preserve rendering tiles when a new codec allocation would displace one.
        player.setPriority(C.PRIORITY_PLAYBACK);
        ui.removeCallbacks(timeout);
        progress.reset(SystemClock.elapsedRealtime(), progressToken());
        ui.postDelayed(watch, TvSignalFallback.CHECK_INTERVAL_MS);
        listener.ready();
    }

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (closed || player == null) return;
            if (progress.stalled(SystemClock.elapsedRealtime(), progressToken(), false)) fail();
            else ui.postDelayed(this, TvSignalFallback.CHECK_INTERVAL_MS);
        }
    };

    @Override protected void onMeasure(int width, int height) {
        super.onMeasure(width, height);
        if (aspect <= 0 || getMeasuredWidth() == 0 || getMeasuredHeight() == 0) return;
        int w = getMeasuredWidth(), h = getMeasuredHeight();
        if (w > h * aspect) w = Math.max(1, (int) Math.round(h * aspect));
        else h = Math.max(1, (int) Math.round(w / aspect));
        surface.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    void audible(boolean enabled) {
        if (closed || audible == enabled) return;
        audible = enabled;
        if (player != null) player.setVolume(enabled ? 1f : 0f);
    }

    boolean ready() { return ready; }
    float volume() { return player == null ? 0f : player.getVolume(); }
    long progressToken() {
        if (player == null) return 0;
        DecoderCounters video = player.getVideoDecoderCounters();
        if (video != null) {
            video.ensureUpdated();
            if (video.renderedOutputBufferCount > 0) return video.renderedOutputBufferCount;
        }
        return player.getCurrentPosition();
    }

    private void releasePlayer() {
        ExoPlayer old = player;
        player = null;
        if (old != null) old.release();
    }

    private void fail() {
        if (closed) return;
        close();
        listener.failed();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        ready = false;
        ui.removeCallbacksAndMessages(null);
        if (resolver != null) {
            resolver.interrupt();
            resolver = null;
        }
        releasePlayer();
    }
}
