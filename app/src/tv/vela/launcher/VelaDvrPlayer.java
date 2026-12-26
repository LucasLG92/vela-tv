package tv.vela.launcher;

import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import androidx.media3.common.*;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.*;

/** The bounded Media3 network engine; never runs alongside MediaPlayer. */
final class VelaDvrPlayer {
    interface Events {void ready();void frame();void size(int height);void failed();default void failed(VelaPlaybackRecovery.Failure reason){failed();}void captions(List<Cue> cues);default void ended(){}default void tracksChanged(){}}
    private final ExoPlayer engine;private final VelaPlaybackPanel.ChannelChoices choices;private boolean ready;private volatile boolean closed;int seeks;
    private final Events events;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final VelaFrameRate frameRate;
    private final VelaLiveLoadControl load;
    private final boolean direct;
    private final int displayCap;
    private int cap,interruptions;
    private long bandwidth,previousCut=-1;
    private boolean seeking;
    private final Runnable restoreQuality=this::restoreQuality;
    private void restoreQuality(){applyCap(displayCap);}
    private final VideoCadence cadence=new VideoCadence();
    private Format observedFormat;private boolean sampled;private volatile boolean timingUnavailable;
    final VelaPlaybackRecovery.LiveWindow liveWindow=new VelaPlaybackRecovery.LiveWindow();
    VelaDvrPlayer(android.app.Activity c,VelaPlaybackPanel.ChannelChoices choices,Surface surface,String loopback,Events events){
        this(c,choices,surface,loopback,Collections.emptyMap(),VelaPlaybackPolicy.buffer(c),events);
    }
    VelaDvrPlayer(android.app.Activity c,VelaPlaybackPanel.ChannelChoices choices,Surface surface,String loopback,Map<String,String> headers,VelaPlaybackPolicy.Buffer profile,Events events){
        this(c,choices,surface,loopback,headers,profile,events,false,false,0);
    }
    VelaDvrPlayer(android.app.Activity c,VelaPlaybackPanel.ChannelChoices choices,Surface surface,String loopback,
            Map<String,String> headers,VelaPlaybackPolicy.Buffer profile,Events events,boolean direct,boolean zap,int heightLimit){
        this.choices=choices;this.events=events;
        this.direct=direct;displayCap=heightLimit;cap=displayCap;
        load=new VelaLiveLoadControl(profile,zap,direct);
        int matching=VelaFrameRate.mode(c);frameRate=matching==VelaFrameRate.OFF?null:new VelaFrameRate(c,surface,matching);
        engine=new ExoPlayer.Builder(c,new DefaultRenderersFactory(c).setEnableDecoderFallback(true)).setLoadControl(load).setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF).build();
        try{
        engine.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),false);
        engine.setVideoSurface(surface);
        if(direct&&cap>0)applyCap(cap);
        if(direct)engine.addAnalyticsListener(new AnalyticsListener(){
            @Override public void onBandwidthEstimate(EventTime event,int ms,long bytes,long estimate){
                if(closed||ms<=0||bytes<=0||estimate<=0)return;
                // Measure only transfers during this tune, without a speed test or a request log.
                long sample=bytes*8000L/ms;
                bandwidth=bandwidth==0?sample:(3*bandwidth+sample)/4;
                Format format=engine.getVideoFormat();
                if(format!=null&&format.bitrate>0&&bandwidth<format.bitrate*1.25)
                    load.protect(android.os.SystemClock.elapsedRealtime());
            }
            @Override public void onDroppedVideoFrames(EventTime event,int count,long elapsedMs){
                if(!closed&&count>=10&&elapsedMs>0&&count*1000L>=elapsedMs*3)reduceQuality();
            }
        });
        if(frameRate!=null)engine.setVideoFrameMetadataListener((presentationUs,releaseNs,format,mediaFormat)->{
            if(closed)return;
            if(format!=observedFormat){
                observedFormat=format;cadence.reset();timingUnavailable=false;
                sampled=VideoCadence.valid(format.frameRate)&&!(direct&&VideoCadence.checkBroadcastRate(format.frameRate));
                if(sampled)postRate(format.frameRate);
                else if(!VideoCadence.valid(format.frameRate))main.post(()->{if(!closed)frameRate.unknown();});
            }
            if(!sampled){
                float measured=cadence.sample(presentationUs);
                if(cadence.finished()){
                    sampled=true;
                    float rate=VideoCadence.broadcastRate(format.frameRate,measured);
                    if(rate>0)postRate(rate);
                    else timingUnavailable=true;
                }
            }
        });
        engine.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){
                if(closed)return;
                if(state==Player.STATE_BUFFERING&&ready&&!seeking&&engine.getPlayWhenReady()){
                    interruptions++;
                    long now=android.os.SystemClock.elapsedRealtime();
                    load.protect(now);
                    if(previousCut>=0&&now-previousCut<30_000)reduceQuality();
                    previousCut=now;
                }
                if(state==Player.STATE_READY){
                    seeking=false;
                    if(!ready){ready=true;events.ready();}
                }
                matchingState();
                if(state==Player.STATE_ENDED)events.ended();
            }
            @Override public void onRenderedFirstFrame(){if(!closed)events.frame();}
            @Override public void onVideoSizeChanged(VideoSize size){if(!closed)events.size(size.height);}
            @Override public void onPlayerError(PlaybackException error){
                if(closed)return;
                if(error.errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW&&engine.getPlayWhenReady()&&liveWindow.claim()){
                    try{
                        engine.seekToDefaultPosition();
                        engine.prepare();
                        engine.play();
                        return;
                    }catch(RuntimeException unavailable){events.failed(VelaPlaybackRecovery.Failure.NETWORK);return;}
                }
                events.failed(classify(error));
            }
            @Override public void onCues(CueGroup cues){
                if(closed||engine.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))return;
                events.captions(cues.cues);
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){if(reason==Player.DISCONTINUITY_REASON_SEEK)seeks++;}
            @Override public void onTracksChanged(Tracks tracks){if(closed)return;restore();events.tracksChanged();if(frameRate!=null&&audioOnly()){timingUnavailable=true;frameRate.unknown();}}
            @Override public void onIsPlayingChanged(boolean playing){if(!closed&&playing&&audioOnly())events.frame();}
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady,int reason){matchingState();}
        });
        // Respect the source's advertised live position; a tiny forced offset can fall outside its HLS window.
        MediaItem item=VelaIptvHttp.item(loopback).setLiveConfiguration(new MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()).build();
        DefaultHttpDataSource.Factory http=VelaIptvHttp.factory(headers);
        DefaultLoadErrorHandlingPolicy errors=new DefaultLoadErrorHandlingPolicy(1){
            @Override public FallbackSelection getFallbackSelectionFor(FallbackOptions options,LoadErrorInfo info){
                if(classify(info.exception)==VelaPlaybackRecovery.Failure.BUSY)return null;
                return super.getFallbackSelectionFor(options,info);
            }
            @Override public long getRetryDelayMsFor(LoadErrorInfo info){
                if(info.errorCount>1)return C.TIME_UNSET;
                VelaPlaybackRecovery.Failure type=classify(info.exception);
                if(type==VelaPlaybackRecovery.Failure.BUSY)return retryDelay(info.exception);
                if(type==VelaPlaybackRecovery.Failure.ACCESS||type==VelaPlaybackRecovery.Failure.MISSING)return C.TIME_UNSET;
                return 250;
            }
        };
        engine.setMediaSource(new DefaultMediaSourceFactory(http).setLoadErrorHandlingPolicy(errors).createMediaSource(item));engine.prepare();engine.play();
        }catch(RuntimeException failure){close();throw failure;}
    }
    private void applyCap(int height){
        if(closed||height<=0)return;
        if(!(engine.getTrackSelector() instanceof DefaultTrackSelector))return;
        DefaultTrackSelector tracks=(DefaultTrackSelector)engine.getTrackSelector();
        tracks.setParameters(tracks.buildUponParameters().setMaxVideoSize(height*16/9,height)
            .setExceedVideoConstraintsIfNecessary(true));
        cap=height;
    }
    private void reduceQuality(){
        if(!direct||cap<=0)return;
        Format video=engine.getVideoFormat();
        if(video==null||video.height<=0)return;
        int next=video.height>1080?1080:video.height>720?720:video.height>576?576:cap;
        if(next<cap)applyCap(next);
        if(cap<displayCap){
            main.removeCallbacks(restoreQuality);
            main.postDelayed(restoreQuality,60_000);
        }
    }
    int interruptions(){return interruptions;}
    int targetMs(long now){return load.targetMs(now);}
    long frameCount(){
        DecoderCounters video=engine.getVideoDecoderCounters();
        if(video==null)return -1;
        video.ensureUpdated();return video.renderedOutputBufferCount;
    }
    String diagnostics(){
        DecoderCounters video=engine.getVideoDecoderCounters();
        if(video!=null)video.ensureUpdated();
        Format format=engine.getVideoFormat();
        float fps=frameRate()>0?frameRate():format==null?0:VideoCadence.canonical(format.frameRate);
        String speed=bandwidth<=0?"—":String.format(Locale.ROOT,"%.1f Mbps",bandwidth/1e6);
        String rate=fps>0?String.format(Locale.ROOT,"%.2f fps",fps):"—";
        return speed+" · "+String.format(Locale.ROOT,"%.1f s",engine.getTotalBufferedDuration()/1000d)
            +" · "+rate+" · "+(video==null?"—":Integer.toString(video.droppedBufferCount));
    }
    private static DefaultHttpDataSource.InvalidResponseCodeException response(Throwable error){
        Throwable cause=error;
        for(int i=0;cause!=null&&i<8;i++,cause=cause.getCause())
            if(cause instanceof DefaultHttpDataSource.InvalidResponseCodeException)
                return (DefaultHttpDataSource.InvalidResponseCodeException)cause;
        return null;
    }
    private static String retryAfter(DefaultHttpDataSource.InvalidResponseCodeException response){
        for(Map.Entry<String,List<String>> h:response.headerFields.entrySet()){
            if("Retry-After".equalsIgnoreCase(h.getKey())&&!h.getValue().isEmpty())return h.getValue().get(0).trim();
        }
        return null;
    }
    // Only retry a short explicit provider delay. Longer or ambiguous limits need a manual retry.
    private static long retryDelay(Throwable error){
        String value=retryAfter(response(error));
        if(value==null||value.length()!=1)return C.TIME_UNSET;
        int seconds=value.charAt(0)-'0';
        return seconds>=0&&seconds<=3?Math.max(250,seconds*1000):C.TIME_UNSET;
    }
    static VelaPlaybackRecovery.Failure classify(Throwable error){
        DefaultHttpDataSource.InvalidResponseCodeException http=response(error);
        if(http!=null){
            int code=http.responseCode;
            if(code==429||code==503&&retryAfter(http)!=null)return VelaPlaybackRecovery.Failure.BUSY;
            if(code==401||code==403)return VelaPlaybackRecovery.Failure.ACCESS;
            if(code==404||code==410)return VelaPlaybackRecovery.Failure.MISSING;
            return VelaPlaybackRecovery.Failure.NETWORK;
        }
        if(error instanceof PlaybackException){int code=((PlaybackException)error).errorCode;if(code>=4000&&code<6000)return VelaPlaybackRecovery.Failure.DECODER;if(code>=2000&&code<3000||code==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW||code==PlaybackException.ERROR_CODE_TIMEOUT)return VelaPlaybackRecovery.Failure.NETWORK;if(code>=3000&&code<4000)return VelaPlaybackRecovery.Failure.DECODER;}
        return error instanceof java.io.IOException?VelaPlaybackRecovery.Failure.NETWORK:VelaPlaybackRecovery.Failure.UNKNOWN;
    }
    // A media playlist with an end marker cannot advance when reopened at its beginning.
    boolean finitePlaylist(){
        return !engine.getCurrentTimeline().isEmpty()&&!engine.isCurrentMediaItemDynamic()
            &&engine.getCurrentManifest() instanceof androidx.media3.exoplayer.hls.HlsManifest;
    }
    long progress(){DecoderCounters counters=engine.getVideoDecoderCounters();if(counters!=null){counters.ensureUpdated();if(counters.renderedOutputBufferCount>0)return counters.renderedOutputBufferCount;}return engine.getCurrentPosition();}
    private void postRate(float rate){main.post(()->{if(!closed)frameRate.rate(rate);});}
    private void matchingState(){if(closed||frameRate==null)return;int state=engine.getPlaybackState();frameRate.playing(ready&&engine.getPlayWhenReady()&&(state==Player.STATE_READY||state==Player.STATE_BUFFERING));}
    private boolean audioOnly(){Tracks tracks=engine.getCurrentTracks();return tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)&&!tracks.isTypeSelected(C.TRACK_TYPE_VIDEO);}
    String frameRateDetail(){return frameRate==null?VelaFrameRate.name(VelaFrameRate.OFF):timingUnavailable?L10n.text("Unavailable for this signal"):frameRate.detail();}
    float frameRate(){return frameRate==null?0:frameRate.rate();}
    void reclaim(long now,boolean pressure){if(!closed)load.reclaim(now,pressure);}
    void play(){engine.play();}void pause(){engine.pause();}boolean playing(){return engine.isPlaying();}
    long position(){return engine.getCurrentPosition();}long duration(){return engine.getDuration();}boolean seekable(){return engine.isCurrentMediaItemSeekable();}
    void seek(long position){engine.seekTo(Math.max(0,position));seeking=engine.getPlaybackState()==Player.STATE_BUFFERING;}
    void live(){engine.seekToDefaultPosition();seeking=engine.getPlaybackState()==Player.STATE_BUFFERING;engine.play();}
    float pixelAspectRatio(){return engine.getVideoSize().pixelWidthHeightRatio;}
    int width(){return engine.getVideoSize().width;}int height(){return engine.getVideoSize().height;}
    void close(){if(closed)return;closed=true;main.removeCallbacksAndMessages(null);try{engine.release();}finally{if(frameRate!=null)frameRate.close();}}
    private void restore(){
        String audio=choices.track("audio"),sub=choices.track("sub");
        if(audio.isEmpty()&&sub.isEmpty())return;
        TrackSelectionParameters before=engine.getTrackSelectionParameters();
        TrackSelectionParameters.Builder next=before.buildUpon();
        List<VelaIptvTrack> tracks=VelaIptvTrack.from(engine.getCurrentTracks());
        restoreTrack(next,VelaIptvTrack.best(tracks,VelaPlaybackPanel.Group.AUDIO,audio));
        if(sub.equals("off"))next.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true);
        else restoreTrack(next,VelaIptvTrack.best(tracks,VelaPlaybackPanel.Group.SUBTITLES,sub));
        TrackSelectionParameters updated=next.build();
        if(!before.equals(updated))engine.setTrackSelectionParameters(updated);
    }
    private void restoreTrack(TrackSelectionParameters.Builder next,VelaIptvTrack track){
        if(track!=null&&!track.selected)select(next,track);
    }
    private void select(TrackSelectionParameters.Builder next,VelaIptvTrack track){
        next.setOverrideForType(new TrackSelectionOverride(track.mediaGroup.getMediaTrackGroup(),track.index))
                .setTrackTypeDisabled(track.mediaGroup.getType(),false);
    }
    void items(List<VelaPlaybackPanel.Item> items){
        Tracks current=engine.getCurrentTracks();
        List<VelaIptvTrack> tracks=VelaIptvTrack.from(current);
        boolean subtitles=false;
        for(VelaIptvTrack track:tracks){
            subtitles|=track.type==VelaPlaybackPanel.Group.SUBTITLES;
            items.add(new VelaPlaybackPanel.Item(track.type,track.displayTitle(tracks),track.selected,track.choiceId(tracks),()->{
                choices.saveTrack(track.field(),track.value);
                TrackSelectionParameters.Builder next=engine.getTrackSelectionParameters().buildUpon();
                select(next,track);
                engine.setTrackSelectionParameters(next.build());
            }));
        }
        if(subtitles)items.add(new VelaPlaybackPanel.Item(VelaPlaybackPanel.Group.SUBTITLES,L10n.text("Off"),
                !current.isTypeSelected(C.TRACK_TYPE_TEXT),"off",()->{
            choices.saveTrack("sub","off");
            events.captions(Collections.emptyList());
            engine.setTrackSelectionParameters(engine.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
        }));
        Set<String> formats=new LinkedHashSet<>();
        for(Tracks.Group group:current.getGroups())for(int i=0;i<group.length;i++){
            String mime=group.getTrackFormat(i).sampleMimeType;if(mime!=null)formats.add(mime);
        }
        items.add(new VelaPlaybackPanel.Item(L10n.text("Video signal"),width()+" × "+height()+" · "+android.text.TextUtils.join(" · ",formats),null));
    }
}
