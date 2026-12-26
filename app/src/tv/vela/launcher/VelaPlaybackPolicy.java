package tv.vela.launcher;

import android.content.*;
import java.util.*;
import org.json.*;

/** Full network playback only. Tiny source/profile-scoped success hints; never stores a URL or account secret. */
final class VelaPlaybackPolicy {
    static final int AUTO=0,MEDIA3=1,SYSTEM=2,FAST=0,BALANCED=1,STABLE=2,MAX_HINTS=32;
    static final long HINT_TTL=7*86400_000L;
    static final long BACKUP_TTL=10*60_000L;
    static final class Buffer {
        final int profile,minMs,maxMs,startMs,rebufferMs,bytes;final long timeoutMs,stallMs;
        Buffer(int profile,boolean light){
            this.profile=profile;
            minMs=new int[]{1000,3000,5000}[profile];maxMs=new int[]{3000,6000,12000}[profile];
            startMs=new int[]{300,700,1200}[profile];rebufferMs=new int[]{700,2000,3000}[profile];
            bytes=Math.min(new int[]{2,4,8}[profile],light?4:8)*1024*1024;
            timeoutMs=new int[]{12000,18000,25000}[profile];stallMs=new int[]{8000,12000,18000}[profile];
        }
    }
    static int capHeight(int physicalHeight,boolean constrained){
        if(constrained||physicalHeight>0&&physicalHeight<=768)return 720;
        return physicalHeight>=2160?2160:1080;
    }
    static int capHeight(android.app.Activity activity){
        android.app.ActivityManager am=activity.getSystemService(android.app.ActivityManager.class);
        int height=0;
        try{
            android.view.Display.Mode mode=activity.getWindowManager().getDefaultDisplay().getMode();
            height=Math.min(mode.getPhysicalHeight(),mode.getPhysicalWidth());
        }catch(RuntimeException unavailable){}
        return capHeight(height,Visuals.light(activity)||am!=null&&am.isLowRamDevice());
    }
    static int engine(Context c){return Math.max(0,Math.min(2,VelaPlaybackPanel.prefs(c).getInt("engine",AUTO)));}
    static int profile(Context c){return Math.max(0,Math.min(2,VelaPlaybackPanel.prefs(c).getInt("buffer",BALANCED)));}
    static Buffer buffer(Context c){return new Buffer(profile(c),Visuals.light(c)||((android.app.ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE)).isLowRamDevice());}
    static String engineName(int n){return n==MEDIA3?"Media3":L10n.text(n==SYSTEM?"System player":"Automatic (player)");}
    static String profileName(int n){return L10n.text(n==FAST?"Fast":n==STABLE?"Stable":"Balanced");}
    static String profileDetail(int n){return L10n.text(n==FAST?"Quicker start · Less protection from network variation":n==STABLE?"More buffering · More tolerance for network variation":"Balanced startup and buffering");}
    private static SharedPreferences hints(Context c){return VelaWorkspace.prefs(c,"vela-playback-hints");}
    private static String key(Context c,LiveTvData.Channel channel){return LiveTvData.hash(LiveTvData.source(c)+"|"+channel.id);}
    private static JSONObject document(Context c){try{String raw=hints(c).getString("items","{}");return raw.length()<=16384?new JSONObject(raw):new JSONObject();}catch(JSONException|ClassCastException invalid){return new JSONObject();}}
    private static JSONObject hint(Context c,LiveTvData.Channel channel){JSONObject value=document(c).optJSONObject(key(c,channel));long now=System.currentTimeMillis(),at=value==null?0:value.optLong("at");return at>0&&at<=now&&now-at<HINT_TTL?value:null;}
    /** One small snapshot per tune. Do not parse the profile again on every format retry. */
    static final class Choice {
        final String previous,format,backup;
        final int engine;
        Choice(JSONObject hint,long now){
            previous=hint==null?"":hint.optString("signal");
            format=hint==null?"":hint.optString("format");
            engine=hint!=null&&hint.optInt("engine")==SYSTEM?SYSTEM:MEDIA3;
            long at=hint==null?0:hint.optLong("backupAt");
            backup=at>0&&at<=now&&now-at<BACKUP_TTL?hint.optString("backup"):"";
        }
        int rank(String url){
            if(!previous.isEmpty()&&LiveTvData.hash(url).equals(previous))return 0;
            return !format.isEmpty()&&format.equals(format(url))?1:2;
        }
        List<String> order(List<String> urls){
            if(urls==null||urls.size()<2||previous.isEmpty()&&format.isEmpty())return urls;
            List<String> out=new ArrayList<>(urls);
            out.sort(Comparator.comparingInt(this::rank));
            return out;
        }
    }
    static final Choice EMPTY=new Choice(null,0);
    static Choice choice(Context c,LiveTvData.Channel channel){
        JSONObject value=hint(c,channel);
        return value==null?EMPTY:new Choice(value,System.currentTimeMillis());
    }
    static int chooseEngine(Context c,Choice choice){
        int mode=engine(c);
        return mode==AUTO?choice.engine:mode;
    }
    static List<String> order(Context c,LiveTvData.Channel selected,LiveTvData.Channel variant,List<String> urls){
        return urls==null||urls.size()<2?urls:choice(c,selected).order(urls);
    }
    static String variantKey(LiveTvData.Channel item){
        return LiveTvData.hash(item.xtreamAccount+"|"+item.id);
    }
    // Only explicit container hints. A signed URL may contain unrelated filenames and tokens.
    static String format(String url){
        try{
            java.net.URI uri=new java.net.URI(url);
            if(uri.getPath()==null)return "";
            String path=uri.getPath().toLowerCase(Locale.ROOT);
            if(path.endsWith(".m3u8"))return "hls";
            if(path.endsWith(".ts"))return "ts";
            if(path.endsWith(".mp4")||path.endsWith(".mkv")||path.endsWith(".mpd"))return "";
            String query=uri.getRawQuery();
            if(query==null)return "";
            for(String part:query.split("&")){
                int eq=part.indexOf('=');
                if(eq<=0)continue;
                String key=part.substring(0,eq);
                if(!key.equalsIgnoreCase("output")&&!key.equalsIgnoreCase("format"))continue;
                String value=part.substring(eq+1);
                if(value.equalsIgnoreCase("hls")||value.equalsIgnoreCase("m3u8"))return "hls";
                if(value.equalsIgnoreCase("ts")||value.equalsIgnoreCase("mpegts"))return "ts";
            }
        }catch(IllegalArgumentException|java.net.URISyntaxException invalid){}
        return "";
    }
    static void success(Context c,LiveTvData.Channel channel,String url,int engine){
        success(c,channel,url,engine,channel,false);
    }
    static void success(Context c,LiveTvData.Channel channel,String url,int engine,LiveTvData.Channel actual,boolean switched){
        try{JSONObject values=document(c);long now=System.currentTimeMillis();List<String> remove=new ArrayList<>();for(Iterator<String> keys=values.keys();keys.hasNext();){String k=keys.next();JSONObject v=values.optJSONObject(k);long at=v==null?0:v.optLong("at");if(at<=0||at>now||now-at>=HINT_TTL)remove.add(k);}for(String k:remove)values.remove(k);
            String wanted=key(c,channel);while(values.length()>=MAX_HINTS&&!values.has(wanted)){String oldest=null;long at=Long.MAX_VALUE;for(Iterator<String> keys=values.keys();keys.hasNext();){String k=keys.next();long t=values.getJSONObject(k).optLong("at");if(t<at){at=t;oldest=k;}}if(oldest==null)break;values.remove(oldest);}
            JSONObject item=new JSONObject().put("signal",LiveTvData.hash(url)).put("format",format(url)).put("engine",engine).put("at",now);
            if(!actual.id.equals(channel.id)&&!TvChannelNames.pinned(c,channel)){
                String backup=variantKey(actual);
                JSONObject prior=values.optJSONObject(wanted);
                if(switched)item.put("backup",backup).put("backupAt",now);
                else if(prior!=null&&backup.equals(new Choice(prior,now).backup)){
                    // A visit to a working fallback does not extend the grace period.
                    item.put("backup",backup).put("backupAt",prior.optLong("backupAt"));
                }
            }
            values.put(wanted,item);
            hints(c).edit().putString("items",values.toString()).apply();
        }catch(JSONException ignored){}
    }
}
