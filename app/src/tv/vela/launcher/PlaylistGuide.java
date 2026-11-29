package tv.vela.launcher;

import android.content.Context;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Select two provider listings for each local channel at its corrected clock time. */
final class PlaylistGuide {
    private static final class Target {
        final String id;
        final long offset;
        Target(String id,long offset){this.id=id;this.offset=offset;}
    }
    private final Map<String,List<Target>> stations=new HashMap<>();
    private final Set<Long> offsets=new HashSet<>();

    PlaylistGuide(Context context,List<LiveTvData.Channel> channels){
        JSONObject fixes=VelaGuideFix.all(context);
        for(LiveTvData.Channel channel:channels){
            if(channel.epgId==null||channel.epgId.isEmpty())continue;
            JSONObject fix=fixes.length()==0?null:fixes.optJSONObject(VelaGuideFix.key(context,channel.name));
            add(channel.epgId,channel.id,fix==null?0:fix.optInt("offset")*60L);
        }
    }
    PlaylistGuide(Set<String> ids){
        for(String id:ids)add(id,id,0);
    }
    private void add(String station,String localId,long offset){
        stations.computeIfAbsent(station,id->new ArrayList<>()).add(new Target(localId,offset));
        offsets.add(offset);
    }
    boolean empty(){return stations.isEmpty();}
    boolean wants(String station){return stations.containsKey(station);}

    boolean canStillAir(String station,long end,long now){
        if(end>now)return true;
        List<Target> targets=stations.get(station);
        if(targets!=null)for(Target target:targets)if(end>now-target.offset)return true;
        return false;
    }

    Map<Long,LiveTvData.Guide> clocks(String station){
        Map<Long,LiveTvData.Guide> clocks=new HashMap<>();
        clocks.put(0L,new LiveTvData.Guide()); // Also validate unrequested stations in the file.
        if(station==null){
            // In JSON, events can precede the name. Keep at most two records per distinct offset.
            for(long offset:offsets)clocks.putIfAbsent(offset,new LiveTvData.Guide());
        }else if(wants(station)){
            for(Target target:stations.get(station))clocks.putIfAbsent(target.offset,new LiveTvData.Guide());
        }
        return clocks;
    }
    static void consider(Map<Long,LiveTvData.Guide> clocks,LiveTvData.Programme programme,long now){
        for(Map.Entry<Long,LiveTvData.Guide> entry:clocks.entrySet())
            entry.getValue().add(programme,now-entry.getKey());
    }
    boolean collect(String station,Map<Long,LiveTvData.Guide> clocks,Map<String,LiveTvData.Guide> output,long now){
        LiveTvData.Guide uncorrected=clocks.get(0L);
        boolean valid=uncorrected.now!=null||uncorrected.next!=null;
        List<Target> targets=stations.get(station);
        if(targets==null)return valid;
        for(Target target:targets){
            LiveTvData.Guide selected=clocks.get(target.offset);
            if(selected==null||selected.now==null&&selected.next==null)continue;
            valid=true;
            LiveTvData.Guide local=output.computeIfAbsent(target.id,id->new LiveTvData.Guide());
            if(selected.now!=null)local.add(shift(selected.now,target.offset),now);
            if(selected.next!=null)local.add(shift(selected.next,target.offset),now);
        }
        return valid;
    }
    private static LiveTvData.Programme shift(LiveTvData.Programme p,long offset){
        return offset==0?p:new LiveTvData.Programme(p.start+offset,p.end+offset,p.title,p.description,p.image);
    }
}
