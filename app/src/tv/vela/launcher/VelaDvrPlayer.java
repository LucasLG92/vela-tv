package tv.vela.launcher;

import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import androidx.media3.common.*;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.*;

/** The bounded Media3 network engine; never runs alongside MediaPlayer. */
final class VelaDvrPlayer {
    interface Events {void ready();void frame();void size(int height);void failed();default void failed(VelaPlaybackRecovery.Failure reason){failed();}void captions(String text);default void ended(){}default void tracksChanged(){}}
    private final ExoPlayer engine;private final VelaPlaybackPanel.ChannelChoices choices;private boolean ready;private volatile boolean closed;int seeks;
    private final Events events;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final VelaFrameRate frameRate;
    private final VideoCadence cadence=new VideoCadence();
    private Format observedFormat;private boolean sampled;private volatile boolean timingUnavailable;private int liveWindowRecoveries;
    VelaDvrPlayer(android.app.Activity c,VelaPlaybackPanel.ChannelChoices choices,Surface surface,String loopback,Events events){
        this(c,choices,surface,loopback,Collections.emptyMap(),VelaPlaybackPolicy.buffer(c),events);
    }
    VelaDvrPlayer(android.app.Activity c,VelaPlaybackPanel.ChannelChoices choices,Surface surface,String loopback,Map<String,String> headers,VelaPlaybackPolicy.Buffer profile,Events events){
        this.choices=choices;this.events=events;
        DefaultLoadControl limits=new DefaultLoadControl.Builder().setBufferDurationsMs(profile.minMs,profile.maxMs,profile.startMs,profile.rebufferMs).setTargetBufferBytes(profile.bytes).setPrioritizeTimeOverSizeThresholds(false).build();
        int matching=VelaFrameRate.mode(c);frameRate=matching==VelaFrameRate.OFF?null:new VelaFrameRate(c,surface,matching);
        engine=new ExoPlayer.Builder(c,new DefaultRenderersFactory(c).setEnableDecoderFallback(true)).setLoadControl(limits).setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF).build();
        try{
        engine.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),false);
        engine.setVideoSurface(surface);
        if(frameRate!=null)engine.setVideoFrameMetadataListener((presentationUs,releaseNs,format,mediaFormat)->{
            if(closed)return;
            if(format!=observedFormat){observedFormat=format;cadence.reset();timingUnavailable=false;sampled=VideoCadence.valid(format.frameRate);if(sampled)postRate(format.frameRate);else main.post(()->{if(!closed)frameRate.unknown();});}
            if(!sampled){float rate=cadence.sample(presentationUs);if(rate>0){sampled=true;postRate(rate);}else if(cadence.finished()){sampled=true;timingUnavailable=true;}}
        });
        engine.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){if(closed)return;if(state==Player.STATE_READY&&!ready){ready=true;events.ready();}matchingState();if(state==Player.STATE_ENDED)events.ended();}
            @Override public void onRenderedFirstFrame(){if(!closed)events.frame();}
            @Override public void onVideoSizeChanged(VideoSize size){if(!closed)events.size(size.height);}
            @Override public void onPlayerError(PlaybackException error){if(closed)return;if(error.errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW&&engine.getPlayWhenReady()&&liveWindowRecoveries++==0){try{engine.seekToDefaultPosition();engine.prepare();engine.play();return;}catch(RuntimeException unavailable){events.failed(VelaPlaybackRecovery.Failure.NETWORK);return;}}events.failed(classify(error));}
            @Override public void onCues(CueGroup cues){
                if(closed||engine.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))return;
                StringBuilder text=new StringBuilder();
                for(androidx.media3.common.text.Cue cue:cues.cues){
                    if(cue.text==null||cue.text.length()==0)continue;
                    if(text.length()>0)text.append('\n');
                    text.append(cue.text,0,Math.min(cue.text.length(),4096-text.length()));
                    if(text.length()==4096)break;
                }
                events.captions(text.toString());
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){if(reason==Player.DISCONTINUITY_REASON_SEEK)seeks++;}
            @Override public void onTracksChanged(Tracks tracks){if(closed)return;restore();events.tracksChanged();if(frameRate!=null&&audioOnly()){timingUnavailable=true;frameRate.unknown();}}
            @Override public void onIsPlayingChanged(boolean playing){if(!closed&&playing&&audioOnly())events.frame();}
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady,int reason){matchingState();}
        });
        // Respect the source's advertised live position; a tiny forced offset can fall outside its HLS window.
        MediaItem item=new MediaItem.Builder().setUri(loopback).setLiveConfiguration(new MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()).build();
        Map<String,String> requestHeaders=VelaStreamHeaders.transport(headers);
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setUserAgent(requestHeaders.get("User-Agent")).setConnectTimeoutMs(5000).setReadTimeoutMs(6000).setDefaultRequestProperties(requestHeaders);
        DefaultLoadErrorHandlingPolicy errors=new DefaultLoadErrorHandlingPolicy(1){@Override public long getRetryDelayMsFor(LoadErrorHandlingPolicy.LoadErrorInfo info){VelaPlaybackRecovery.Failure type=classify(info.exception);return info.errorCount>1||type==VelaPlaybackRecovery.Failure.ACCESS||type==VelaPlaybackRecovery.Failure.MISSING?C.TIME_UNSET:Math.min(1000,250L*info.errorCount);}};
        engine.setMediaSource(new DefaultMediaSourceFactory(http).setLoadErrorHandlingPolicy(errors).createMediaSource(item));engine.prepare();engine.play();
        }catch(RuntimeException failure){close();throw failure;}
    }
    static VelaPlaybackRecovery.Failure classify(Throwable error){
        Throwable cause=error;for(int i=0;cause!=null&&i<8;i++,cause=cause.getCause())if(cause instanceof DefaultHttpDataSource.InvalidResponseCodeException){int code=((DefaultHttpDataSource.InvalidResponseCodeException)cause).responseCode;return code==401||code==403?VelaPlaybackRecovery.Failure.ACCESS:code==404||code==410?VelaPlaybackRecovery.Failure.MISSING:VelaPlaybackRecovery.Failure.NETWORK;}
        if(error instanceof PlaybackException){int code=((PlaybackException)error).errorCode;if(code>=4000&&code<6000)return VelaPlaybackRecovery.Failure.DECODER;if(code>=2000&&code<3000||code==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW||code==PlaybackException.ERROR_CODE_TIMEOUT)return VelaPlaybackRecovery.Failure.NETWORK;if(code>=3000&&code<4000)return VelaPlaybackRecovery.Failure.DECODER;}
        return error instanceof java.io.IOException?VelaPlaybackRecovery.Failure.NETWORK:VelaPlaybackRecovery.Failure.UNKNOWN;
    }
    long progress(){DecoderCounters counters=engine.getVideoDecoderCounters();if(counters!=null){counters.ensureUpdated();if(counters.renderedOutputBufferCount>0)return counters.renderedOutputBufferCount;}return engine.getCurrentPosition();}
    private void postRate(float rate){main.post(()->{if(!closed)frameRate.rate(rate);});}
    private void matchingState(){if(closed||frameRate==null)return;int state=engine.getPlaybackState();frameRate.playing(ready&&engine.getPlayWhenReady()&&(state==Player.STATE_READY||state==Player.STATE_BUFFERING));}
    private boolean audioOnly(){Tracks tracks=engine.getCurrentTracks();return tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)&&!tracks.isTypeSelected(C.TRACK_TYPE_VIDEO);}
    String frameRateDetail(){return frameRate==null?VelaFrameRate.name(VelaFrameRate.OFF):timingUnavailable?L10n.text("Unavailable for this signal"):frameRate.detail();}
    float frameRate(){return frameRate==null?0:frameRate.rate();}
    void play(){engine.play();}void pause(){engine.pause();}boolean playing(){return engine.isPlaying();}
    long position(){return engine.getCurrentPosition();}long duration(){return engine.getDuration();}boolean seekable(){return engine.isCurrentMediaItemSeekable();}
    void seek(long position){engine.seekTo(Math.max(0,position));}void live(){engine.seekToDefaultPosition();engine.play();}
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
            events.captions("");
            engine.setTrackSelectionParameters(engine.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
        }));
        Set<String> formats=new LinkedHashSet<>();
        for(Tracks.Group group:current.getGroups())for(int i=0;i<group.length;i++){
            String mime=group.getTrackFormat(i).sampleMimeType;if(mime!=null)formats.add(mime);
        }
        items.add(new VelaPlaybackPanel.Item(L10n.text("Video signal"),width()+" × "+height()+" · "+android.text.TextUtils.join(" · ",formats),null));
    }
}
