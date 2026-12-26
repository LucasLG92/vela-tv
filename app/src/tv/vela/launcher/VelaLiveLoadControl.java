package tv.vela.launcher;

import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.Allocator;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

/** Gate loading by buffered time without ever overriding Media3's byte or startup limits. */
final class VelaLiveLoadControl implements LoadControl {
    // A partially used page is held by each active track. Use smaller pages for live TV.
    static final int PAGE_BYTES=32*1024;
    private static final int SPARE_BYTES=256*1024;
    private static final int IDLE_THRESHOLD=1024*1024;
    private final DefaultAllocator pool=new DefaultAllocator(true,PAGE_BYTES);
    private long idleSince=-1;
    private final DefaultLoadControl delegate;
    private final VelaPlaybackPolicy.Buffer limits;
    private volatile long protectUntil;
    private final int steadyMs;

    VelaLiveLoadControl(VelaPlaybackPolicy.Buffer profile,boolean zap,boolean direct){
        limits=profile;
        steadyMs=direct?profile.minMs+(profile.maxMs-profile.minMs)/3:profile.maxMs;
        int startup=zap&&direct&&profile.profile==VelaPlaybackPolicy.BALANCED?450:profile.startMs;
        delegate=new DefaultLoadControl.Builder().setAllocator(pool)
            .setBufferDurationsMs(profile.minMs,profile.maxMs,startup,profile.rebufferMs)
            .setTargetBufferBytes(profile.bytes).setPrioritizeTimeOverSizeThresholds(false).build();
    }
    void protect(long now){protectUntil=now+45_000;}

    // Sampled by the existing playback watchdog. Trim only released pages after a sustained
    // drop in demand, leaving headroom for the next chunk. Never discard queued samples.
    void reclaim(long now,boolean pressure){
        if(!pressure){
            if(now<protectUntil||pool.getUnusedBytesAllocated()<IDLE_THRESHOLD){idleSince=-1;return;}
            if(idleSince<0){idleSince=now;return;}
            if(now-idleSince<20_000)return;
        }
        idleSince=-1;
        synchronized(pool){
            int spare=pressure?0:SPARE_BYTES;
            if(pool.getUnusedBytesAllocated()<=spare)return;
            int keep=pool.getTotalBytesAllocated()+spare;
            pool.setTargetBufferSize(Math.min(keep,limits.bytes));
            pool.trim();
            pool.setTargetBufferSize(limits.bytes);
        }
    }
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
