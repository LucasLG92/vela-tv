package tv.vela.launcher;

import android.content.*;import android.database.*;import android.database.sqlite.*;import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;import java.io.*;import java.net.*;import java.util.*;import java.util.zip.GZIPInputStream;

/** Disk-indexed external XMLTV. Only the visible channel/time window enters memory. */
final class XmlTvGuide {
    List<VelaShows.Airing> antennaAirings(Map<Long,String> tuned,String query,int page,android.os.CancellationSignal signal)throws Exception{
        return antennaAirings(tuned,VelaGuideSearch.Titles.page(query,page),signal);
    }
    List<VelaShows.Airing> antennaAirings(Map<Long,String> tuned,VelaGuideSearch.Titles titles,android.os.CancellationSignal signal)throws Exception{
        long now=System.currentTimeMillis()/1000;
        return antennaWindow(tuned,titles,signal,now,now+48*3600,0);
    }
    private List<VelaShows.Airing> antennaWindow(Map<Long,String> tuned,VelaGuideSearch.Titles titles,android.os.CancellationSignal signal,long from,long to,int genre)throws Exception{
        File file=new File(context.getCacheDir(),"tv-guide/xmltv.db");
        String address=url();
        if(address.isEmpty()||!file.isFile())return Collections.emptyList();
        Map<String,String> names=new LinkedHashMap<>();
        for(String name:tuned.values())names.putIfAbsent("name:"+TvChannelNames.match(name),name);
        try(SQLiteDatabase db=open();Cursor meta=db.rawQuery("SELECT source FROM meta WHERE id=1",null)){
            if(!meta.moveToFirst()||!meta.getString(0).equals(LiveTvData.hash(address)))return Collections.emptyList();
            return VelaGuideSearch.readWindow(context,db,names,"alias",XmlTvGuide::fallbackAlias,titles,signal,from,to,genre);
        }
    }
    static final String DEFAULT_URL="https://raw.githubusercontent.com/davidmuma/EPG_dobleM/master/guiafanart.xml.gz";
    static final int MAX_BYTES=64*1024*1024,MAX_DB=24*1024*1024;
    private final Context context;private final SharedPreferences settings;private final TvPrivateData secrets;
    XmlTvGuide(Context c){context=c.getApplicationContext();settings=c.getSharedPreferences("xmltv",0);secrets=new TvPrivateData(c);}
    // Never create a database just to display a settings subtitle.
    long lastUpdated(String address)throws Exception{
        if(!new File(context.getCacheDir(),"tv-guide/xmltv.db").isFile())return 0;
        try(SQLiteDatabase db=open();Cursor row=db.rawQuery("SELECT source,updated FROM meta WHERE id=1",null)){
            return row.moveToFirst()&&LiveTvData.hash(address).equals(row.getString(0))?row.getLong(1):0;
        }
    }
    String url()throws Exception{return settings.getBoolean("native",false)?"":settings.contains("url")?secrets.decode(settings.getString("url","")):DEFAULT_URL;}
    void configure(String value)throws Exception{String address=value.trim();if(!address.isEmpty()&&!LiveTvData.https(address))throw new IOException("HTTPS XMLTV required");SharedPreferences.Editor e=settings.edit().putBoolean("native",address.isEmpty()).remove("attempt").remove("attempt-source");if(address.isEmpty())e.remove("url");else e.putString("url",secrets.encode(address));if(!e.commit())throw new IOException("Could not save guide");}
    void invalidate(){settings.edit().putBoolean("refresh",true).remove("attempt").remove("attempt-source").apply();}
    private SQLiteDatabase open(){
        File folder=new File(context.getCacheDir(),"tv-guide");folder.mkdirs();
        return VelaDatabase.guide(new File(folder,"xmltv.db"),MAX_DB,7,XmlTvGuide::migrate);
    }
    private static void migrate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS meta (id INTEGER PRIMARY KEY, source TEXT, updated INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS aliases (alias TEXT, channel TEXT, PRIMARY KEY(alias,channel))");
        db.execSQL("CREATE TABLE IF NOT EXISTS programmes (channel TEXT, start INTEGER, end INTEGER, title TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS logos (channel TEXT PRIMARY KEY, image TEXT)");if(db.getVersion()<3){boolean category=false;try(Cursor columns=db.rawQuery("PRAGMA table_info(programmes)",null)){while(columns.moveToNext())if("category".equals(columns.getString(1)))category=true;}if(!category){db.execSQL("ALTER TABLE programmes ADD COLUMN category TEXT NOT NULL DEFAULT ''");
        db.execSQL("UPDATE meta SET updated=0");}db.setVersion(3);}if(db.getVersion()<4){db.execSQL("UPDATE meta SET updated=0");db.setVersion(4);}
        boolean hasCoverage;
        try(Cursor columns=db.rawQuery("SELECT * FROM meta LIMIT 0",null)){
            hasCoverage=columns.getColumnIndex("coverage")>=0;
        }
        if(!hasCoverage)db.execSQL("ALTER TABLE meta ADD COLUMN coverage TEXT NOT NULL DEFAULT ''");
        db.delete("programmes","start<=0",null);
        VelaDiscovery.ensureEvents(db);
        VelaDiscovery.ensureArtwork(db);
        db.execSQL("CREATE INDEX IF NOT EXISTS programme_time ON programmes(channel,start,end)");
    }
    private static final String PLAIN_GUIDE="https://raw.githubusercontent.com/davidmuma/EPG_dobleM/master/guiatv.xml";
    static String artworkFeed(String configured){
        // Only these public schedules are known to share channel IDs and programme times.
        return PLAIN_GUIDE.equals(configured)||(PLAIN_GUIDE+".gz").equals(configured)?DEFAULT_URL:configured;
    }
    private void downloadGuide(String address,String source,long now,VelaGuideFix.ImportWindow window)throws Exception{
        File folder=new File(context.getCacheDir(),"tv-guide");
        File file=File.createTempFile("xmltv-",".part",folder);
        try{
            LiveTvData.download(address,file,MAX_BYTES);
            try(InputStream input=new FileInputStream(file)){importGuide(input,source,now/1000,window);}
        }finally{file.delete();}
    }
    Map<String,LiveTvData.Guide> guide(List<LiveTvData.Channel> visible)throws Exception{
        if(visible.isEmpty())return Collections.emptyMap();
        refresh();
        return cached(visible);
    }
    Map<String,LiveTvData.Guide> cached(List<LiveTvData.Channel> visible)throws Exception{
        String address=url();
        if(address.isEmpty()||visible.isEmpty())return Collections.emptyMap();
        return read(visible,System.currentTimeMillis()/1000,LiveTvData.hash(address));
    }
    // A single download belongs to the guide, not to the page that started it.
    boolean refresh()throws Exception{
        String address=url();
        if(address.isEmpty())return false;
        String preferred=artworkFeed(address),source=LiveTvData.hash(address);
        boolean upgrade=!address.equals(preferred);
        VelaGuideFix.ImportWindow window=new VelaGuideFix.ImportWindow(context);
        String attemptSource=(upgrade?"fanart-v1|":"titles-v2|")+source+window.key;
        synchronized(XmlTvGuide.class){
            if(Thread.currentThread().isInterrupted()||!address.equals(url()))return false;
            long now=System.currentTimeMillis(),updated=0;
            String cached="",coverage="";
            try(SQLiteDatabase db=open();Cursor row=db.rawQuery("SELECT source,updated,coverage FROM meta WHERE id=1",null)){
                if(row.moveToFirst()){cached=row.getString(0);updated=row.getLong(1);coverage=row.getString(2);}
            }
            boolean recent=cached.equals(source)&&coverage.equals(window.key)&&now>=updated&&now-updated<4*3600_000L;
            boolean needsArtwork=upgrade&&!source.equals(settings.getString("artwork-source",""));
            long lastAttempt=settings.getLong("attempt",0);
            boolean retry=!attemptSource.equals(settings.getString("attempt-source",""))||now-lastAttempt>15*60_000||now<lastAttempt;
            if((!recent||needsArtwork||settings.getBoolean("refresh",false))&&retry){
                settings.edit().putBoolean("refresh",false).putString("attempt-source",attemptSource).putLong("attempt",now).commit();
                File[] leftover=new File(context.getCacheDir(),"tv-guide").listFiles((folder,name)->(name.startsWith("xmltv-")||name.startsWith("fetch-"))&&name.endsWith(".part"));
                if(leftover!=null)for(File old:leftover)if(old.isFile())old.delete();
                try{
                    try{
                        downloadGuide(preferred,source,now,window);
                        if(upgrade)settings.edit().putString("artwork-source",source).apply();
                    }catch(Exception unavailable){
                        if(!upgrade||recent||Thread.currentThread().isInterrupted())throw unavailable;
                        downloadGuide(address,source,now,window);
                        settings.edit().remove("artwork-source").apply();
                    }
                    return true;
                }catch(Exception failed){
                    if(Thread.currentThread().isInterrupted()){
                        settings.edit().putBoolean("refresh",true).remove("attempt").remove("attempt-source").commit();
                        throw failed;
                    }
                }
            }
            return false;
        }
    }
    private static void bind(SQLiteStatement statement,String alias,String channel){statement.bindString(1,alias);statement.bindString(2,channel);statement.executeInsert();}
    static String exact(String text){return "id:"+TvCatalogCache.normalize(text.trim());}
    private static void indexName(SQLiteStatement alias,String name,String channel){
        if(name.trim().isEmpty())return;
        bind(alias,exact(name),channel);
        String key=TvChannelNames.match(name);
        if(!key.isEmpty())bind(alias,"name:"+key,channel);
    }
    private static void indexStation(Set<String> stations,SQLiteStatement alias,String channel)throws IOException{
        if(stations.add(channel)){
            if(stations.size()>4096)throw new IOException("Channel limit");
            indexName(alias,channel,channel);
        }
    }
    void importGuide(InputStream raw,String source,long now)throws Exception{
        importGuide(raw,source,now,new VelaGuideFix.ImportWindow(context));
    }
    private void importGuide(InputStream raw,String source,long now,VelaGuideFix.ImportWindow window)throws Exception{
        try(PushbackInputStream peek=new PushbackInputStream(raw,2)){int a=peek.read(),b=peek.read();if(b>=0)peek.unread(b);if(a>=0)peek.unread(a);InputStream decoded=a==31&&b==139?new GZIPInputStream(peek):peek;
            XmlPullParser parser=Xml.newPullParser();
            try(XmlTvIntervals intervals=new XmlTvIntervals(context.getCacheDir(),128*1024*1024,null);InputStream schedule=new M3uClient.LimitedInput(decoded,128*1024*1024);SQLiteDatabase db=open();SQLiteStatement alias=db.compileStatement("INSERT OR IGNORE INTO aliases(alias,channel) VALUES (?,?)");SQLiteStatement programme=db.compileStatement("INSERT INTO programmes(channel,start,end,title,category,event_id,description,image) VALUES (?,?,?,?,?,?,?,?)")){
                parser.setInput(schedule,null);
                XmlTvTime.Reader clock=new XmlTvTime.Reader();
                Set<String> stations=new HashSet<>();boolean complete=false;
                class Store implements XmlTvIntervals.Sink {
                    boolean hasUpcoming;
                    int inserted, descriptionBudget=2*1024*1024, imageBudget=4*1024*1024;
                    public void add(String channel,long start,long end,String title,String description,String image,
                                    String category,String eventId)throws Exception {
                        if(!window.overlaps(channel,start,end,now-24*3600,now+48*3600))return;
                        indexStation(stations,alias,channel);
                        if(++inserted>100000)throw new IOException("Programme storage limit");
                        if(!window.overlaps(channel,start,end,now,now+24*3600)||description.length()*3>descriptionBudget)description="";
                        boolean upcoming=window.overlaps(channel,start,end,now,now+48*3600);
                        if(upcoming)hasUpcoming=true;
                        if(!upcoming||image.length()*3>imageBudget)image="";
                        descriptionBudget-=description.length()*3;
                        imageBudget-=image.length()*3;
                        programme.bindString(1,channel);programme.bindLong(2,start);programme.bindLong(3,end);
                        programme.bindString(4,title);programme.bindString(5,category);programme.bindString(6,eventId);
                        programme.bindString(7,description);programme.bindString(8,image);programme.executeInsert();
                    }
                }
                Store store=new Store();
                db.setMaximumSize(MAX_DB);db.beginTransactionNonExclusive();try{db.delete("aliases",null,null);db.delete("programmes",null,null);db.delete("logos",null,null);String channel="",title="",kind="",description="",programmeImage="",eventId="",eventSystem="",eventValue="";long start=0,end=0;boolean keep=false,inTitle=false,inName=false,inCategory=false,inEvent=false,inDescription=false;XmlTvCategories categories=new XmlTvCategories();StringBuilder name=new StringBuilder();int channels=0,events=0,programmes=0,names=0;
                    for(int event=parser.nextToken();event!=XmlPullParser.END_DOCUMENT;event=parser.nextToken()){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(++events>8_000_000||event==XmlPullParser.DOCDECL)throw new IOException("XMLTV limit");
                        if(event==XmlPullParser.START_TAG){String tag=parser.getName();
                            if(parser.getDepth()==1&&!tag.equals("tv"))throw new IOException("Unsupported XMLTV root");
                            if(tag.equals("channel")&&parser.getDepth()==2){if(++channels>4096)throw new IOException("Channel limit");channel=parser.getAttributeValue(null,"id");if(channel==null||channel.trim().isEmpty()||channel.length()>256)throw new IOException("Channel ID limit");kind="channel";names=0;indexStation(stations,alias,channel);}
                            else if(tag.equals("icon")&&kind.equals("channel")){String image=parser.getAttributeValue(null,"src");if(image!=null&&image.length()<=4096&&LiveTvData.https(image)){ContentValues logo=new ContentValues();logo.put("channel",channel);logo.put("image",secrets.encode(image));db.insertWithOnConflict("logos",null,logo,SQLiteDatabase.CONFLICT_REPLACE);}}
                            else if(tag.equals("display-name")&&kind.equals("channel")){name.setLength(0);inName=true;}
                            else if(tag.equals("programme")&&parser.getDepth()==2){if(++programmes>150000)throw new IOException("Programme limit");channel=parser.getAttributeValue(null,"channel");start=clock.parse(parser.getAttributeValue(null,"start"));String stop=parser.getAttributeValue(null,"stop");end=clock.parse(stop);
                                keep=start>0&&channel!=null&&channel.length()<=256&&!channel.trim().isEmpty()&&(stop==null||end>start);
                                if(keep){
                                    intervals.record(channel,start);
                                    keep=window.overlaps(channel,start,stop==null?now+48*3600:end,now-24*3600,now+48*3600);
                                }
                                title="";description=programmeImage="";inDescription=false;categories.clear();eventId=eventValue=eventSystem="";inEvent=false;kind="programme";}
                            else if(tag.equals("icon")&&kind.equals("programme")&&keep&&parser.getDepth()==3&&programmeImage.isEmpty())programmeImage=VelaProgrammeArt.url(parser.getAttributeValue(null,"src"));else if(tag.equals("desc")&&keep&&parser.getDepth()==3)inDescription=description.isEmpty();else if(tag.equals("episode-num")&&keep){eventSystem=parser.getAttributeValue(null,"system");eventValue="";inEvent=true;}else if(tag.equals("title")&&keep)inTitle=title.isEmpty();else if(tag.equals("category")&&keep&&parser.getDepth()==3){categories.beginLabel();inCategory=true;}
                        }else if(event==XmlPullParser.TEXT||event==XmlPullParser.CDSECT||event==XmlPullParser.ENTITY_REF){String text=parser.getText();if(text!=null){if(inDescription&&description.length()<1200)description+=text.substring(0,Math.min(text.length(),1200-description.length()));if(inName&&name.length()<160)name.append(text,0,Math.min(text.length(),160-name.length()));if(inEvent&&eventValue.length()<64)eventValue+=text.substring(0,Math.min(text.length(),64-eventValue.length()));if(inCategory)categories.append(text);if(inTitle&&title.length()<512)title+=text.substring(0,Math.min(text.length(),512-title.length()));}}
                        else if(event==XmlPullParser.END_TAG){String tag=parser.getName();if(tag.equals("tv")&&parser.getDepth()==1)complete=true;
                            if(tag.equals("display-name")){inName=false;if(kind.equals("channel")&&++names<=32)indexName(alias,name.toString(),channel);}
                            else if(tag.equals("episode-num")){inEvent=false;String id=VelaDiscovery.eventId(eventSystem,eventValue.trim());if(!id.isEmpty())eventId=id;}else if(tag.equals("desc")&&inDescription&&parser.getDepth()==3){description=description.trim();inDescription=false;}else if(tag.equals("title")&&inTitle){title=XmlTvTitle.plain(title);inTitle=false;}else if(tag.equals("category")&&parser.getDepth()==3)inCategory=false;
                            else if(tag.equals("programme")&&parser.getDepth()==2){if(keep&&!title.isEmpty()){
                                if(end==0)intervals.defer(channel,start,title,description,programmeImage,categories.value(),eventId);
                                else store.add(channel,start,end,title,description,programmeImage,categories.value(),eventId);
                            }keep=false;inTitle=false;kind="";}
                            else if(tag.equals("channel")&&parser.getDepth()==2){kind="";inName=false;}
                        }
                    }
                    intervals.resolve(store);
                    // A stale but well-formed response must not replace the live schedule with archive rows.
                    if(!complete||!store.hasUpcoming)throw new IOException("No current XMLTV schedule");
                    ContentValues value=new ContentValues();value.put("id",1);value.put("source",source);value.put("coverage",window.key);value.put("updated",System.currentTimeMillis());db.insertWithOnConflict("meta",null,value,SQLiteDatabase.CONFLICT_REPLACE);db.setTransactionSuccessful();
                }finally{db.endTransaction();}
            }
        }
    }
    List<VelaShows.Airing> discover(Map<Long,String> tuned,int mode,int genre,int page,android.os.CancellationSignal signal)throws Exception{
        long[] window=VelaDiscovery.bounds(mode);
        return antennaWindow(tuned,VelaGuideSearch.Titles.page("",page),signal,window[0],window[1],genre);
    }
    private static String fallbackAlias(String key){
        if(key.equals("name:fdf"))return "name:factoriadeficcion";
        if(key.equals("name:trecetv")||key.equals("name:eltrece"))return "name:trece";
        return "";
    }
    private static String resolve(SQLiteDatabase db,String key){
        if(key.equals("id:")||key.equals("name:"))return "";
        try(Cursor rows=db.rawQuery("SELECT channel FROM aliases WHERE alias=? LIMIT 2",new String[]{key})){
            if(rows.moveToFirst()){
                String id=rows.getString(0);
                return rows.moveToNext()?"":id;
            }
        }
        String fallback=fallbackAlias(key);
        return fallback.isEmpty()?"":VelaGuideSearch.uniqueChannel(db,"alias",fallback);
    }
    String logo(LiveTvData.Channel ch)throws Exception{return logo(ch,VelaGuideFix.alias(context,ch.name));}
    String logo(LiveTvData.Channel ch,String mapping)throws Exception{String address=url();if(address.isEmpty())return "";try(SQLiteDatabase db=open();Cursor meta=db.rawQuery("SELECT source FROM meta WHERE id=1",null)){if(!meta.moveToFirst()||!meta.getString(0).equals(LiveTvData.hash(address)))return "";String id=mapping;if(id.isEmpty())id=resolve(db,exact(ch.epgId));String country=TvChannelNames.country(ch);if(id.isEmpty()&&(country.isEmpty()||country.equals("ES")))id=resolve(db,"name:"+TvChannelNames.match(ch.name));if(id.isEmpty())return "";try(Cursor logo=db.rawQuery("SELECT image FROM logos WHERE channel=?",new String[]{id})){return logo.moveToFirst()?secrets.decode(logo.getString(0)):"";}}}
    Map<String,LiveTvData.Guide> read(List<LiveTvData.Channel> visible,long now){
        return read(visible,now,null);
    }
    private Map<String,LiveTvData.Guide> read(List<LiveTvData.Channel> visible,long now,String source){
        Map<String,LiveTvData.Guide> result=new HashMap<>();
        try(SQLiteDatabase db=open()){
            if(source!=null)try(Cursor row=db.rawQuery("SELECT source FROM meta WHERE id=1",null)){
                if(!row.moveToFirst()||!source.equals(row.getString(0)))return result;
            }
            VelaGuideFix.Corrections fixes=new VelaGuideFix.Corrections(context);
            int count=0;
            for(LiveTvData.Channel ch:visible){
                if(++count>LiveTvData.PAGE_SIZE||Thread.currentThread().isInterrupted())break;
                VelaGuideFix.Correction fix=fixes.get(ch.name);
                String id=fix.alias;
                if(id.isEmpty())id=resolve(db,exact(ch.epgId));
                String country=TvChannelNames.country(ch);
                if(id.isEmpty()&&(country.isEmpty()||country.equals("ES")))id=resolve(db,"name:"+TvChannelNames.match(ch.name));
                if(id.isEmpty())continue;
                long offset=fix.offset;
                String time=Long.toString(now-offset);
                LiveTvData.Guide guide=new LiveTvData.Guide();
                // XMLTV can list multiple programmes in one slot. Select current and next independently.
                String sql="SELECT start,end,title,description,image FROM programmes WHERE rowid IN ("
                        +"(SELECT rowid FROM programmes WHERE channel=? AND start<=? AND end>? ORDER BY start DESC,end,rowid LIMIT 1),"
                        +"(SELECT rowid FROM programmes WHERE channel=? AND start>? ORDER BY start,end,rowid LIMIT 1))";
                try(Cursor rows=db.rawQuery(sql,new String[]{id,time,time,id,time})){
                    while(rows.moveToNext())guide.add(new LiveTvData.Programme(rows.getLong(0)+offset,rows.getLong(1)+offset,
                            rows.getString(2),rows.getString(3),rows.getString(4)),now);
                }
                if(guide.now!=null||guide.next!=null)result.put(ch.id,guide);
            }
        }
        return result;
    }
    Map<String,List<LiveTvData.Programme>> window(List<LiveTvData.Channel> visible,long start)throws Exception{
        Map<String,List<LiveTvData.Programme>> result=new HashMap<>();String address=url();if(address.isEmpty())return result;
        try(SQLiteDatabase db=open();Cursor meta=db.rawQuery("SELECT source FROM meta WHERE id=1",null)){
            if(!meta.moveToFirst()||!meta.getString(0).equals(LiveTvData.hash(address)))return result;
            VelaGuideFix.Corrections fixes=new VelaGuideFix.Corrections(context);
            int count=0;for(LiveTvData.Channel ch:visible){if(++count>TvTimelineView.ROWS||Thread.currentThread().isInterrupted())break;
                VelaGuideFix.Correction fix=fixes.get(ch.name);
                String id=fix.alias;if(id.isEmpty())id=resolve(db,exact(ch.epgId));String country=TvChannelNames.country(ch);if(id.isEmpty()&&(country.isEmpty()||country.equals("ES")))id=resolve(db,"name:"+TvChannelNames.match(ch.name));if(id.isEmpty())continue;
                long offset=fix.offset;List<LiveTvData.Programme> list=new ArrayList<>();try(Cursor rows=db.rawQuery("SELECT start,end,title,description,image FROM programmes WHERE channel=? AND end>? AND start<? ORDER BY start LIMIT "+TvTimelineView.MAX_PROGRAMMES,new String[]{id,Long.toString(start-offset),Long.toString(start+TvTimelineView.SECONDS-offset)})){
                    while(rows.moveToNext())list.add(new LiveTvData.Programme(rows.getLong(0)+offset,rows.getLong(1)+offset,rows.getString(2),rows.getString(3),rows.getString(4)));
                }if(!list.isEmpty())result.put(ch.id,list);
            }
        }return result;
    }
}
