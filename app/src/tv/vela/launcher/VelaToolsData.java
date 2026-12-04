package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.media.tv.*;
import android.os.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONObject;

/** Common search never inventories images or retains a media catalogue. Each source returns a small page. */
abstract class VelaToolsData implements VelaHub.Host {
    final Activity activity;
    VelaToolsData(Activity a){activity=a;}
        public JSONObject mobileState(int page)throws Exception{
        if(page<0||page>1000)throw new IOException();JSONObject out=new JSONObject().put("full",!VelaEdition.lite(activity)).put("scale",VelaReading.choice(activity,"text",2));org.json.JSONArray rows=new org.json.JSONArray(),apps=new org.json.JSONArray(),tv=new org.json.JSONArray();for(String key:VelaLayout.order(activity))if(!VelaEdition.lite(activity)||Arrays.asList("inputs","tv","apps").contains(key))rows.put(new JSONObject().put("key",key).put("title",VelaLayout.label(key)).put("visible",VelaLayout.visible(activity,key)));int n=0;Set<String> seen=new HashSet<>();List<ResolveInfo> installed=new ArrayList<>();PackageManager pm=activity.getPackageManager();for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER})for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0))if(info.activityInfo!=null&&seen.add(info.activityInfo.packageName))installed.add(info);List<String> order=VelaLayout.apps(activity);installed.sort(Comparator.comparingInt(info->{int at=order.indexOf(info.activityInfo.packageName);return at<0?10000:at;}));for(ResolveInfo info:installed)if(n++>=page*12&&apps.length()<12)apps.put(new JSONObject().put("name",info.loadLabel(pm)).put("pkg",info.activityInfo.packageName));try{for(VelaHub.Hit h:channels("",page,new CancellationSignal()))tv.put(new JSONObject().put("id",((LiveTvData.Channel)h.value).id).put("name",h.title));}catch(Exception unavailable){}return out.put("rows",rows).put("apps",apps).put("hasMoreApps",installed.size()>(page+1)*12).put("channels",tv);
    }
    public void mobileAction(JSONObject data)throws Exception{String op=data.getString("op");if(op.equals("reading")){int v=data.getInt("value");if(v<0||v>2)throw new IOException();VelaReading.prefs(activity).edit().putInt("text",v).commit();}else if(op.equals("appMove"))VelaLayout.moveApp(activity,data.getString("pkg"),data.getInt("direction"));else if(op.equals("pin")||op.equals("pinMove"))pin(data);else if(op.equals("folder"))VelaLayout.folder(activity,data.getString("name"),data.getString("app"));else if(op.equals("row")||op.equals("move")){String key=data.getString("key");if(!VelaLayout.ROWS.contains(key))throw new IOException();if(op.equals("row"))VelaLayout.toggle(activity,key);else{int direction=data.getInt("direction");if(Math.abs(direction)!=1)throw new IOException();VelaLayout.move(activity,key,direction);}}else if(op.equals("favorite")){String id=data.getString("id");boolean found=false;for(VelaHub.Hit h:channels("",data.getInt("page"),new CancellationSignal()))if(((LiveTvData.Channel)h.value).id.equals(id)){favorite((LiveTvData.Channel)h.value);found=true;break;}if(!found)throw new IOException();}else if(op.equals("source"))source(data);else throw new IOException();VelaWorkspace.registry(activity).edit().putLong("revision",System.currentTimeMillis()).commit();}
    void pin(JSONObject data)throws Exception{throw new IOException("No pinned sidebar in Lite");}
    void source(JSONObject data)throws Exception{throw new IOException("No IPTV in Lite");}
    void favorite(LiveTvData.Channel ch)throws Exception{throw new IOException();}
    @Override public JSONObject reference(VelaHub.Hit hit)throws Exception{
        return hit.value instanceof VelaShows.Airing?VelaWatchlist.airing((VelaShows.Airing)hit.value):null;
    }
    public final List<VelaShows.Airing> airings(String query,int page,CancellationSignal signal)throws Exception{
        return airings(VelaGuideSearch.Titles.page(query,page),signal);
    }
    public final List<VelaShows.Airing> followedAirings(Set<String> series,CancellationSignal signal)throws Exception{
        return airings(VelaGuideSearch.Titles.followed(series),signal);
    }
    static List<VelaShows.Airing> antennaReferences(List<VelaShows.Airing> airings,Map<Long,String> names,String source,java.util.function.Function<Long,String> keyFor){
        Map<String,String> unique=new HashMap<>();
        for(Map.Entry<Long,String> entry:names.entrySet())unique.merge(entry.getValue(),keyFor.apply(entry.getKey()),(a,b)->"");
        List<VelaShows.Airing> result=new ArrayList<>(airings.size());
        for(VelaShows.Airing airing:airings)result.add(airing.onChannel(source,unique.getOrDefault(airing.channel,"")));
        return result;
    }
    abstract List<VelaShows.Airing> airings(VelaGuideSearch.Titles titles,CancellationSignal signal)throws Exception;
    abstract List<VelaHub.Hit> channels(String query,int page,CancellationSignal signal)throws Exception;
    List<VelaHub.Hit> media(String query,int page,CancellationSignal signal)throws Exception{return Collections.emptyList();}
    List<VelaHub.Hit> media(String query,int page,CancellationSignal signal,String provider)throws Exception{return media(query,page,signal);}
    private static boolean match(String s,String q){String key=VelaVoice.keyText(q);return VelaWorkspace.normal(s).contains(VelaWorkspace.normal(q))||!key.isEmpty()&&VelaVoice.keyText(s).contains(key);}
    private static String t(String en,String es){return VelaWorkspace.t(en,es);}
    @Override public List<VelaHub.Hit> search(String query,int page,CancellationSignal signal)throws Exception{return search(query,page,signal,VelaVoice.ANY,"");}
    @Override public List<VelaHub.Hit> voiceSearch(VelaVoice.Request request,int page,CancellationSignal signal)throws Exception{return search(request.query,page,signal,request.target,request.provider);}
    private List<VelaHub.Hit> search(String query,int page,CancellationSignal signal,int target,String provider)throws Exception{
        if(query.trim().isEmpty()||query.length()>80||page<0||page>1000)return Collections.emptyList();VelaHub.Hits out=new VelaHub.Hits();
        if(target==VelaVoice.ANY||target==VelaVoice.APP){
            PackageManager pm=activity.getPackageManager();TreeMap<String,ResolveInfo> apps=new TreeMap<>();Set<String> seen=new HashSet<>(VelaLayout.hiddenApps(activity));
            for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER})for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)){
                signal.throwIfCanceled();if(info.activityInfo==null||!info.activityInfo.enabled)continue;String pkg=info.activityInfo.packageName;
                if(pkg.equals(activity.getPackageName())||seen.contains(pkg))continue;
                String label=info.loadLabel(pm).toString();
                if(!match(label,query))continue;
                seen.add(pkg);
                apps.put((VelaVoice.appKey(label).equals(VelaVoice.appKey(query))?"0|":"1|")+VelaWorkspace.normal(label)+"|"+pkg,info);
            }
            int at=0;for(ResolveInfo info:apps.values()){if(at>=page*4&&at<(page+1)*4){Intent open=new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(info.activityInfo.packageName,info.activityInfo.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);out.add(new VelaHub.Hit(t("App","Aplicación"),info.loadLabel(pm).toString(),t("Open application","Abrir aplicación"),open));}at++;}out.more=at>(page+1)*4;
        }
        if(target==VelaVoice.ANY||target==VelaVoice.INPUT){int at=0;for(TvInputs.Entry entry:TvInputs.list(activity)){signal.throwIfCanceled();if(match(entry.title+" "+entry.port+(entry.model.equals("other")?"":" "+TvInputs.name(entry.model)),query)){if(at>=page*4&&at<(page+1)*4)out.add(new VelaHub.Hit("HDMI",entry.title,entry.port+" · "+TvInputs.status(entry.state),entry));at++;}}out.more|=at>(page+1)*4;}
        if(target==VelaVoice.ANY||target==VelaVoice.CHANNEL)try{List<VelaHub.Hit> found=channels(query,page,signal);out.addAll(found);out.more|=found instanceof VelaHub.Hits?((VelaHub.Hits)found).more:found.size()>=12;}catch(Exception unavailable){if(signal.isCanceled()||Thread.currentThread().isInterrupted())throw unavailable;out.partial=true;}
        signal.throwIfCanceled();
        if(target==VelaVoice.ANY)try{List<VelaShows.Airing> programmes=airings(query,page,signal);SimpleDateFormat date=new SimpleDateFormat("EEE d HH:mm",Ui.locale());out.more|=programmes.size()>=24;for(VelaShows.Airing p:programmes)out.add(new VelaHub.Hit(t("Programme","Programa"),p.title,p.channel+" · "+date.format(new Date(p.start*1000)),p));}catch(Exception unavailable){if(signal.isCanceled()||Thread.currentThread().isInterrupted())throw unavailable;out.partial=true;}
        signal.throwIfCanceled();
        if(target==VelaVoice.ANY||target==VelaVoice.MEDIA)try{List<VelaHub.Hit> found=media(query,page,signal,provider);out.addAll(found);out.more|=found instanceof VelaHub.Hits?((VelaHub.Hits)found).more:found.size()>=24;out.partial|=found instanceof VelaHub.Hits&&((VelaHub.Hits)found).partial;}catch(Exception unavailable){if(signal.isCanceled()||Thread.currentThread().isInterrupted())throw unavailable;out.partial=true;}
        signal.throwIfCanceled();return out;
    }
    static Map<Long,String> nativeNames(Context c,String tuner,CancellationSignal signal){Map<Long,String> names=new HashMap<>();try(Cursor rows=c.getContentResolver().query(TvContract.Channels.CONTENT_URI,new String[]{"_id","input_id","display_name","browsable","locked"},null,null,null,signal)){for(int i=0;rows!=null&&rows.moveToNext()&&i<5000;i++){signal.throwIfCanceled();if(rows.getInt(3)==1&&rows.getInt(4)==0&&(tuner==null||tuner.equals(rows.getString(1))))names.put(rows.getLong(0),VelaWorkspace.clean(rows.getString(2),120));}}return names;}
    static List<VelaShows.Airing> nativeAirings(Context c,Map<Long,String> names,VelaGuideSearch.Titles titles,CancellationSignal signal){Map<String,Long> offsets=VelaGuideFix.offsets(c);List<VelaShows.Airing> out=new ArrayList<>();long now=System.currentTimeMillis()/1000;int skipped=0;try(Cursor rows=VelaDiscovery.nativeProgrammes(c,new String[]{"channel_id","start_time_utc_millis","end_time_utc_millis","title"},signal)){for(int count=0;rows!=null&&rows.moveToNext()&&count<20000;count++){signal.throwIfCanceled();String name=names.get(rows.getLong(0)),title=rows.getString(3);long offset=name==null?0:offsets.getOrDefault(VelaGuideFix.name(c,name),0L);long start=rows.getLong(1)/1000+offset,end=rows.getLong(2)/1000+offset;if(name==null||title==null||end<=now||start>=now+48*3600||end<=start||!titles.matchesNative(title))continue;if(skipped++<titles.skip)continue;out.add(VelaDiscovery.nativeAiring(rows,title,name,start,end));if(out.size()>=titles.limit)break;}}catch(SecurityException denied){throw denied;}catch(RuntimeException unavailable){}return out;}
    static List<VelaShows.Airing> merge(List<VelaShows.Airing> a,List<VelaShows.Airing> b){return merge(a,b,64);}
    static List<VelaShows.Airing> merge(List<VelaShows.Airing> a,List<VelaShows.Airing> b,int limit){Map<String,VelaShows.Airing> seen=new LinkedHashMap<>();for(List<VelaShows.Airing> list:Arrays.asList(a,b))for(VelaShows.Airing p:list){String key=VelaWorkspace.normal(p.channel)+"|"+p.start+"|"+VelaWorkspace.normal(p.title);VelaShows.Airing old=seen.get(key);if(old==null)seen.put(key,p);else seen.put(key,new VelaShows.Airing(old.title,old.channel,old.start,old.end,old.eventId.isEmpty()?p.eventId:old.eventId,p.description.isEmpty()?old.description:p.description,p.image.isEmpty()?old.image:p.image,old.logo.isEmpty()?p.logo:old.logo));}List<VelaShows.Airing> out=new ArrayList<>(seen.values());out.sort(Comparator.comparingLong(p->p.start));return out.size()>limit?new ArrayList<>(out.subList(0,limit)):out;}

    static final class Report {
        final String identity;
        final Map<String,String> sections=new LinkedHashMap<>();
        Report(String identity){this.identity=identity;}
    }

    private static synchronized String firmwareChange(Context context){
        String build=LiveTvData.hash(Build.FINGERPRINT);
        SharedPreferences health=context.getSharedPreferences("vela-device-health",0);
        String previous=health.getString("build",null);
        if(!build.equals(previous)||health.contains("system-changed")){
            health.edit().putString("build",build).remove("system-changed").apply();
        }
        return L10n.text(previous==null?"First check":build.equals(previous)?"No":"Yes");
    }
    @Override public Report diagnosis(CancellationSignal cancel)throws Exception{
        cancel.throwIfCanceled();
        PackageManager pm=activity.getPackageManager();
        PackageInfo pkg=pm.getPackageInfo(activity.getPackageName(),0);
        Report report=new Report("Vela · "+pkg.versionName+"  ·  Android "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\n"+
                Build.MANUFACTURER+" · "+Build.MODEL);
        List<String> system=new ArrayList<>();
        system.add(String.format(L10n.locale(),L10n.text("Vela process memory (PSS): %.1f MiB"),Debug.getPss()/1024f));
        ActivityManager manager=(ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE);
        if(manager!=null)system.add(L10n.text("Low RAM device: ")+L10n.text(manager.isLowRamDevice()?"Yes":"No"));

        ResolveInfo home=pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
        String defaultHome=L10n.text("not reported");
        if(home!=null && home.activityInfo!=null){
            String name=home.activityInfo.packageName;
            if(!"android".equals(name)){
                CharSequence label=home.activityInfo.applicationInfo.loadLabel(pm);
                defaultHome=label==null||name.contentEquals(label)?name:label+" ("+name+")";
            }
        }
        String permissions=L10n.text("Default home: ")+defaultHome+"\n"+
                L10n.text("Update installation permission: ")+L10n.text(pm.canRequestPackageInstalls()?"granted":"not granted")+"\n"+
                L10n.text("TV listings permission: ")+L10n.text(activity.checkSelfPermission("android.permission.READ_TV_LISTINGS")==PackageManager.PERMISSION_GRANTED?"granted":"not granted");

        List<String> connections=new ArrayList<>();
        try{
            android.net.ConnectivityManager connectivity=(android.net.ConnectivityManager)activity.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities caps=connectivity==null?null:connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
            String transport=caps==null?L10n.text("offline"):caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":
                    caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":L10n.text("connected");
            connections.add(L10n.text("Network: ")+transport);
        }catch(SecurityException unavailable){connections.add(L10n.text("Network status unavailable\n").trim());}
        List<TvInputs.Entry> ports=TvInputs.all(activity);
        int active=0;
        for(TvInputs.Entry port:ports)if(port.state==TvInputs.CONNECTED)active++;
        connections.add(L10n.text("HDMI ports reported: ")+ports.size()+" · "+connectedInputs(active));
        TvInputManager tv=(TvInputManager)activity.getSystemService(Context.TV_INPUT_SERVICE);
        String tuners=L10n.text("not reported");
        if(tv!=null)try{
            int count=0;
            for(TvInputInfo input:tv.getTvInputList())if(input.getType()==TvInputInfo.TYPE_TUNER)count++;
            tuners=String.valueOf(count);
        }catch(SecurityException unavailable){}
        connections.add(L10n.text("Tuner inputs: ")+tuners);
        File guide=new File(activity.getCacheDir(),VelaEdition.lite(activity)?"antenna-epg/programmes.db":"tv-guide/xmltv.db");
        connections.add(L10n.text("Saved guide: ")+(guide.isFile()?String.format(L10n.locale(),"%.1f MiB",guide.length()/1048576f):L10n.text("not loaded")));
        cancel.throwIfCanceled();
        system.add(L10n.text("System update since last check: ")+firmwareChange(activity));
        report.sections.put("System and memory",android.text.TextUtils.join("\n",system));
        report.sections.put("Home and permissions",permissions);
        report.sections.put("Connections and guide",android.text.TextUtils.join("\n",connections));
        return report;
    }
    static String connectedInputs(int count){
        return String.format(L10n.locale(),L10n.text(count==1?"%d connected input":"%d connected inputs"),count);
    }
}
