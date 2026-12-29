package tv.vela.launcher;

import android.content.Context;
import java.util.*;

/** A twelve-record channel picker. Uses the same indexed sources without opening another player. */
final class TvPlayerCatalog {
    static TvCatalogCache.Page page(Context context,String mode,String group,String groupName,String query,int page)throws Exception{
        return page(context,mode,group,groupName,query,page,null,null);
    }
    static TvCatalogCache.Page page(Context context,String mode,String group,String groupName,String query,int page,
                                    M3uClient prepared,List<XtreamClient.Category> labels)throws Exception{
        if(group.equals(TvChannelLibrary.RECENT))return TvChannelLibrary.recentPage(context,LiveTvData.source(context));
        if(mode.equals("xtream")){
            XtreamClient client=new XtreamClient(context);
            XtreamClient.Page result=group.equals("@favorites")?client.favoritePage(page,query):client.page(group.startsWith("@xc:")?group.substring(4):"*",groupName,page,query,false,labels);
            return new TvCatalogCache.Page(result.channels,result.page,result.total);
        }
        Set<String> favorites=group.equals("@favorites")?LiveTvData.favorites(context,LiveTvData.source(context)):null;
        if(mode.equals("antenna"))return new AntennaClient(context).page(query,favorites,page);
        M3uClient client=prepared==null?new M3uClient(context):prepared;
        if(prepared==null)client.refresh(false);
        return client.page(group.startsWith("@m3u:")?group.substring(5):null,query,favorites,page);
    }
    // A provider refresh can take seconds. Reuse an eligible, previously imported page
    // within the existing offline retention period, never across providers or profiles.
    static TvCatalogCache.Page warmPage(Context context,String mode,String source,String group,int page)throws Exception{
        if(!source.equals(LiveTvData.source(context))||"antenna".equals(mode))return null;
        if(!"@all".equals(group)&&new TvPersonalization(context,source).groupHidden(group))return null;
        if(group.equals(TvChannelLibrary.RECENT))return TvChannelLibrary.recentPage(context,source);
        TvCatalogCache store=new TvCatalogCache(context);
        long limit=7*86400_000L;
        if("m3u".equals(mode)){
            M3uClient playlist=new M3uClient(context);
            if(store.fresh(source,4*3600_000L)||!playlist.usable(source,limit))return null;
            return page(context,mode,group,"","",page,playlist,null);
        }
        if(!"xtream".equals(mode)||!source.startsWith("xtream:"))return null;
        if("@favorites".equals(group))return page(context,mode,group,"","",page);
        String key="xc:"+source.substring(7)+":"+(group.startsWith("@xc:")?group.substring(4):"*");
        long age=System.currentTimeMillis()-context.getSharedPreferences("xtream",0).getLong("categories-at",0);
        if(age>=0&&age<15*60_000&&store.fresh(key,15*60_000))return null;
        return store.fresh(key,limit)?store.page(key,null,"",null,page):null;
    }
    // The drawer takes shallow snapshots. Identity of each channel and guide record
    // matters: a newly loaded page can have the same station IDs but different data.
    static boolean canKeepGuide(LiveTvPlayer picker,LiveTvData.Channel chosen,
            List<LiveTvData.Channel> channels,Map<String,LiveTvData.Guide> guide,
            int page,int total,long refreshedAt,boolean reading){
        if(page!=picker.pickerPage||total!=picker.pickerTotal||!channels.equals(picker.pickerChannels)
                ||!guide.equals(picker.pickerGuide))return false;
        LiveTvData.Guide entry=guide.get(chosen.id);
        long now=System.currentTimeMillis()/1000;
        if(entry==null||entry.current(now)==null)return false;
        if(reading)return true;
        long age=android.os.SystemClock.elapsedRealtime()-refreshedAt;
        return refreshedAt>0&&age>=0&&age<60_000&&entry.next!=null&&entry.next.start>now;
    }
    static void updateSwitches(VelaAutoTune.GuideRead read,String source,Map<String,LiveTvData.Guide> guide){
        if(!read.pending())return;
        Map<String,List<LiveTvData.Programme>> rows=new HashMap<>();
        for(Map.Entry<String,LiveTvData.Guide> e:guide.entrySet())rows.put(e.getKey(),Arrays.asList(e.getValue().now,e.getValue().next));
        read.apply(source,rows,null);
    }
    interface SourceGuide {
        Map<String,LiveTvData.Guide> read(List<LiveTvData.Channel> channels)throws Exception;
    }
    static Map<String,LiveTvData.Guide> guide(Context context,String mode,List<LiveTvData.Channel> channels){
        return guide(context,channels,missing->mode.equals("xtream")?new XtreamClient(context).guide(missing)
                :mode.equals("antenna")?new AntennaClient(context).guide(missing):new M3uClient(context).guide(missing));
    }
    static Map<String,LiveTvData.Guide> guide(Context context,List<LiveTvData.Channel> channels,SourceGuide source){
        try{new XmlTvGuide(context).refresh();}catch(Exception unavailable){/* Use the last good index. */}
        return cachedGuide(context,channels,source,null,null);
    }
    // Page reads never join a remote XMLTV update. Publish copies, keeping the worker map private.
    static Map<String,LiveTvData.Guide> cachedGuide(Context context,List<LiveTvData.Channel> channels,
            SourceGuide source,XtreamClient xtream,java.util.function.Consumer<Map<String,LiveTvData.Guide>> partial){
        Map<String,LiveTvData.Guide> result=new HashMap<>();
        try{result.putAll(new XmlTvGuide(context).cached(channels));}
        catch(Exception unavailable){/* Provider listings can fill a missing primary guide. */}
        if(Thread.currentThread().isInterrupted())return result;
        List<LiveTvData.Channel> missing=new ArrayList<>();
        long now=System.currentTimeMillis()/1000;
        for(LiveTvData.Channel channel:channels){
            LiveTvData.Guide primary=result.get(channel.id);
            if(primary==null||primary.current(now)==null||primary.next==null||primary.next.start<=now)missing.add(channel);
        }
        if(missing.isEmpty())return result;
        if(!result.isEmpty()&&partial!=null)partial.accept(new HashMap<>(result));
        try{
            if(xtream!=null){
                long[] last={0};
                xtream.guide(missing,(id,extra)->{
                    fill(result,id,extra);
                    long at=android.os.SystemClock.elapsedRealtime();
                    if(partial!=null&&at-last[0]>=200){last[0]=at;partial.accept(new HashMap<>(result));}
                });
            }else{
                Map<String,LiveTvData.Guide> provider=source.read(missing);
                for(LiveTvData.Channel channel:missing)fill(result,channel.id,provider.get(channel.id));
            }
        }catch(Exception unavailable){/* Keep primary and completed slots while the provider is offline. */}
        return result;
    }
    private static void fill(Map<String,LiveTvData.Guide> result,String id,LiveTvData.Guide extra){
        if(extra==null)return;
        long now=System.currentTimeMillis()/1000;
        LiveTvData.Guide primary=result.get(id),combined=new LiveTvData.Guide();
        combined.now=primary==null?null:primary.current(now);
        if(combined.now==null)combined.now=extra.current(now);
        combined.next=primary!=null&&primary.next!=null&&primary.next.start>now?primary.next:null;
        if(combined.next==null&&extra.next!=null&&extra.next.start>now)combined.next=extra.next;
        if(combined.now!=null||combined.next!=null)result.put(id,combined);
    }
    static Map<String,List<LiveTvData.Programme>> window(Context context,List<LiveTvData.Channel> channels,
            long from,Map<String,LiveTvData.Guide> guide,AntennaClient antenna){
        Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
        try{
            result.putAll(new XmlTvGuide(context).window(channels,from));
        }catch(Exception unavailable){/* Antenna and provider slots can still fill this window. */}
        if(Thread.currentThread().isInterrupted())return result;
        Map<String,List<LiveTvData.Programme>> nativeRows=antenna==null?Collections.emptyMap():antenna.window(channels,from);
        return supplement(channels,from,result,guide,nativeRows);
    }
    static Map<String,List<LiveTvData.Programme>> supplement(List<LiveTvData.Channel> channels,long from,
            Map<String,List<LiveTvData.Programme>> indexed,Map<String,LiveTvData.Guide> guide,
            Map<String,List<LiveTvData.Programme>> nativeRows){
        Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
        for(LiveTvData.Channel channel:channels){
            List<LiveTvData.Programme> others=new ArrayList<>(nativeRows.getOrDefault(channel.id,Collections.emptyList()));
            LiveTvData.Guide entry=guide.get(channel.id);
            if(entry!=null){
                for(LiveTvData.Programme slot:new LiveTvData.Programme[]{entry.now,entry.next})
                    if(slot!=null&&slot.end>from&&slot.start<from+TvTimelineView.SECONDS)others.add(slot);
            }
            result.put(channel.id,VelaAntennaListings.merge(indexed.getOrDefault(channel.id,Collections.emptyList()),
                    others,TvTimelineView.MAX_PROGRAMMES));
        }
        return result;
    }

}
