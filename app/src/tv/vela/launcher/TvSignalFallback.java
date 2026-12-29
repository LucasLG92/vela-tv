package tv.vela.launcher;

import java.util.*;

/** A playback session only: at most eight variants, four URLs each, no network probes or players. */
final class TvSignalFallback {
    interface Resolver {List<String> streams(LiveTvData.Channel channel)throws Exception;}
    static final int MAX_SIGNALS=TvChannelNames.MAX_VARIANTS*4;
    static final long START_TIMEOUT_MS=20_000,STALL_TIMEOUT_MS=20_000,CHECK_INTERVAL_MS=5_000;
    static final class Signal {
        final LiveTvData.Channel channel;final String url;
        Signal(LiveTvData.Channel channel,String url){this.channel=channel;this.url=url;}
    }
    private final List<LiveTvData.Channel> channels=new ArrayList<>();
    private final Set<String> tried=new HashSet<>();
    private List<String> urls=Collections.emptyList();
    private LiveTvData.Channel current;
    private int variant,index,attempts;
    private enum Spare {NONE, SAME_VARIANT, OTHER_VARIANT}
    private Spare spare;
    TvSignalFallback(LiveTvData.Channel selected){this(selected,Integer.MAX_VALUE);}
    TvSignalFallback(LiveTvData.Channel selected,int heightLimit){
        if(selected==null||selected.antenna())return;
        channels.add(selected);String family=TvChannelNames.family(selected);Set<String> ids=new HashSet<>();ids.add(selected.id);
        for(LiveTvData.Channel ch:TvChannelNames.variants(selected)){
            if(channels.size()>=TvChannelNames.MAX_VARIANTS)break;
            if(!ch.antenna()&&ch.playable()&&family.equals(TvChannelNames.family(ch))&&selected.xtreamAccount.equals(ch.xtreamAccount)&&selected.xtreamId.isEmpty()==ch.xtreamId.isEmpty()&&ids.add(ch.id))channels.add(ch);
        }
        // Preserve the selected channel ID, EPG and history. Only move a usable
        // signal of this family to the front, and keep the original as a fallback.
        int quality=height(selected.name);
        if(quality>heightLimit){
            int best=0,bestHeight=0;
            for(int i=1;i<channels.size();i++){
                int h=height(channels.get(i).name);
                if(h<=heightLimit&&h>bestHeight){best=i;bestHeight=h;}
            }
            if(best!=0)Collections.swap(channels,0,best);
        }
        final int preferred=height(channels.get(0).name);
        channels.subList(1,channels.size()).sort((a,b)->Integer.compare(order(a.name,preferred),order(b.name,preferred)));
    }
    void preferRecent(String key,int maxHeight){
        if(key.isEmpty())return;
        for(int i=1;i<channels.size();i++){
            LiveTvData.Channel c=channels.get(i);
            if(height(c.name)<=maxHeight&&VelaPlaybackPolicy.variantKey(c).equals(key)){
                channels.add(0,channels.remove(i));
                return;
            }
        }
    }

    /** Reopen the fallback pool for the next incident without probing or restarting the active URL. */
    void renew(Signal active){
        if(attempts<2||active==null||current!=active.channel)return;
        spare=null;
        tried.clear();
        tried.add(LiveTvData.hash(active.url));
        channels.remove(current);
        channels.add(0,current);
        variant=1;
        index=0;
        attempts=1;
    }

    /** Try the other format of this variant first, then the nearest lower quality. */
    private static int order(String name,int selected){int h=height(name);if(selected==0)return 100-TvChannelNames.rank(name);if(h==selected)return 0;if(h>0&&h<selected)return 10_000-h;if(h==0)return 20_000;return 30_000+h;}
    private static int height(String name){String q=TvChannelNames.quality(name);return q.equals("8K")?4320:q.equals("4K")||q.equals("UHD")?2160:q.equals("FHD")||q.startsWith("1080")?1080:q.equals("HD")||q.startsWith("720")?720:q.equals("SD")?480:0;}
    Signal next(Resolver resolver){return next(resolver,false);}
    Signal next(Resolver resolver,boolean sameVariantOnly){
        spare=null;
        while(attempts<MAX_SIGNALS){
            if(index>=urls.size()){
                if(sameVariantOnly&&current!=null)return null;
                if(variant>=channels.size())return null;
                current=channels.get(variant++);index=0;urls=Collections.emptyList();
                try{List<String> values=resolver.streams(current);if(values!=null)urls=new ArrayList<>(values.subList(0,Math.min(4,values.size())));}catch(Exception unavailable){/* Skip unavailable variants without extra network probes. */}
                if(urls.isEmpty())continue;
            }
            String url=urls.get(index++);if(!LiveTvData.httpUrl(url)||!tried.add(LiveTvData.hash(url)))continue;
            attempts++;return new Signal(current,url);
        }
        return null;
    }
    boolean hasAlternative(boolean sameVariantOnly){
        if(attempts>=MAX_SIGNALS)return false;
        // The startup timeout and the recovery decision consult the same plan.
        // Cache only availability, never a resolved address or account details.
        if(spare==null)spare=remaining();
        return spare==Spare.SAME_VARIANT||!sameVariantOnly&&spare==Spare.OTHER_VARIANT;
    }
    private Spare remaining(){
        if(untried(urls,index))return Spare.SAME_VARIANT;
        for(int i=variant;i<channels.size();i++){
            LiveTvData.Channel ch=channels.get(i);
            // M3U quality labels can point to the exact same stream. Xtream
            // addresses are resolved lazily, only when we actually switch.
            if(!ch.xtreamId.isEmpty()||untried(ch.streams,0))return Spare.OTHER_VARIANT;
        }
        return Spare.NONE;
    }
    private boolean untried(List<String> values,int from){
        for(int i=from,end=Math.min(4,values.size());i<end;i++){
            String url=values.get(i);
            if(LiveTvData.httpUrl(url)&&!tried.contains(LiveTvData.hash(url)))return true;
        }
        return false;
    }
    int attempts(){return attempts;}

    /** Distinguish a stopped video decoder from ordinary network buffering or a user pause. */
    static final class Picture {
        private long frames=-1,position,stillSince;
        boolean frozen(long now,long decoded,long clock,boolean playing){
            boolean advancing=playing&&decoded>0&&frames==decoded&&clock>position;
            frames=decoded;position=clock;
            if(!advancing){stillSince=now;return false;}
            return now-stillSince>=9000;
        }
    }

    /** Monotonic media position checks, suspended by explicit pause; no frame-by-frame polling. */
    static final class Progress {
        private long position,advancedAt;
        void reset(long now,long value){position=value;advancedAt=now;}
        long nextCheck(long now,long limit){
            // Check exactly at the deadline, even when it falls between two normal samples.
            return Math.max(1,Math.min(CHECK_INTERVAL_MS,limit-(now-advancedAt)));
        }
        boolean stalled(long now,long value,boolean paused){return stalled(now,value,paused,STALL_TIMEOUT_MS);}
        boolean stalled(long now,long value,boolean paused,long limit){if(paused||value!=position){reset(now,value);return false;}return now-advancedAt>=limit;}
    }
}
