package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;

/** Full edition adapter. Credentials stay inside the existing service clients. */
abstract class FullToolsData extends VelaToolsData {
    FullToolsData(Activity a){super(a);}
    public int hiddenResumeCount(){return VelaResumeHidden.count(activity);}
    public void restoreResume(){VelaResumeHidden.restore(activity);}
    public List<VelaLayout.Service> homeServices(){
        return serviceChoices();
    }
    private List<VelaLayout.Service> serviceChoices(){
        LibraryClient library=new LibraryClient(activity);boolean plex=new PlexClient(activity).connected(),jf=new JellyfinClient(activity).connected();LinkedHashSet<String> keys=new LinkedHashSet<>(Arrays.asList(VelaLayout.PLEX,VelaLayout.JELLYFIN));
        android.content.pm.PackageManager pm=activity.getPackageManager();for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER})for(android.content.pm.ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0))if(info.activityInfo!=null&&!info.activityInfo.packageName.equals(activity.getPackageName())&&keys.size()<128)keys.add(info.activityInfo.packageName);
        org.json.JSONObject layout=VelaLayout.read(activity);org.json.JSONArray saved=layout.optJSONArray("resumeServices");for(int i=0;saved!=null&&i<saved.length()&&keys.size()<128;i++)keys.add(saved.optString(i));List<VelaLayout.Service> out=new ArrayList<>();
        for(String key:keys){boolean nativePlex=key.equals(VelaLayout.PLEX),nativeJf=key.equals(VelaLayout.JELLYFIN),linked=nativePlex?plex:nativeJf&&jf;String title=nativePlex?"Plex":nativeJf?"Jellyfin":SidebarApps.label(activity,key);if(title==null||title.isEmpty())title=key;boolean fallback=nativePlex?plex&&(!library.isJellyfin()||library.both()):nativeJf?jf&&(library.isJellyfin()||library.both()):layout.optBoolean("appResume",true);out.add(new VelaLayout.Service(key,title,L10n.text(linked?"Linked library":"Uses Continue watching shared by Android TV"),fallback,linked));}return out;
    }
    public boolean hasCollections(){return new LibraryClient(activity).connected();}
    public VelaHub.CollectionHits collections(String source,int offset,CancellationSignal signal)throws Exception{
        LibraryClient client=new LibraryClient(activity);
        VelaHub.CollectionHits out=new VelaHub.CollectionHits();
        if(source.isEmpty()){
            List<LibraryClient.SectionSource> roots=client.collectionSources();
            int end=Math.min(roots.size(),offset+LibraryCollection.PAGE);
            for(int i=offset;i<end;i++){
                signal.throwIfCanceled();
                LibraryClient.SectionSource root=roots.get(i);
                out.add(new VelaHub.Hit("collection-source",root.title,L10n.text("Choose a library"),root.key));
            }
            if(end<roots.size())out.nextOffset=end;
        }else{
            LibraryCollection.Page page=client.collectionPage(source,offset);
            for(LibraryCollection item:page.items){
                signal.throwIfCanceled();
                out.add(new VelaHub.Hit("collection",item.title,item.provider,item.json()));
            }
            out.nextOffset=page.nextOffset;
        }
        return out;
    }
    public boolean collectionPinned(VelaHub.Hit hit){try{LibraryCollection item=LibraryCollection.read((org.json.JSONObject)hit.value);for(LibraryCollection p:LibraryCollection.pinned(activity))if(p.identity().equals(item.identity()))return true;}catch(Exception bad){}return false;}
    public void pinCollection(VelaHub.Hit hit)throws Exception{new LibraryClient(activity).toggleCollection(LibraryCollection.read((org.json.JSONObject)hit.value));}
    List<VelaHub.Hit> channels(String query,int page,CancellationSignal signal)throws Exception{
        String mode=LiveTvData.mode(activity);TvCatalogCache.Page result;
        if(mode.equals("antenna"))result=new AntennaClient(activity).page(query,null,page,signal);
        else result=new TvCatalogCache(activity).page(LiveTvData.source(activity),null,query,null,page,signal);
        VelaHub.Hits out=new VelaHub.Hits();if(result.page!=page||page*12>=result.total)return out;out.more=(page+1)*12<result.total;for(LiveTvData.Channel c:result.channels){signal.throwIfCanceled();out.add(new VelaHub.Hit(VelaWorkspace.t("Channel","Canal"),TvChannelNames.display(c.name),c.group,c));}return out;
    }
    List<VelaHub.Hit> media(String query,int page,CancellationSignal signal)throws Exception{return media(query,page,signal,"");}
    List<VelaHub.Hit> media(String query,int page,CancellationSignal signal,String provider)throws Exception{
        LibraryClient library=new LibraryClient(activity);if(!provider.isEmpty())library=library.home(provider);VelaHub.Hits out=new VelaHub.Hits();if(!library.connected())return out;
        LibraryClient.Search result=library.search(query,page,signal);out.more=result.more;out.partial=result.partial;
        for(PlexClient.Film film:result.films){signal.throwIfCanceled();out.add(new VelaHub.Hit(LibraryClient.jf(film)?"Jellyfin":"Plex",film.title,film.meta,film,!android.text.TextUtils.isEmpty(film.thumb)));}return out;
    }
    List<VelaShows.Airing> airings(VelaGuideSearch.Titles titles,CancellationSignal signal)throws Exception{
        if(LiveTvData.mode(activity).equals("antenna")){String tuner=HomeApps.tunerInput(activity);if(tuner==null)return Collections.emptyList();Map<Long,String> names=VelaToolsData.nativeNames(activity,tuner,signal);Map<Long,String> allNames=new HashMap<>(names);Set<String> hidden=new TvPersonalization(activity,"antenna").hiddenKeys();names.entrySet().removeIf(e->hidden.contains("ant-"+e.getKey()));return antennaReferences(VelaToolsData.merge(VelaToolsData.nativeAirings(activity,names,titles,signal),new XmlTvGuide(activity).antennaAirings(names,titles,signal),Math.max(64,titles.limit)),allNames,"antenna",id->"ant-"+id);}
        return new TvCatalogCache(activity).airings(titles,signal);
    }
    public List<VelaShows.Airing> discover(int mode,int genre,int page,CancellationSignal signal)throws Exception{if(!LiveTvData.mode(activity).equals("antenna"))return new TvCatalogCache(activity).discover(mode,genre,page,signal);String tuner=HomeApps.tunerInput(activity);if(tuner==null)return Collections.emptyList();Map<Long,String> names=VelaToolsData.nativeNames(activity,tuner,signal);Map<Long,String> allNames=new HashMap<>(names);Set<String> hidden=new TvPersonalization(activity,"antenna").hiddenKeys();names.entrySet().removeIf(e->hidden.contains("ant-"+e.getKey()));List<VelaShows.Airing> cached=new XmlTvGuide(activity).discover(names,mode,genre,page,signal);return antennaReferences(!cached.isEmpty()?VelaDiscovery.nativeLogos(cached,names):VelaDiscovery.local(activity,names,mode,genre,page,signal),allNames,"antenna",id->"ant-"+id);}
    public org.json.JSONObject mobileState(int page)throws Exception{return super.mobileState(page).put("pinned",new org.json.JSONArray(Arrays.asList(SidebarApps.slots(activity))));}
    void pin(org.json.JSONObject j)throws Exception{String pkg=j.getString("pkg");String[] before=SidebarApps.slots(activity);List<String> order=new ArrayList<>(Arrays.asList(before));int index=order.indexOf(pkg);if(j.getString("op").equals("pin")){if(index>=0)SidebarApps.remove(activity,before,pkg);else if(before.length<128)SidebarApps.add(activity,pkg);else throw new java.io.IOException();}else{int direction=j.getInt("direction");if(index<0||Math.abs(direction)!=1)throw new java.io.IOException();Collections.swap(order,index,Math.max(0,Math.min(order.size()-1,index+direction)));if(!SidebarApps.reorder(activity,before,order.toArray(new String[0])))throw new java.io.IOException();}}
    void source(org.json.JSONObject j)throws Exception{String expected=VelaWorkspace.active(activity);String url=j.getString("url").trim();if(j.getString("kind").equals("Xtream")){XtreamClient client=new XtreamClient(activity);XtreamClient.Account account=client.login(url,j.getString("user"),j.getString("password"),url.startsWith("http://"));synchronized(VelaWorkspace.class){if(!expected.equals(VelaWorkspace.active(activity)))throw new java.io.IOException("Profile changed");client.save(account);}}else if(j.getString("kind").equals("M3U"))new M3uClient(activity).configure(url,"",url.startsWith("http://"));else throw new java.io.IOException();}
    void favorite(LiveTvData.Channel channel)throws Exception{
        if(!channel.xtreamId.isEmpty()){
            new XtreamClient(activity).toggleFavorite(channel);
            return;
        }
        LiveTvData.toggleFavorite(activity,LiveTvData.source(activity),channel);
    }
    public org.json.JSONObject reference(VelaHub.Hit hit)throws Exception{if(hit.value instanceof PlexClient.Film)return new LibraryClient(activity).reference((PlexClient.Film)hit.value);return super.reference(hit);}
    public String broadcastSource(){return LiveTvData.source(activity);}
    public VelaHub.Hit resolve(org.json.JSONObject item,CancellationSignal signal)throws Exception{
        signal.throwIfCanceled();
        if("tv".equals(item.optString("kind"))){
            String source=item.optString("source"),key=item.optString("channelKey");
            if(key.isEmpty()||!source.equals(broadcastSource()))return null;
            LiveTvData.Channel channel=source.equals("antenna")
                    ?TvChannelLibrary.resolveActivity(activity,source,key,TvChannelNames.display(item.optString("channel")))
                    :new TvCatalogCache(activity).resolveHistory(source,"",key);
            signal.throwIfCanceled();
            return channel==null||!source.equals(broadcastSource())?null:new VelaHub.Hit(L10n.text("Channel"),channel.name,channel.group,channel);
        }
        PlexClient.Film film=new LibraryClient(activity).resolve(item);signal.throwIfCanceled();return film==null?null:new VelaHub.Hit(film.provider,film.title,film.meta,film);}
    public void repair(){new XmlTvGuide(activity).invalidate();}
    public String scope(){return new LibraryClient(activity).home("both").identity()+"|"+LiveTvData.hash(VelaGuideFix.all(activity).toString())+"|"+LiveTvData.source(activity)+"|"+activity.getSharedPreferences("xmltv",0).getBoolean("native",false)+"|"+LiveTvData.hash(activity.getSharedPreferences("xmltv",0).getString("url","default"));}
    public void prepareBackup()throws Exception{XtreamClient client=new XtreamClient(activity);if(client.connected()){client.account();client.favoriteIds();new TvPersonalization(activity,client.source());}}
}
