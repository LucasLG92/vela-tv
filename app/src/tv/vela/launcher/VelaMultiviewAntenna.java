package tv.vela.launcher;

import android.content.Context;
import android.media.tv.TvContentRating;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/** One independently tuned, initially muted TV Input Framework session. */
final class VelaMultiviewAntenna extends VelaMultiview.Source {
    private static final long START_TIMEOUT_MS = 8500;
    private static final long RECOVERY_TIMEOUT_MS = 1800;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::fail;
    private final VelaMultiview.Listener listener;
    private final Runnable reportReady;
    private TvView tv;
    private boolean ready, closed;

    VelaMultiviewAntenna(Context context, LiveTvData.Channel channel, VelaMultiview.Listener listener) {
        super(context);
        this.listener = listener;
        reportReady = listener::ready;
        main.post(() -> tune(channel));
    }

    private static boolean playable(LiveTvData.Channel channel) {
        return channel != null && channel.providerId > 0 && channel.inputId != null
                && !channel.inputId.trim().isEmpty() && !channel.radio && !channel.locked;
    }

    static boolean compatible(LiveTvData.Channel primary, LiveTvData.Channel candidate) {
        return playable(primary) && playable(candidate) && primary.inputId.equals(candidate.inputId);
    }

    static int capacity(Context context, LiveTvData.Channel channel) {
        if (!playable(channel)) return 0;
        try {
            TvInputManager manager = (TvInputManager) context.getSystemService(Context.TV_INPUT_SERVICE);
            TvInputInfo info = manager == null ? null : manager.getTvInputInfo(channel.inputId);
            if (info == null || info.getType() != TvInputInfo.TYPE_TUNER) return 0;
            return Math.max(0, Math.min(4, info.getTunerCount()));
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    private void tune(LiveTvData.Channel channel) {
        if (!playable(channel)) {
            fail();
            return;
        }
        try {
            Uri uri = TvContract.buildChannelUri(channel.providerId);
            tv = new TvView(getContext());
            tv.setFocusable(false);
            tv.setFocusableInTouchMode(false);
            tv.setStreamVolume(0f);
            tv.setCallback(new TvView.TvInputCallback() {
                private boolean current(String input) {
                    return !closed && channel.inputId.equals(input);
                }

                @Override public void onVideoAvailable(String input) {
                    if (!current(input) || ready) return;
                    main.removeCallbacks(timeout);
                    ready = true;
                    main.post(reportReady);
                }

                @Override public void onVideoUnavailable(String input, int reason) {
                    if (!current(input)) return;
                    if (reason != TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING
                            && reason != TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING) {
                        fail();
                    } else if (ready) {
                        // Only the transition starts this deadline. Repeated buffering cannot extend it.
                        ready = false;
                        main.removeCallbacks(reportReady);
                        main.postDelayed(timeout, RECOVERY_TIMEOUT_MS);
                        audible(false);
                    }
                }

                @Override public void onConnectionFailed(String input) {
                    if (current(input)) fail();
                }

                @Override public void onDisconnected(String input) {
                    if (current(input)) fail();
                }

                @Override public void onContentBlocked(String input, TvContentRating rating) {
                    if (current(input)) fail();
                }

                @Override public void onChannelRetuned(String input, Uri actual) {
                    if (current(input) && !uri.equals(actual)) fail();
                }
            });
            addView(tv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            main.postDelayed(timeout, START_TIMEOUT_MS);
            tv.tune(channel.inputId, uri);
        } catch (RuntimeException unavailable) {
            fail();
        }
    }

    @Override boolean ready() {
        return ready;
    }

    @Override void audible(boolean enabled) {
        if (tv == null || closed) return;
        try {
            tv.setStreamVolume(enabled && ready ? 1f : 0f);
        } catch (RuntimeException unavailable) {
            fail();
        }
    }

    private void fail() {
        if (closed) return;
        close();
        main.post(listener::failed);
    }

    @Override public void close() {
        // A caller may also cancel a failure notification queued after session release.
        main.removeCallbacksAndMessages(null);
        closed = true;
        ready = false;
        TvView previous = tv;
        tv = null;
        if (previous == null) return;
        previous.setCallback(null);
        try {
            previous.reset();
        } catch (RuntimeException disconnected) {
            // Some vendors throw here when their TV input service has already gone away.
        } finally {
            removeView(previous);
        }
    }
}
