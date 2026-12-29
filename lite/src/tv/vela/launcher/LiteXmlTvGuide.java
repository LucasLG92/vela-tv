package tv.vela.launcher;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.CancellationSignal;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.GZIPInputStream;

/** Streaming public programme metadata. No playlists, stream URLs, IPTV accounts or playback code. */
final class LiteXmlTvGuide {
    List<VelaShows.Airing> airings(Map<Long,String> tuned,String query,int page,CancellationSignal signal){
        return airings(tuned,VelaGuideSearch.Titles.page(query,page),signal);
    }
    List<VelaShows.Airing> airings(Map<Long,String> tuned,VelaGuideSearch.Titles titles,CancellationSignal signal){
        long now=System.currentTimeMillis()/1000;
        try{return antennaWindow(tuned,titles,signal,now,now+48*3600,0);}
        catch(RuntimeException unavailable){signal.throwIfCanceled();return Collections.emptyList();}
    }
    private List<VelaShows.Airing> antennaWindow(Map<Long,String> tuned,VelaGuideSearch.Titles titles,CancellationSignal signal,long from,long to,int genre){
        if(!enabled()||!file.isFile())return Collections.emptyList();
        Map<String,String> names=new LinkedHashMap<>();
        for(String name:tuned.values())names.putIfAbsent(match(name),name);
        try(SQLiteDatabase db=open()){
            return VelaGuideSearch.readWindow(context,db,names,"name",null,titles,signal,from,to,genre);
        }
    }
    static final String URL="https://raw.githubusercontent.com/davidmuma/EPG_dobleM/master/guiafanart.xml.gz";
    static final int MAX_COMPRESSED=16*1024*1024,MAX_XML=128*1024*1024,MAX_DB=8*1024*1024;
    private static final ReentrantLock IMPORT=new ReentrantLock();
    private final Context context;private final File file;
    LiteXmlTvGuide(Context c){this(c,"programmes.db");}
    LiteXmlTvGuide(Context c,String name){context=c.getApplicationContext();File folder=new File(context.getCacheDir(),"antenna-epg");folder.mkdirs();file=new File(folder,name);}
    private boolean enabled(){return VelaWorkspace.prefs(context,"lite_tv").getBoolean("online_guide",true);}
    void invalidate(){context.getSharedPreferences("lite_xmltv",0).edit().remove("attempt").putBoolean("refresh",true).apply();}
    private SQLiteDatabase open(){
        return VelaDatabase.guide(file,MAX_DB,2,LiteXmlTvGuide::migrate);
    }
    private static void migrate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS meta (id INTEGER PRIMARY KEY, catalog TEXT, updated INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS aliases (name TEXT, channel TEXT, PRIMARY KEY(name,channel))");
        db.execSQL("CREATE TABLE IF NOT EXISTS logos (channel TEXT PRIMARY KEY, image TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS programmes (channel TEXT, start INTEGER, end INTEGER, title TEXT, description TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS guide_options(channel TEXT PRIMARY KEY,name TEXT)");boolean hasCategory=false;try(Cursor cols=db.rawQuery("PRAGMA table_info(programmes)",null)){while(cols.moveToNext())if(cols.getString(1).equals("category"))hasCategory=true;}if(!hasCategory){db.execSQL("ALTER TABLE programmes ADD COLUMN category TEXT NOT NULL DEFAULT ''");
        db.execSQL("UPDATE meta SET updated=0");}
        db.delete("programmes","start<=0",null);
        VelaDiscovery.ensureEvents(db);
        VelaDiscovery.ensureArtwork(db);
        db.execSQL("CREATE INDEX IF NOT EXISTS schedule ON programmes(channel,start,end)");
    }
    static String match(String value){String n=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceFirst("\\.tv$","").replaceAll("\\b(uhd|fhd|hd|sd|4k|8k|720p?|1080p?)\\b","").replaceAll("[^a-z0-9+]","");switch(n){case "a3series":return "atreseries";case "bemadtv":return "bemad";case "realmadridtv":return "realmadrid";case "tdp":return "teledeporte";case "24horas":return "24h";case "hdcastillalamancha":case "cmm":return "castillalamancha";case "factoriadeficcion":return "fdf";case "13tv":case "trecetv":return "trece";default:return n;}}
    private Set<String> wanted(List<LiveTvData.Channel> channels,VelaGuideFix.Corrections fixes){
        Set<String> keys=new TreeSet<>();
        for(LiveTvData.Channel c:channels){
            String name=match(c.name);
            if(!name.isEmpty())keys.add(name);
            String id=fixes.get(c.name).alias;
            if(!id.isEmpty())keys.add("id:"+id);
        }
        return keys;
    }
    private static String signature(Set<String> keys,VelaGuideFix.ImportWindow window){return LiveTvData.hash("titles-v2|"+URL+"|"+keys+window.key);}
    private static void check(CancellationSignal signal)throws InterruptedIOException{if(signal.isCanceled()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");}
    boolean refresh(List<LiveTvData.Channel> channels,CancellationSignal signal)throws Exception {
        if(!enabled()||channels.isEmpty()||!IMPORT.tryLock())return false;
        android.content.SharedPreferences prefs=context.getSharedPreferences("lite_xmltv",0);HttpURLConnection connection=null;
        try{
            check(signal);
            VelaGuideFix.Corrections fixes=new VelaGuideFix.Corrections(context);
            VelaGuideFix.ImportWindow window=new VelaGuideFix.ImportWindow(fixes);
            Set<String> targets=wanted(channels,fixes);
            long now=System.currentTimeMillis(),updated=0;String catalog="",key=signature(targets,window);try(SQLiteDatabase db=open();Cursor c=db.rawQuery("SELECT catalog,updated FROM meta WHERE id=1",null)){if(c.moveToFirst()){catalog=c.getString(0);updated=c.getLong(1);}}
            if(!prefs.getBoolean("refresh",false)&&catalog.equals(key)&&now>=updated&&now-updated<4*3600_000L)return false;
            long attempt=prefs.getLong("attempt",0);if(key.equals(prefs.getString("attempt_catalog",""))&&now>=attempt&&now-attempt<15*60_000L)return false;prefs.edit().putLong("attempt",now).putString("attempt_catalog",key).apply();
            connection=(HttpURLConnection)new URL(URL).openConnection();connection.setConnectTimeout(12000);connection.setReadTimeout(15000);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("Accept-Encoding","identity");connection.setRequestProperty("User-Agent","Vela-Lite-Guide/0.2");final HttpURLConnection active=connection;signal.setOnCancelListener(active::disconnect);
            if(connection.getResponseCode()!=200||connection.getContentLengthLong()>MAX_COMPRESSED)throw new IOException("Guide unavailable");
            try(InputStream in=new GZIPInputStream(new Limited(connection.getInputStream(),MAX_COMPRESSED,signal),16384)){importGuide(in,targets,System.currentTimeMillis()/1000,signal,window);}prefs.edit().putBoolean("refresh",false).apply();return true;
        }catch(Exception failed){if(signal.isCanceled()||Thread.currentThread().isInterrupted()||failed instanceof InterruptedIOException)prefs.edit().remove("attempt").apply();throw failed;}
        finally{signal.setOnCancelListener(null);if(connection!=null)connection.disconnect();IMPORT.unlock();}
    }
    static long timestamp(String value){return XmlTvTime.parse(value);}
    private static boolean indexStation(SQLiteDatabase db,SQLiteStatement alias,Set<String> wanted,String id,Set<String> names){
        ContentValues option=new ContentValues();
        option.put("channel",id);option.put("name",names.toString());
        db.insertWithOnConflict("guide_options",null,option,SQLiteDatabase.CONFLICT_REPLACE);
        boolean found=wanted.contains("id:"+id);
        for(String name:names){
            if(name.isEmpty()||!wanted.contains(name))continue;
            alias.bindString(1,name);alias.bindString(2,id);alias.executeInsert();
            found=true;
        }
        return found;
    }
    void importGuide(InputStream raw,List<LiveTvData.Channel> channels,long now,CancellationSignal signal)throws Exception {
        VelaGuideFix.Corrections fixes=new VelaGuideFix.Corrections(context);
        importGuide(raw,wanted(channels,fixes),now,signal,new VelaGuideFix.ImportWindow(fixes));
    }
    private void importGuide(InputStream raw,Set<String> wanted,long now,CancellationSignal signal,VelaGuideFix.ImportWindow window)throws Exception {
        Set<String> stations=new HashSet<>(),ids=new HashSet<>();XmlPullParser xml=Xml.newPullParser();xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,false);xml.setInput(new Limited(raw,MAX_XML,signal),null);
        try(XmlTvIntervals intervals=new XmlTvIntervals(file.getParentFile(),MAX_XML,signal);SQLiteDatabase db=open();SQLiteStatement alias=db.compileStatement("INSERT OR IGNORE INTO aliases(name,channel) VALUES (?,?)");SQLiteStatement programme=db.compileStatement("INSERT INTO programmes(channel,start,end,title,description,category,event_id,image) VALUES (?,?,?,?,?,?,?,?)")){
            XmlTvTime.Reader clock=new XmlTvTime.Reader();
            class Store implements XmlTvIntervals.Sink {
                int stored;
                boolean hasUpcoming;
                public void add(String id,long from,long to,String title,String description,String image,
                                String category,String eventId)throws Exception {
                    if(!window.overlaps(id,from,to,now-3600,now+48*3600))return;
                    if(!hasUpcoming&&window.overlaps(id,from,to,now,now+48*3600))hasUpcoming=true;
                    if(++stored>16000)throw new IOException("Storage limit");
                    programme.bindString(1,id);programme.bindLong(2,from);programme.bindLong(3,to);
                    programme.bindString(4,title);programme.bindString(5,description);programme.bindString(6,category);
                    programme.bindString(7,eventId);programme.bindString(8,image);programme.executeInsert();
                }
            }
            Store store=new Store();
            db.setMaximumSize(MAX_DB);db.beginTransactionNonExclusive();try{db.delete("aliases",null,null);db.delete("logos",null,null);db.delete("guide_options",null,null);db.delete("programmes",null,null);String id="",kind="",image="",title="",description="",eventId="",eventSystem="",eventValue="";XmlTvCategories categories=new XmlTvCategories();StringBuilder value=new StringBuilder();Set<String> names=new HashSet<>();boolean inName=false,inTitle=false,inDescription=false,inCategory=false,inEvent=false,keep=false,complete=false;long from=0,to=0;int events=0,declared=0,scanned=0;
                for(int event=xml.nextToken();event!=XmlPullParser.END_DOCUMENT;event=xml.nextToken()){check(signal);if(++events>8_000_000||event==XmlPullParser.DOCDECL)throw new IOException("Unsupported XMLTV");
                    if(event==XmlPullParser.START_TAG){String tag=xml.getName();if(xml.getDepth()>32||xml.getDepth()==1&&!tag.equals("tv"))throw new IOException("Unsupported XMLTV root");if(tag.equals("channel")&&xml.getDepth()==2){if(++declared>8192)throw new IOException("Channel limit");id=xml.getAttributeValue(null,"id");if(id==null||id.length()>256||id.trim().isEmpty())throw new IOException("Channel ID limit");
                            stations.add(id);if(stations.size()>8192)throw new IOException("Channel limit");kind="channel";names.clear();names.add(match(id));image="";}
                        else if(tag.equals("icon")&&kind.equals("channel")){String u=xml.getAttributeValue(null,"src");if(logoUrl(u))image=u;}
                        else if(tag.equals("display-name")&&kind.equals("channel")){inName=true;value.setLength(0);}
                        else if(tag.equals("programme")&&xml.getDepth()==2){
                            if(++scanned>400000)throw new IOException("Programme limit");
                            id=xml.getAttributeValue(null,"channel");
                            if(id!=null&&id.length()<=256&&!id.trim().isEmpty()&&stations.add(id)){
                                if(stations.size()>8192)throw new IOException("Channel limit");
                                if(indexStation(db,alias,wanted,id,Collections.singleton(match(id))))ids.add(id);
                            }
                            boolean relevant=ids.contains(id);from=relevant?clock.parse(xml.getAttributeValue(null,"start")):0;
                            String stop=xml.getAttributeValue(null,"stop");to=relevant?clock.parse(stop):0;
                            keep=relevant&&from>0&&(stop==null||to>from);
                            if(keep){
                                intervals.record(id,from);
                                keep=window.overlaps(id,from,stop==null?now+48*3600:to,now-3600,now+48*3600);
                            }
                            image="";title="";description="";categories.clear();eventId=eventValue=eventSystem="";inEvent=false;kind="programme";}
                        else if(tag.equals("icon")&&kind.equals("programme")&&keep&&xml.getDepth()==3&&image.isEmpty())image=VelaProgrammeArt.url(xml.getAttributeValue(null,"src"));else if(tag.equals("episode-num")&&keep){eventSystem=xml.getAttributeValue(null,"system");eventValue="";inEvent=true;}else if(tag.equals("title")&&keep)inTitle=title.isEmpty();else if(tag.equals("desc")&&keep&&xml.getDepth()==3)inDescription=description.isEmpty();else if(tag.equals("category")&&keep&&xml.getDepth()==3){categories.beginLabel();inCategory=true;}
                    }else if(event==XmlPullParser.TEXT||event==XmlPullParser.CDSECT||event==XmlPullParser.ENTITY_REF){String text=xml.getText();if(text!=null){if(inName&&value.length()<160)value.append(text,0,Math.min(160-value.length(),text.length()));if(inTitle&&title.length()<512)title+=text.substring(0,Math.min(512-title.length(),text.length()));if(inEvent&&eventValue.length()<64)eventValue+=text.substring(0,Math.min(text.length(),64-eventValue.length()));if(inCategory)categories.append(text);if(inDescription&&description.length()<1000)description+=text.substring(0,Math.min(1000-description.length(),text.length()));}}
                    else if(event==XmlPullParser.END_TAG){String tag=xml.getName();if(tag.equals("tv")&&xml.getDepth()==1)complete=true;if(tag.equals("display-name")){inName=false;if(names.size()<32)names.add(match(value.toString()));}
                        else if(tag.equals("channel")&&xml.getDepth()==2){if(indexStation(db,alias,wanted,id,names)){ids.add(id);if(!image.isEmpty()){ContentValues row=new ContentValues();row.put("channel",id);row.put("image",image);db.insertWithOnConflict("logos",null,row,SQLiteDatabase.CONFLICT_REPLACE);}}kind="";}
                        else if(tag.equals("episode-num")){inEvent=false;String stable=VelaDiscovery.eventId(eventSystem,eventValue.trim());if(!stable.isEmpty())eventId=stable;}else if(tag.equals("title")&&inTitle){title=XmlTvTitle.plain(title);inTitle=false;}else if(tag.equals("desc")&&inDescription&&xml.getDepth()==3){description=description.trim();inDescription=false;}else if(tag.equals("category")&&xml.getDepth()==3)inCategory=false;
                        else if(tag.equals("programme")&&xml.getDepth()==2){if(keep&&!title.isEmpty()){
                            if(to==0)intervals.defer(id,from,title,description,image,categories.value(),eventId);
                            else store.add(id,from,to,title,description,image,categories.value(),eventId);
                        }keep=inTitle=inDescription=false;kind="";}
                    }
                }
                intervals.resolve(store);
                if(!complete||!store.hasUpcoming)throw new IOException("No complete matching schedule");
                ContentValues meta=new ContentValues();meta.put("id",1);meta.put("catalog",signature(wanted,window));meta.put("updated",System.currentTimeMillis());db.insertWithOnConflict("meta",null,meta,SQLiteDatabase.CONFLICT_REPLACE);db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }
    }
    List<VelaShows.Airing> discover(Map<Long,String> tuned,int mode,int genre,int page,CancellationSignal signal){
        long[] window=VelaDiscovery.bounds(mode);
        return antennaWindow(tuned,VelaGuideSearch.Titles.page("",page),signal,window[0],window[1],genre);
    }
    private static String resolve(SQLiteDatabase db,String name){return VelaGuideSearch.uniqueChannel(db,"name",match(name));}
    Map<String,List<LiveTvData.Programme>> read(List<LiveTvData.Channel> visible,long from,long to,CancellationSignal signal){
        Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
        if(!enabled()||!file.exists()||visible.isEmpty())return result;
        try(SQLiteDatabase db=open()){
            VelaGuideFix.Corrections fixes=new VelaGuideFix.Corrections(context);
            int count=0;
            for(LiveTvData.Channel channel:visible){
                check(signal);
                if(++count>13)break;
                VelaGuideFix.Correction fix=fixes.get(channel.name);
                String id=fix.alias.isEmpty()?resolve(db,channel.name):fix.alias;
                if(id.isEmpty())continue;
                long offset=fix.offset;
                List<LiveTvData.Programme> list=new ArrayList<>();
                try(Cursor c=db.rawQuery("SELECT start,end,title,description,image FROM programmes WHERE channel=? AND end>? AND start<? ORDER BY start LIMIT 32",
                        new String[]{id,Long.toString(from-offset),Long.toString(to-offset)})){
                    while(c.moveToNext())list.add(new LiveTvData.Programme(c.getLong(0)+offset,c.getLong(1)+offset,c.getString(2),c.getString(3),c.getString(4)));
                }
                if(!list.isEmpty())result.put(channel.id,list);
            }
        }catch(Exception unavailable){}
        return result;
    }
    String logo(LiveTvData.Channel channel){return logo(channel,VelaGuideFix.alias(context,channel.name));}
    String logo(LiveTvData.Channel channel,String mapping){if(!enabled()||!file.exists())return "";try(SQLiteDatabase db=open()){String id=mapping;if(id.isEmpty())id=resolve(db,channel.name);try(Cursor c=db.rawQuery("SELECT image FROM logos WHERE channel=?",new String[]{id})){return c.moveToFirst()?c.getString(0):"";}}catch(RuntimeException unavailable){return "";}}
    File logoFile(LiveTvData.Channel channel)throws IOException{return logoFile(channel,VelaGuideFix.alias(context,channel.name));}
    File logoFile(LiveTvData.Channel channel,String mapping)throws IOException {String url=logo(channel,mapping);if(!logoUrl(url)||Thread.currentThread().isInterrupted())return null;File folder=new File(file.getParentFile(),"logos");folder.mkdirs();File cached=new File(folder,LiveTvData.hash(url)+".png");if(cached.isFile()&&cached.length()<=256*1024&&System.currentTimeMillis()-cached.lastModified()<7*86400_000L)return cached;HttpURLConnection connection=null;File part=null;try{connection=(HttpURLConnection)new URL(url).openConnection();connection.setConnectTimeout(6000);connection.setReadTimeout(6000);connection.setInstanceFollowRedirects(false);if(connection.getResponseCode()!=200||connection.getContentLengthLong()>256*1024)throw new IOException("Logo unavailable");part=File.createTempFile("logo-",".part",folder);try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(part)){byte[] buffer=new byte[8192];int total=0;for(int n;(n=in.read(buffer))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if((total+=n)>256*1024)throw new IOException("Logo limit");out.write(buffer,0,n);}}if(cached.exists())cached.delete();if(!part.renameTo(cached))throw new IOException("Logo cache unavailable");File[] files=folder.listFiles((dir,name)->name.endsWith(".png"));if(files!=null){Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());long bytes=0;for(int i=0;i<files.length;i++){bytes+=files[i].length();if(i>=48||bytes>2*1024*1024)files[i].delete();}}return cached;}catch(IOException offline){return cached.isFile()&&cached.length()<=256*1024?cached:null;}finally{if(part!=null)part.delete();if(connection!=null)connection.disconnect();}}
    static boolean logoUrl(String url){if(url==null||url.length()>1024)return false;try{URI uri=new URI(url);return "https".equals(uri.getScheme())&&"raw.githubusercontent.com".equals(uri.getHost())&&uri.getRawUserInfo()==null&&uri.getPort()==-1&&uri.getRawPath().startsWith("/davidmuma/picons_dobleM/")&&uri.getRawQuery()==null;}catch(URISyntaxException bad){return false;}}
    static final class Limited extends FilterInputStream {private final long limit;private final CancellationSignal signal;private long bytes;Limited(InputStream in,long limit,CancellationSignal signal){super(in);this.limit=limit;this.signal=signal;}private void count(int n)throws IOException{check(signal);if(n>0&&(bytes+=n)>limit)throw new IOException("XMLTV byte limit");}public int read()throws IOException{int n=in.read();count(n<0?0:1);return n;}public int read(byte[] b,int off,int len)throws IOException{int n=in.read(b,off,len);count(n);return n;}}
}
