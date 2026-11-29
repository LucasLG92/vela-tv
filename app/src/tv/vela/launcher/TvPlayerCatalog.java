package tv.vela.launcher;

import android.content.Context;
import java.util.*;

/** A twelve-record channel picker. Uses the same indexed sources without opening another player. */
final class TvPlayerCatalog {
    static TvCatalogCache.Page page(Context context,String mode,String group,String groupName,String query,int page)throws Exception{
        if(group.equals(TvChannelLibrary.RECENT))return TvChannelLibrary.recentPage(context,LiveTvData.source(context));
        if(mode.equals("xtream")){
            XtreamClient client=new XtreamClient(context);
            XtreamClient.Page result=group.equals("@favorites")?client.favoritePage(page,query):client.page(group.startsWith("@xc:")?group.substring(4):"*",groupName,page,query,false);
            return new TvCatalogCache.Page(result.channels,result.page,result.total);
        }
        Set<String> favorites=group.equals("@favorites")?LiveTvData.favorites(context,LiveTvData.source(context)):null;
        if(mode.equals("antenna"))return new AntennaClient(context).page(query,favorites,page);
        M3uClient client=new M3uClient(context);client.refresh(false);
        return client.page(group.startsWith("@m3u:")?group.substring(5):null,query,favorites,page);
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
        Map<String,LiveTvData.Guide> result=new HashMap<>();
        try{
            result.putAll(new XmlTvGuide(context).guide(channels));
        }catch(Exception unavailable){/* Provider listings can fill a missing primary guide. */}
        if(Thread.currentThread().isInterrupted())return result;
        List<LiveTvData.Channel> missing=new ArrayList<>();
        long now=System.currentTimeMillis()/1000;
        for(LiveTvData.Channel channel:channels){
            LiveTvData.Guide primary=result.get(channel.id);
            if(primary==null||primary.current(now)==null||primary.next==null||primary.next.start<=now)missing.add(channel);
        }
        if(missing.isEmpty())return result;
        try{
            Map<String,LiveTvData.Guide> provider=source.read(missing);
            now=System.currentTimeMillis()/1000;
            for(LiveTvData.Channel channel:missing){
                LiveTvData.Guide extra=provider.get(channel.id);
                if(extra==null)continue;
                LiveTvData.Guide primary=result.get(channel.id);
                LiveTvData.Guide combined=new LiveTvData.Guide();
                combined.now=primary==null?null:primary.current(now);
                if(combined.now==null)combined.now=extra.current(now);
                combined.next=primary!=null&&primary.next!=null&&primary.next.start>now?primary.next:null;
                if(combined.next==null&&extra.next!=null&&extra.next.start>now)combined.next=extra.next;
                if(combined.now!=null||combined.next!=null)result.put(channel.id,combined);
            }
        }catch(Exception unavailable){/* Keep the primary slots while the provider is offline. */}
        return result;
    }
    static Map<String,List<LiveTvData.Programme>> window(Context context,List<LiveTvData.Channel> channels,
            long from,Map<String,LiveTvData.Guide> guide,AntennaClient antenna){
        Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
        try{
            result.putAll(new XmlTvGuide(context).window(channels,from));
        }catch(Exception unavailable){/* Antenna and provider slots can still fill this window. */}
        if(Thread.currentThread().isInterrupted())return result;
        Map<String,List<LiveTvData.Programme>> nativeRows=antenna==null?Collections.emptyMap():antenna.window(channels,from);
        for(LiveTvData.Channel channel:channels){
            List<LiveTvData.Programme> others=new ArrayList<>(nativeRows.getOrDefault(channel.id,Collections.emptyList()));
            LiveTvData.Guide entry=guide.get(channel.id);
            if(entry!=null){
                for(LiveTvData.Programme slot:new LiveTvData.Programme[]{entry.now,entry.next})
                    if(slot!=null&&slot.end>from&&slot.start<from+TvTimelineView.SECONDS)others.add(slot);
            }
            result.put(channel.id,VelaAntennaListings.merge(result.getOrDefault(channel.id,Collections.emptyList()),
                    others,TvTimelineView.MAX_PROGRAMMES));
        }
        return result;
    }

}
