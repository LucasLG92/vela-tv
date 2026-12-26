package tv.vela.launcher;

import android.content.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Profile-bound clients share the existing worker and artwork cache. Each Home feed is bounded; optional rows reuse the same artwork budget. */
final class LibraryClient {
    private final Context context;private final PlexClient plex;private final JellyfinClient jellyfin;private String homeChoice;
    LibraryClient(Context c){this(c,new PlexClient(c));}
    LibraryClient(Context c,PlexClient p){context=VelaAccountScope.freeze(c);plex=p;jellyfin=new JellyfinClient(context);}
    static void activate(Context c,String provider){if(!Arrays.asList("Plex","Jellyfin","Both").contains(provider))throw new IllegalArgumentException();VelaAccountScope.prefs(c,"library").edit().putString("provider",provider).commit();}
    private String chosen(){return homeChoice==null?VelaAccountScope.prefs(context,"library").getString("provider","Plex"):homeChoice;}
    LibraryClient home(String source){LibraryClient c=new LibraryClient(context,plex);c.homeChoice=source.equals("plex")?"Plex":source.equals("jellyfin")?"Jellyfin":source.equals("both")?"Both":null;return c;}
    boolean both(){return chosen().equals("Both")&&plex.connected()&&jellyfin.connected();}
    boolean isJellyfin(){if(homeChoice!=null&&homeChoice.equals("Jellyfin"))return true;return homeChoice!=null&&homeChoice.equals("Plex")?false:jellyfin.connected()&&(chosen().equals("Jellyfin")||!plex.connected());}
    boolean connected(){if(homeChoice!=null&&homeChoice.equals("Jellyfin"))return jellyfin.connected();return both()||isJellyfin()?jellyfin.connected():plex.connected();}
    String provider(){return both()?"Plex + Jellyfin":isJellyfin()?"Jellyfin":"Plex";}
    String name(){return both()?plex.name()+" · "+jellyfin.name():isJellyfin()?jellyfin.name():plex.name();}
    String serverName(boolean jelly){return jelly?jellyfin.name():plex.name();}
    String nameFor(PlexClient.Film f){return serverName(jf(f));}
    String packageName(){return isJellyfin()?JellyfinClient.PACKAGE:"com.plexapp.android";}
    String identity(){return both()?"Both|"+plex.identity()+"|"+jellyfin.identity():provider()+"|"+(isJellyfin()?jellyfin.identity():plex.identity());}
    String identityFor(PlexClient.Film f){return jf(f)?"Jellyfin|"+jellyfin.identity():"Plex|"+plex.identity();}
    String profileKey(){return both()?identity():isJellyfin()?identity():PlexClient.profileKey(plex.prefs.getString("accountToken",""));}
    Class<?> linkActivity(){return isJellyfin()?JellyfinLinkActivity.class:PlexLinkActivity.class;}
    static boolean jf(PlexClient.Film f){return f.packageName.equals(JellyfinClient.PACKAGE);}
    private List<PlexClient.Film> decorate(List<PlexClient.Film> list){for(PlexClient.Film f:list){String prefix=jf(f)?"vela-jellyfin:":"vela-plex:";f.thumb=tag(prefix,f.thumb);f.art=tag(prefix,f.art);f.logo=tag(prefix,f.logo);if(f.alternative!=null){PlexClient.Film other=f.alternative;String alt=jf(other)?"vela-jellyfin:":"vela-plex:";other.thumb=tag(alt,other.thumb);other.art=tag(alt,other.art);other.logo=tag(alt,other.logo);}}return list;}
    private static String tag(String prefix,String path){return path==null||path.isEmpty()||path.startsWith("vela-")?path:prefix+path;}
    static List<PlexClient.Film> merge(List<PlexClient.Film> a,List<PlexClient.Film> b){
        List<PlexClient.Film> all=new ArrayList<>(a);all.addAll(b);all.sort((x,y)->{if(x.continuing!=y.continuing)return x.continuing?-1:1;return Long.compare(x.continuing?y.lastPlayedMs:y.addedAtMs,x.continuing?x.lastPlayedMs:x.addedAtMs);});
        VelaHomeRows.Row resume=new VelaHomeRows.Row(12),recent=new VelaHomeRows.Row(12);
        for(PlexClient.Film film:all)(film.continuing?resume:recent).add(film);
        List<PlexClient.Film> out=new ArrayList<>(resume.films);
        out.addAll(recent.films);
        return out;
    }
    List<PlexClient.Film> cached(){if(both())return decorate(merge(plex.cached(),jellyfin.cached()));return decorate(isJellyfin()?jellyfin.cached():plex.cached());}
    boolean uses(String pkg){return both()||pkg.equals(JellyfinClient.PACKAGE)==isJellyfin();}
    boolean linked(String pkg){return pkg.equals(JellyfinClient.PACKAGE)?jellyfin.connected():plex.connected();}
    List<PlexClient.Film> resume()throws Exception{if(!connected())return Collections.emptyList();if(!both())return decorate(isJellyfin()?jellyfin.resume():plex.resume());List<PlexClient.Film> out=new ArrayList<>();Exception failure=null;try{out.addAll(plex.resume());}catch(Exception e){if(Thread.currentThread().isInterrupted())throw e;failure=e;}try{out.addAll(jellyfin.resume());}catch(Exception e){if(Thread.currentThread().isInterrupted()||failure!=null&&out.isEmpty())throw e;}return decorate(merge(out,Collections.emptyList()));}
    List<PlexClient.Film> homeFeed(String row)throws Exception{if(!row.equals("recent")&&!row.equals("library"))return homeRow(row);List<PlexClient.Film> out=new ArrayList<>();for(PlexClient.Film f:library())if(!f.continuing&&out.size()<12)out.add(f);return out;}
    List<PlexClient.Film> library()throws Exception{if(!both())return decorate(isJellyfin()?jellyfin.library():plex.library());List<PlexClient.Film> a,b;Exception failure=null;try{a=plex.library();}catch(Exception error){if(Thread.currentThread().isInterrupted())throw error;failure=error;a=plex.cached();}try{b=jellyfin.library();}catch(Exception error){if(Thread.currentThread().isInterrupted())throw error;b=jellyfin.cached();if(failure!=null&&a.isEmpty()&&b.isEmpty())throw error;}return decorate(merge(a,b));}
    List<PlexClient.Section> sections()throws Exception{if(!both())return isJellyfin()?jellyfin.sections():plex.sections();List<PlexClient.Section> out=new ArrayList<>();Exception failure=null;try{for(PlexClient.Section s:plex.sections())out.add(new PlexClient.Section("plex:"+s.key,"Plex · "+s.title,s.type));}catch(Exception e){failure=e;}try{for(PlexClient.Section s:jellyfin.sections())out.add(new PlexClient.Section("jellyfin:"+s.key,"Jellyfin · "+s.title,s.type));}catch(Exception e){if(failure!=null)throw e;}return out;}
    boolean sectionJf(PlexClient.Section s){return s.key.startsWith("jellyfin:")||!s.key.startsWith("plex:")&&isJellyfin();}
    private PlexClient.Section plain(PlexClient.Section s){int at=s.key.indexOf(':');return at<0?s:new PlexClient.Section(s.key.substring(at+1),s.title,s.type);}
    PlexClient.LibraryPage page(PlexClient.Section s,int offset)throws Exception{return page(s,offset,new CatalogFilters.Query());}
    static final class Search {final List<PlexClient.Film> films=new ArrayList<>();boolean more,partial;}
    Search search(String query,int page,android.os.CancellationSignal cancel)throws Exception{
        if(page<0||page>1000)throw new IOException("Invalid search page");Search out=new Search();String owner=identity();Exception failure=null;int successes=0,offset=page*PlexClient.PAGE_SIZE;
        for(int source=0;source<3;source++){
            boolean jf=source==2;if(jf?!(both()||isJellyfin()):!(!isJellyfin()||both()))continue;cancel.throwIfCanceled();
            try{PlexClient.LibraryPage result=jf?jellyfin.search(query,offset):plex.search(query,source==0?"movie":"show",offset);cancel.throwIfCanceled();out.films.addAll(result.films);out.more|=result.hasNext();successes++;}
            catch(Exception error){cancel.throwIfCanceled();if(Thread.currentThread().isInterrupted())throw error;failure=error;out.partial=true;}
        }
        if(!owner.equals(identity()))throw new IOException("Library account changed");if(successes==0&&failure!=null)throw failure;decorate(out.films);return out;
    }
    PlexClient.LibraryPage page(PlexClient.Section s,int offset,CatalogFilters.Query q)throws Exception{PlexClient.LibraryPage p=sectionJf(s)?jellyfin.page(plain(s),offset,q):plex.page(plain(s),offset,q);return new PlexClient.LibraryPage(decorate(p.films),p.offset,p.total,p.received);}
    CatalogFilters.Options filters(PlexClient.Section s)throws Exception{return sectionJf(s)?jellyfin.filters(plain(s)):plex.filters(plain(s));}
    CatalogFilters.Choices choices(PlexClient.Section s,CatalogFilters.Facet f,int offset,String search)throws Exception{return sectionJf(s)?jellyfin.choices(plain(s),f,offset,search):plex.choices(plain(s),f,offset,search);}
    boolean collectionAccountValid(LibraryCollection p){return p.provider.equals("Jellyfin")?jellyfin.connected()&&p.account.equals(PlexClient.profileKey(jellyfin.identity())):plex.connected()&&p.account.equals(PlexClient.profileKey(plex.identity()));}
    boolean validCollection(LibraryCollection p){return collectionAccountValid(p)&&(p.provider.equals("Jellyfin")?both()||isJellyfin():both()||!isJellyfin());}
    List<LibraryCollection> pinnedCollections(){List<LibraryCollection> out=new ArrayList<>();for(LibraryCollection p:LibraryCollection.pinned(context))if(validCollection(p))out.add(p);return out;}
    List<SectionSource> collectionSources()throws Exception{List<SectionSource> out=new ArrayList<>();if(plex.connected())try{for(PlexClient.Section section:plex.sections())if(out.size()<64)out.add(new SectionSource("plex:"+section.key,"Plex · "+section.title));}catch(Exception unavailable){if(Thread.currentThread().isInterrupted()||!jellyfin.connected())throw unavailable;}if(jellyfin.connected())out.add(new SectionSource("jellyfin:root","Jellyfin"));return out;}
    static final class SectionSource {final String key,title;SectionSource(String key,String title){this.key=key;this.title=title;}}
    LibraryCollection.Page collectionPage(String source,int offset)throws Exception{
        if(offset<0||offset>1_200_000)throw new IOException("Invalid collection offset");
        if(source.equals("jellyfin:root")&&jellyfin.connected())return jellyfin.collectionPage(offset);
        if(!source.matches("plex:[0-9]{1,20}")||!plex.connected())throw new IOException("Invalid collection source");
        String section=source.substring(5);
        for(PlexClient.Section s:plex.sections())if(s.key.equals(section))return plex.collectionPage(s,offset);
        throw new IOException("Collection source unavailable");
    }
    void toggleCollection(LibraryCollection item)throws Exception{if(!collectionAccountValid(item))throw new IOException("Library account changed");List<LibraryCollection> before=LibraryCollection.pinned(context),valid=new ArrayList<>();for(LibraryCollection p:before)if(collectionAccountValid(p))valid.add(p);if(before.size()!=valid.size()){JSONArray saved=new JSONArray();for(LibraryCollection p:valid)saved.put(p.json());VelaAccountScope.prefs(context,"vela-collections").edit().putString("pins",saved.toString()).commit();}LibraryCollection.toggle(context,item);}
    List<PlexClient.Film> collectionHome(LibraryCollection item)throws Exception{if(!validCollection(item))return Collections.emptyList();PlexClient.LibraryPage p=item.provider.equals("Jellyfin")?jellyfin.collectionItems(item.key,0,8,"Movie,Series"):plex.collectionItems(item.key,0,8);return decorate(p.films);}
    List<PlexClient.Film> homeRow(String row)throws Exception{
        VelaHomeRows.type(row);
        if(!connected())return Collections.emptyList();
        if(!both())return decorate(isJellyfin()?jellyfin.homeRow(row):plex.homeRow(row));
        List<PlexClient.Film> a=Collections.emptyList(),b=Collections.emptyList();Exception failure=null;
        try{a=plex.homeRow(row);}catch(Exception e){if(Thread.currentThread().isInterrupted())throw e;failure=e;}
        try{b=jellyfin.homeRow(row);}catch(Exception e){if(Thread.currentThread().isInterrupted()||failure!=null&&a.isEmpty())throw e;}
        return decorate(VelaHomeRows.merge(row,a,b));
    }
    PlexClient.Film detail(PlexClient.Film item)throws Exception{String identity=identityFor(item);PlexClient.Film fresh=jf(item)?jellyfin.item(item.key):plex.item(item.key);if(!identity.equals(identityFor(item)))throw new IOException("Library account changed");if(fresh!=null)decorate(Arrays.asList(fresh));return fresh;}
    PlexClient.LibraryPage children(PlexClient.Film parent,int offset)throws Exception{String identity=identityFor(parent);PlexClient.LibraryPage page=jf(parent)?jellyfin.children(parent,offset):plex.children(parent,offset);if(!identity.equals(identityFor(parent)))throw new IOException("Library account changed");return new PlexClient.LibraryPage(decorate(page.films),page.offset,page.total,page.received);}
    String imageIdentity(String path){boolean jf=path.startsWith("vela-jellyfin:")||!path.startsWith("vela-plex:")&&isJellyfin();return jf?"Jellyfin|"+jellyfin.identity():"Plex|"+plex.identity();}
    void writeImage(String path,int w,int h,boolean transparent,OutputStream out)throws IOException{
        if(path.startsWith("vela-jellyfin:"))jellyfin.writeImage(path.substring(14),w,h,transparent,out);
        else if(path.startsWith("vela-plex:"))plex.writeImage(path.substring(10),w,h,transparent,out);
        else if(isJellyfin())jellyfin.writeImage(path,w,h,transparent,out);
        else plex.writeImage(path,w,h,transparent,out);
    }
    byte[] avatar()throws Exception{return isJellyfin()?jellyfin.avatar():plex.avatarImage(plex.prefs.getString("accountToken",""));}
    boolean canMarkWatched(PlexClient.Film f){return f!=null&&f.continuing&&!f.tvSource&&("movie".equals(f.type)||"episode".equals(f.type))&&(jf(f)?jellyfin.connected():f.packageName.equals("com.plexapp.android")&&plex.connected());}
    void markWatched(PlexClient.Film f,String expected)throws Exception{String source=identityFor(f);if(!canMarkWatched(f)||!expected.equals(source)&&!(expected.equals(identity())&&uses(f.packageName)))throw new IOException("Library account changed");if(jf(f))jellyfin.markWatched(f.key,source.substring("Jellyfin|".length()));else plex.markWatched(f.key,source.substring("Plex|".length()));}
    JSONObject reference(PlexClient.Film f)throws Exception{
        if(f.tvSource||!Arrays.asList("com.plexapp.android",JellyfinClient.PACKAGE).contains(f.packageName))return null;
        String account=PlexClient.profileKey(jf(f)?jellyfin.identity():plex.identity());
        JSONObject ref=new JSONObject().put("id","media:"+PlexClient.profileKey(f.packageName+"|"+account+"|"+f.key))
                .put("kind","media").put("provider",jf(f)?"Jellyfin":"Plex").put("key",f.key)
                .put("account",account).put("title",VelaWorkspace.clean(f.title,320));
        if("episode".equals(f.type)){
            List<String> detail=new ArrayList<>();
            String number=VelaWorkspace.clean(f.episodeLabel,48),name=VelaWorkspace.clean(f.detailTitle,240);
            if(!number.isEmpty())detail.add(number);
            if(!name.isEmpty()&&!name.equals(f.title)&&!name.equals(number))detail.add(name);
            if(!detail.isEmpty())ref.put("episode",String.join(" · ",detail));
        }
        return ref;
    }
    PlexClient.Film resolve(JSONObject ref)throws Exception{boolean jf=ref.optString("provider").equals("Jellyfin");String expected=PlexClient.profileKey(jf?jellyfin.identity():plex.identity());if(!ref.optString("account").equals(expected))return null;PlexClient.Film f=jf?jellyfin.item(ref.optString("key")):plex.item(ref.optString("key"));if(f!=null)decorate(Arrays.asList(f));return f;}
    Intent open(PlexClient.Film f){
        if(f==null)return null;if(jf(f)){String id=JellyfinClient.guid(f.key);Intent i=HomeApps.launchIntent(context.getPackageManager(),JellyfinClient.PACKAGE);return id.isEmpty()||i==null?null:i.putExtra("ItemId",id).putExtra("HideSplash",true);}
        if(!f.packageName.equals("com.plexapp.android"))return null;
        boolean modern=true;try{modern=PlexClient.modernLinks(context.getPackageManager().getPackageInfo("com.plexapp.android",0).versionName);}catch(android.content.pm.PackageManager.NameNotFoundException unavailable){}
        String uri=plex.openUri(f,modern);if(uri==null)return null;Intent preferred=plexIntent(uri,f.continuing);
        if(preferred.resolveActivity(context.getPackageManager())!=null)return preferred;
        String server=plex.prefs.getString("serverId","");for(boolean family:new boolean[]{modern,!modern}){
            String route=PlexClient.detailUri(server,f,family);if(route==null||route.equals(uri))continue;Intent alternate=plexIntent(route,f.continuing);if(alternate.resolveActivity(context.getPackageManager())!=null)return alternate;
        }
        // Starting the specific intent reports a real failure; never silently replace it with Plex Home.
        return preferred;
    }
    private static Intent plexIntent(String uri,boolean resume){Intent i=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(uri)).setPackage("com.plexapp.android");if(!resume)i.putExtra("android.intent.extra.START_PLAYBACK",false);return i;}
}
