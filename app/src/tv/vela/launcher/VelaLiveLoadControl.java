package tv.vela.launcher;

import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.Allocator;

/** Gate loading by buffered time without ever overriding Media3's byte or startup limits. */
final class VelaLiveLoadControl implements LoadControl {
    private final DefaultLoadControl delegate;
    private final VelaPlaybackPolicy.Buffer limits;
    private volatile long protectUntil;
    private final int steadyMs;

    VelaLiveLoadControl(VelaPlaybackPolicy.Buffer profile,boolean zap,boolean direct){
        limits=profile;
        steadyMs=direct?profile.minMs+(profile.maxMs-profile.minMs)/3:profile.maxMs;
        int startup=zap&&direct&&profile.profile==VelaPlaybackPolicy.BALANCED?450:profile.startMs;
        delegate=new DefaultLoadControl.Builder()
            .setBufferDurationsMs(profile.minMs,profile.maxMs,startup,profile.rebufferMs)
            .setTargetBufferBytes(profile.bytes).setPrioritizeTimeOverSizeThresholds(false).build();
    }
    void protect(long now){protectUntil=now+45_000;}
    int targetMs(long now){return now<protectUntil?limits.maxMs:steadyMs;}
    @Override public boolean shouldContinueLoading(Parameters p){
        if(!delegate.shouldContinueLoading(p))return false;
        return p.rebuffering||p.bufferedDurationUs<targetMs(android.os.SystemClock.elapsedRealtime())*1000L;
    }
    @Override public boolean shouldStartPlayback(Parameters p){return delegate.shouldStartPlayback(p);}
    @Override public void onPrepared(PlayerId id){delegate.onPrepared(id);}
    @Override public void onTracksSelected(Parameters p,TrackGroupArray groups,ExoTrackSelection[] selected){
        delegate.onTracksSelected(p,groups,selected);
    }
    @Override public void onStopped(PlayerId id){delegate.onStopped(id);}
    @Override public void onReleased(PlayerId id){delegate.onReleased(id);}
    @Override public Allocator getAllocator(PlayerId id){return delegate.getAllocator(id);}
    @Override public long getBackBufferDurationUs(PlayerId id){return delegate.getBackBufferDurationUs(id);}
    @Override public boolean retainBackBufferFromKeyframe(PlayerId id){return delegate.retainBackBufferFromKeyframe(id);}
    @Override public boolean shouldContinuePreloading(PlayerId id,Timeline t,MediaSource.MediaPeriodId period,long pos){
        return delegate.shouldContinuePreloading(id,t,period,pos);
    }
}
