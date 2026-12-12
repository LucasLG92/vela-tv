package tv.vela.launcher;

import android.content.*;
import android.util.Xml;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.GZIPInputStream;

/** Streaming M3U import, indexed local pages, optional bounded XMLTV. No website playback. */
final class M3uClient {
    private final Context context;private final TvCatalogCache cache;private final TvPrivateData secrets;
    private static final Pattern ATTRIBUTE=Pattern.compile("([\\w-]+)\\s*=\\s*([\"'])(.*?)\\2");
    M3uClient(Context c){context=c.getApplicationContext();cache=new TvCatalogCache(c);secrets=new TvPrivateData(c);}
    static String identity(Context c){SharedPreferences p=LiveTvData.prefs(c);String id=p.getString("m3u-id","");if(!id.isEmpty())return "m3u:"+id;String legacy=p.getString("source","").trim();return "m3u:"+LiveTvData.hash(legacy.isEmpty()||legacy.equals(LiveTvData.CATALOG)?LiveTvData.DEFAULT_M3U:legacy);}
    String url()throws Exception{SharedPreferences p=LiveTvData.prefs(context);String encoded=p.getString("m3u-private","");if(!encoded.isEmpty())return secrets.decode(encoded);String legacy=p.getString("source","").trim();return legacy.isEmpty()||legacy.equals(LiveTvData.CATALOG)?LiveTvData.DEFAULT_M3U:legacy;}
    String epgUrl()throws Exception{String value=LiveTvData.prefs(context).getString("m3u-epg","");return value.isEmpty()?"":secrets.decode(value);}
    boolean allowHttp(){return LiveTvData.prefs(context).getBoolean("m3u-http",false);}
    private static void valid(String value,boolean http)throws IOException{if(!LiveTvData.httpUrl(value)||!http&&!LiveTvData.https(value))throw new IOException("Invalid playlist URL");}
    void configure(String address,String epg,boolean http)throws Exception{
        save(address,epg,http,true);
    }
    private void save(String address,String epg,boolean http,boolean select)throws Exception{
        String value=address.trim(),guide=epg.trim();valid(value,http);if(!guide.isEmpty())valid(guide,http);
        SharedPreferences p=LiveTvData.prefs(context);String old=identity(context),next="m3u:"+LiveTvData.hash(value);
        SharedPreferences.Editor e=p.edit().putString("m3u-private",secrets.encode(value)).putString("m3u-id",LiveTvData.hash(value)).putString("m3u-epg",guide.isEmpty()?"":secrets.encode(guide)).putBoolean("m3u-http",http).remove("source");
        // Older catalogues cached the effective guide, which could belong to a previous setting.
        if(select&&guide.isEmpty()&&(!old.equals(next)||!p.getString("m3u-epg","").isEmpty()))e.putBoolean("m3u-guide-edited",true);
        if(old.equals(next)&&!p.contains("m3u-private")){Set<String> favorites=LiveTvData.favorites(context,LiveTvData.CATALOG);if(!favorites.isEmpty())e.putStringSet("favorites-"+LiveTvData.hash(next),favorites);}
        if(!e.commit())throw new IOException("Could not save playlist");
        File[] legacy=LiveTvData.cached(context,"migration").getParentFile().listFiles((dir,name)->name.startsWith("catalog-")&&name.endsWith(".txt"));if(legacy!=null)for(File file:legacy)if(file.isFile())file.delete();
        if(select)LiveTvData.select(context,"m3u");
    }
    boolean usable(String source,long maxAge)throws Exception{
        if(!cache.fresh(source,maxAge))return false;
        JSONObject metadata=new JSONObject(cache.metadata(source));
        boolean ambiguous=metadata.has("epg")&&LiveTvData.prefs(context).getBoolean("m3u-guide-edited",false)&&epgUrl().isEmpty();
        return metadata.optInt("headersVersion")==1&&!ambiguous;
    }
    boolean refresh(boolean force)throws Exception{
        if(!LiveTvData.prefs(context).contains("m3u-private"))save(url(),epgUrl(),allowHttp(),false);
        String source=identity(context);
        if(!force&&usable(source,4*3600_000L))return false;
        try{String address=url();boolean http=allowHttp();valid(address,http);String epg;
            try(XtreamClient.Response response=XtreamClient.Response.playlist(address,32*1024*1024,http);TvCatalogCache.Writer writer=cache.writer(source)){
                epg=parse(new InputStreamReader(response.in,StandardCharsets.UTF_8),http,writer,response.connection.getURL().toURI());
                if(writer.size()==0)throw new IOException("No direct channels");writer.commit(new JSONObject().put("playlistEpg",epg).put("default",address.equals(LiveTvData.DEFAULT_M3U)).put("headersVersion",1).toString());
            }
            return false;
        }catch(Exception failure){if(Thread.currentThread().isInterrupted())throw failure;if(cache.fresh(source,7*86400_000L))return true;throw new IOException("Playlist unavailable");}
    }
    List<TvCatalogCache.Group> groups()throws Exception{return cache.groups(identity(context));}
    TvCatalogCache.Page page(String group,String query,Set<String> favorites,int page)throws Exception{return cache.page(identity(context),group,query,favorites,page);}
    private static String attribute(String line,String key){Matcher matcher=ATTRIBUTE.matcher(line);while(matcher.find())if(matcher.group(1).equalsIgnoreCase(key))return matcher.group(3);return "";}
    private static String limit(String value,int max){return value.length()>max?value.substring(0,max):value;}
    private static String line(Reader reader)throws IOException{StringBuilder value=new StringBuilder();int n;while((n=reader.read())!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(n=='\n')break;if(n!='\r'){if(value.length()>=16384)throw new IOException("Playlist line limit");value.append((char)n);}}return n<0&&value.length()==0?null:value.toString().trim();}
    static String parse(Reader input,boolean http,TvCatalogCache.Writer writer)throws Exception{
        return parse(input,http,writer,null);
    }
    private static String resolve(URI playlist,String reference){
        if(playlist==null||reference.isEmpty()||reference.regionMatches(true,0,"https://",0,8)||reference.regionMatches(true,0,"http://",0,7))return reference;
        try{
            URI link=new URI(reference);
            // A query-only reference keeps the playlist path and replaces its query.
            if(reference.startsWith("?")){
                String source=playlist.toString();
                int query=source.indexOf('?');
                return (query<0?source:source.substring(0,query))+reference;
            }
            return playlist.resolve(link).toString();
        }catch(URISyntaxException|IllegalArgumentException invalid){return "";}
    }
    private static String parse(Reader input,boolean http,TvCatalogCache.Writer writer,URI playlist)throws Exception{
        BufferedReader reader=new BufferedReader(input,8192);String first=line(reader);if(first==null||!first.replace("\uFEFF","").startsWith("#EXTM3U"))throw new IOException("Not an M3U playlist");
        String epg=attribute(first,"x-tvg-url");
        if(epg.isEmpty())epg=attribute(first,"url-tvg");
        if(epg.contains(","))epg=epg.substring(0,epg.indexOf(','));
        epg=resolve(playlist,epg);
        if(!epg.isEmpty())try{valid(epg,http);}catch(Exception bad){epg="";}
        String defaultReplay=attribute(first,"catchup-source"),defaultMode=attribute(first,"catchup"),defaultDays=attribute(first,"catchup-days");String name="",id="",group="",logo="",replay="",replayMode="",days="",current;boolean unsupported=false;Map<String,String> headers=new LinkedHashMap<>();int entries=0;
        while((current=line(reader))!=null){
            if(current.startsWith("#EXT-X-TARGETDURATION:")||current.startsWith("#EXT-X-STREAM-INF:")||current.startsWith("#EXT-X-I-FRAME-STREAM-INF:"))throw new IOException("Expected a channel list, received an HLS manifest");
            if(current.startsWith("#EXTINF:")){
                if(++entries>TvCatalogCache.MAX_CHANNELS)throw new IOException("Channel limit");boolean quoted=false;char quote=0;int comma=-1;
                for(int i=0;i<current.length();i++){char ch=current.charAt(i);if(ch=='\"'||ch=='\''){if(!quoted){quoted=true;quote=ch;}else if(ch==quote)quoted=false;}if(ch==','&&!quoted){comma=i;break;}}
                String metadata=comma<0?current:current.substring(0,comma);
                String title=comma<0?"":current.substring(comma+1).trim();
                name=limit(title.isEmpty()?attribute(metadata,"tvg-name").trim():title,160);
                id=limit(attribute(metadata,"tvg-id"),256);
                group=limit(attribute(metadata,"group-title"),120);
                logo=resolve(playlist,limit(attribute(metadata,"tvg-logo"),4096));
                if(!LiveTvData.httpUrl(logo))logo="";
                replay=limit(attribute(metadata,"catchup-source"),4096);
                replayMode=attribute(metadata,"catchup");
                days=attribute(metadata,"catchup-days");
                if(replay.isEmpty())replay=defaultReplay;
                if(replayMode.isEmpty())replayMode=defaultMode;
                if(days.isEmpty())days=defaultDays;
                unsupported=false;
                headers.clear();
            }else if(current.startsWith("#EXTGRP:"))group=limit(current.substring(8).trim(),120);
            else if(current.startsWith("#EXTVLCOPT:http-user-agent="))VelaStreamHeaders.put(headers,"User-Agent",current.substring(current.indexOf('=')+1));
            else if(current.startsWith("#EXTVLCOPT:http-referrer=")||current.startsWith("#EXTVLCOPT:http-referer="))VelaStreamHeaders.put(headers,"Referer",current.substring(current.indexOf('=')+1));
            else if(current.startsWith("#EXTV-headers:"))VelaStreamHeaders.jsonHeaders(headers,current.substring(current.indexOf(':')+1));
            else if(current.startsWith("#KODIPROP:inputstream.adaptive.stream_headers=")||current.startsWith("#KODIPROP:inputstream.adaptive.manifest_headers="))VelaStreamHeaders.options(headers,current.substring(current.indexOf('=')+1));
            else if(current.equalsIgnoreCase("#KODIPROP:inputstream=inputstream.adaptive")||current.equalsIgnoreCase("#KODIPROP:inputstreamaddon=inputstream.adaptive")){}
            else if(current.startsWith("#EXTV-streamtype:")||current.startsWith("#KODIPROP:inputstream.adaptive.manifest_type=")){String type=current.substring(current.startsWith("#EXTV-")?current.indexOf(':')+1:current.indexOf('=')+1).trim().toLowerCase(Locale.ROOT);if(!Arrays.asList("hls","m3u8","ts","mpegts").contains(type))unsupported=true;}
            else if(current.startsWith("#KODIPROP:"))unsupported=true;
            else if(!current.isEmpty()&&!current.startsWith("#")&&!name.isEmpty()){
                int pipe=current.indexOf('|');if(pipe>=0){Map<String,String> suffix=new LinkedHashMap<>();VelaStreamHeaders.options(suffix,current.substring(pipe+1));if(suffix.isEmpty())unsupported=true;headers.putAll(suffix);current=current.substring(0,pipe);}
                current=resolve(playlist,current);
                if(!unsupported&&LiveTvData.httpUrl(current)&&(http||LiveTvData.https(current))){
                    String channelId=id.isEmpty()?LiveTvData.hash(name+"|"+group):id;
                    LiveTvData.Channel ch=new LiveTvData.Channel(channelId,name,group.isEmpty()?Ui.tr("Minha lista","My playlist","Mi lista"):group,logo,Collections.singletonList(current),"","","","",id);if(!replay.isEmpty()&&Arrays.asList("default","append").contains(replayMode)){try{ch.archiveDays=Math.max(0,Math.min(7,Integer.parseInt(days)));}catch(NumberFormatException missing){ch.archiveDays=1;}ch.replayTemplate=replay;ch.replayMode=replayMode;}if(!headers.isEmpty())ch.requestHeaders.put(LiveTvData.hash(current),VelaStreamHeaders.clean(headers));writer.add(ch,true);
                }name="";
            }
        }return epg;
    }
    Map<String,LiveTvData.Guide> guide(List<LiveTvData.Channel> channels)throws Exception{
        PlaylistGuide wanted=new PlaylistGuide(context,channels);
        if(wanted.empty())return Collections.emptyMap();
        String data=cache.metadata(identity(context));if(data.isEmpty())return Collections.emptyMap();
        JSONObject metadata=new JSONObject(data);
        String url=epgUrl();
        if(url.isEmpty()){
            url=metadata.optString("playlistEpg");
            if(!metadata.has("playlistEpg")&&!LiveTvData.prefs(context).getBoolean("m3u-guide-edited",false))url=metadata.optString("epg");
        }
        if(url.isEmpty())return metadata.optBoolean("default")?LiveTvData.publicGuide(context,wanted):Collections.emptyMap();valid(url,allowHttp());
        final String address=url;
        return TvGuideFileCache.load(TvGuideFileCache.playlist(context,address),file->{
            try(XtreamClient.Response response=XtreamClient.Response.playlist(address,8*1024*1024,allowHttp());OutputStream out=new FileOutputStream(file)){
                LiveTvData.copy(response.in,out,8*1024*1024);
            }
        },file->readGuide(file,wanted));
    }
    private static Map<String,LiveTvData.Guide> readGuide(File file,PlaylistGuide wanted)throws Exception{
        try(PushbackInputStream in=new PushbackInputStream(new FileInputStream(file),2)){
            int a=in.read(),b=in.read();if(b>=0)in.unread(b);if(a>=0)in.unread(a);
            try(InputStream decoded=a==31&&b==139?new GZIPInputStream(in):in){
                XmlPullParser parser=Xml.newPullParser();
                parser.setInput(new LimitedInput(decoded,32*1024*1024),null);
                return xmlGuide(parser,wanted,System.currentTimeMillis()/1000,file.getParentFile());
            }
        }
    }
    static Map<String,LiveTvData.Guide> xmlGuide(Reader input,Set<String> wanted,long now)throws Exception{
        XmlPullParser parser=Xml.newPullParser();
        parser.setInput(input);
        return xmlGuide(parser,new PlaylistGuide(wanted),now,(File)null);
    }
    private static Map<String,LiveTvData.Guide> xmlGuide(XmlPullParser parser,PlaylistGuide wanted,long now,File folder)throws Exception{
        try(XmlTvIntervals intervals=new XmlTvIntervals(folder,32*1024*1024,null)){
            return xmlGuide(parser,wanted,now,intervals);
        }
    }
    private static Map<String,LiveTvData.Guide> xmlGuide(XmlPullParser parser,PlaylistGuide wanted,long now,XmlTvIntervals intervals)throws Exception{
        Map<String,LiveTvData.Guide> result=new HashMap<>();
        Map<String,Map<Long,LiveTvData.Guide>> stations=new HashMap<>();
        class Selection implements XmlTvIntervals.Sink {
            boolean hasProgramme;
            public void add(String id,long start,long end,String title,String description,String image,
                            String category,String eventId){
                if(end>now)hasProgramme=true;
                if(wanted.wants(id)&&wanted.canStillAir(id,end,now)){
                    Map<Long,LiveTvData.Guide> clocks=stations.computeIfAbsent(id,wanted::clocks);
                    PlaylistGuide.consider(clocks,new LiveTvData.Programme(start,end,title,description,image),now);
                }
            }
        }
        Selection selection=new Selection();
        String id="",title="",description="",image="";
        long start=0,end=0;
        boolean keep=false,inTitle=false,inDescription=false,complete=false;
        int events=0;
        for(int event=parser.nextToken();event!=XmlPullParser.END_DOCUMENT;event=parser.nextToken()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(++events>1_000_000||event==XmlPullParser.DOCDECL)throw new IOException("Unsupported XMLTV");
            int depth=parser.getDepth();
            if(event==XmlPullParser.START_TAG){
                String tag=parser.getName();
                if(depth==1&&!tag.equals("tv"))throw new IOException("Unsupported XMLTV root");
                if(depth==2&&tag.equals("programme")){
                    id=parser.getAttributeValue(null,"channel");
                    keep=id!=null&&!id.isEmpty()&&(!selection.hasProgramme||wanted.wants(id));
                    if(keep){
                        start=timestamp(parser.getAttributeValue(null,"start"));
                        String stop=parser.getAttributeValue(null,"stop");
                        end=timestamp(stop);
                        keep=start>0&&(stop==null||end>start);
                        if(keep){
                            intervals.record(id,start);
                            keep=stop==null||wanted.canStillAir(id,end,now);
                        }
                    }
                    title=description=image="";
                }else if(depth==3&&keep){
                    if(tag.equals("title"))inTitle=title.isEmpty();
                    else if(tag.equals("desc"))inDescription=description.isEmpty();
                    else if(tag.equals("icon")&&image.isEmpty())image=VelaProgrammeArt.url(parser.getAttributeValue(null,"src"));
                }
            }else if(event==XmlPullParser.TEXT||event==XmlPullParser.CDSECT||event==XmlPullParser.ENTITY_REF){
                String part=parser.getText();
                if(part!=null){
                    if(inTitle&&title.length()<512)title+=limit(part,512-title.length());
                    if(inDescription&&description.length()<1200)description+=limit(part,1200-description.length());
                }
            }else if(event==XmlPullParser.END_TAG){
                String tag=parser.getName();
                if(depth==3&&tag.equals("title")&&inTitle){title=XmlTvTitle.plain(title);inTitle=false;}
                else if(depth==3&&tag.equals("desc")&&inDescription){description=description.trim();inDescription=false;}
                else if(depth==2&&tag.equals("programme")){
                    if(keep&&!title.isEmpty()){
                        if(end==0)intervals.defer(id,start,title,description,image,"","");
                        else selection.add(id,start,end,title,description,image,"","");
                    }
                    keep=inTitle=inDescription=false;
                }else if(depth==1&&tag.equals("tv"))complete=true;
            }
        }
        intervals.resolve(selection);
        for(Map.Entry<String,Map<Long,LiveTvData.Guide>> entry:stations.entrySet())
            selection.hasProgramme|=wanted.collect(entry.getKey(),entry.getValue(),result,now);
        if(!complete||!selection.hasProgramme)throw new IOException("Invalid XMLTV schedule");
        return result;
    }
    static long timestamp(String value){return XmlTvTime.parse(value);}
    static final class LimitedInput extends FilterInputStream {int remaining;LimitedInput(InputStream in,int limit){super(in);remaining=limit;}private void count(int n)throws IOException{if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(n>0&&(remaining-=n)<0)throw new IOException("Guide limit");}public int read()throws IOException{int n=super.read();count(n<0?0:1);return n;}public int read(byte[] b,int o,int l)throws IOException{int n=in.read(b,o,l);count(n);return n;}}
}
