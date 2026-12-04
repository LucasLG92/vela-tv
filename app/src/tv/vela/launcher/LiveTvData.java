package tv.vela.launcher;

import android.content.*;
import android.util.JsonReader;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Shared channel metadata and bounded programme timing. TV has M3U, Xtream and antenna sources. */
final class LiveTvData {
    static final String CATALOG="https://www.tdtchannels.com/lists/tv.json";
    static final String DEFAULT_M3U="https://www.tdtchannels.com/lists/tv.m3u8";
    static final String EPG="https://www.tdtchannels.com/epg/TV.json";
    static final int PAGE_SIZE=12,MAX_CHANNELS=1200;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("live-tv",0);}
    // An explicit Settings choice replaces the old last-used-view flag. Existing installs start in Guide too.
    static boolean guideView(Context c){return !"channels".equals(prefs(c).getString("tv-view","guide"));}
    static void guideView(Context c,boolean guide){prefs(c).edit().putString("tv-view",guide?"guide":"channels").apply();}
    static String mode(Context c){String mode=prefs(c).getString("mode","");if(mode.equals("antenna"))return mode;return new XtreamClient(c).active()?"xtream":"m3u";}
    static String source(Context c){String mode=mode(c);return mode.equals("antenna")?"antenna":mode.equals("xtream")?new XtreamClient(c).source():M3uClient.identity(c);}
    static void select(Context c,String mode){prefs(c).edit().putString("mode",mode).putBoolean("xtream",mode.equals("xtream")).apply();}
    static String hash(String value){try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));char[] digits="0123456789abcdef".toCharArray(),out=new char[bytes.length*2];for(int i=0;i<bytes.length;i++){out[i*2]=digits[(bytes[i]&255)>>>4];out[i*2+1]=digits[bytes[i]&15];}return new String(out);}catch(Exception e){throw new IllegalStateException(e);}}
    static boolean https(String value){return httpUrl(value)&&value.regionMatches(true,0,"https:",0,6);}
    static String redirectAddress(URL current,String location)throws IOException {
        if(location==null||location.trim().isEmpty())throw new IOException("Missing redirect location");
        String address=new URL(current,location).toString();
        // HTTP requests omit the fragment. Preserve the raw path and signed query.
        int fragment=address.indexOf('#');
        return fragment<0?address:address.substring(0,fragment);
    }
    static boolean httpUrl(String value){try{if(value==null||value.length()>8192||value.indexOf('\\')>=0||value.matches("(?s).*[\\x00-\\x20\\x7f].*"))return false;URI u=new URI(value);return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))&&u.getUserInfo()==null&&u.getHost()!=null&&u.getFragment()==null&&u.getPort()!=0&&u.getPort()<=65535;}catch(Exception e){return false;}}
    static final class Channel {
        final String id,name,group,logo,xtreamId,xtreamAccount,inputId,number,epgId;
        long providerId;String identity="",alias="";boolean radio,hd,locked;
        final List<String> streams;
        final Map<String,Map<String,String>> requestHeaders=new LinkedHashMap<>();
        int archiveDays;String replayTemplate="",replayMode="";
        List<Channel> variants=Collections.emptyList();
        Channel(String id,String name,String group,String logo,List<String> streams){this(id,name,group,logo,streams,"","","","",id);}
        Channel(String id,String name,String group,String logo,List<String> streams,String xc,String account){this(id,name,group,logo,streams,xc,account,"","",id);}
        Channel(String id,String name,String group,String logo,List<String> streams,String xc,String account,String input,String number,String epg){
            this.id=id.isEmpty()?hash(name+"|"+group):id;this.name=name;this.group=group;this.logo=logo;
            this.streams=Collections.unmodifiableList(new ArrayList<>(streams));
            xtreamId=xc;xtreamAccount=account;inputId=input;this.number=number;epgId=epg;
            if(antenna())try{providerId=Long.parseLong(epg);}catch(NumberFormatException invalid){providerId=0;}
        }
        Channel(long providerId,String inputId,String number,String name,boolean radio,boolean hd,boolean locked){this(providerId,inputId,number,name,radio,hd,locked,"");}
        Channel(long providerId,String inputId,String number,String name,boolean radio,boolean hd,boolean locked,String service){
            this("ant-"+providerId,name,"Antenna",android.media.tv.TvContract.buildChannelLogoUri(providerId).toString(),Collections.emptyList(),"","",inputId,number,Long.toString(providerId));
            this.providerId=providerId;this.radio=radio;this.hd=hd;this.locked=locked;
            alias="name:"+hash((radio?"r:":"t:")+java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim());
            identity=service.isEmpty()?"local:"+hash(inputId+":"+providerId+":"+alias):"dvb:"+hash((radio?"r:":"t:")+service);
        }
        boolean antenna(){return !inputId.isEmpty();}
        boolean playable(){return !streams.isEmpty()||!xtreamId.isEmpty()||antenna();}
    }
    static final class Catalog {
        final String source;final List<Channel> channels;final boolean cached;
        Catalog(String source,List<Channel> channels,boolean cached){this.source=source;this.channels=Collections.unmodifiableList(channels);this.cached=cached;}
    }
    static final class Programme {
        final long start,end;final String title,description,image;
        Programme(long start,long end,String title){this(start,end,title,"","");}
        Programme(long start,long end,String title,String description){this(start,end,title,description,"");}
        Programme(long start,long end,String title,String description,String image){this.start=start;this.end=end;this.title=title;this.description=description;this.image=VelaProgrammeArt.url(image);}
        boolean current(long now){return start<=now&&end>now;}
        long remainingMinutes(long now){return current(now)?1+(end-now-1)/60:0;}
        int progress(long now){return current(now)?(int)Math.max(0,Math.min(1000,1000d*((double)now-start)/((double)end-start))):0;}
    }
    static final class Guide {
        Programme now,next;
        void add(Programme p,long time){if(p.title.isEmpty()||p.start<=0||p.end<=p.start)return;if(p.current(time)&&(now==null||p.start>now.start))now=p;else if(p.start>time&&(next==null||p.start<next.start))next=p;}
        Programme current(long time){
            if(next!=null&&next.current(time))return next;
            return now!=null&&now.current(time)?now:null;
        }
    }
    static Map<String,Guide> publicGuide(Context c,List<Channel> channels)throws Exception{
        return publicGuide(c,new PlaylistGuide(c,channels));
    }
    static Map<String,Guide> publicGuide(Context c,PlaylistGuide targets)throws Exception{
        if(targets.empty())return Collections.emptyMap();
        return TvGuideFileCache.load(cached(c,"epg.json"),file->fetch(EPG,file,8*1024*1024),file->{
            try(Reader reader=new InputStreamReader(new FileInputStream(file),StandardCharsets.UTF_8)){
                return parseGuide(reader,targets,System.currentTimeMillis()/1000);
            }
        });
    }
    private static Map<String,Guide> parseGuide(Reader input,PlaylistGuide targets,long time)throws Exception{
        Map<String,Guide> result=new HashMap<>();JsonReader reader=new JsonReader(input);reader.beginArray();int count=0;boolean hasProgramme=false;
        while(reader.hasNext()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(++count>MAX_CHANNELS*2)throw new IOException("Too many EPG channels");
            String id=null;Map<Long,Guide> clocks=null;reader.beginObject();
            while(reader.hasNext()){
                String key=reader.nextName();if(key.equals("name"))id=reader.nextString();
                else if(key.equals("events")){
                    clocks=targets.clocks(id);
                    reader.beginArray();int events=0;while(reader.hasNext()){
                        if(++events>5000)throw new IOException("Too many programmes");long start=0,end=0;String title="";reader.beginObject();
                        while(reader.hasNext()){String field=reader.nextName();if(field.equals("hi"))start=reader.nextLong();else if(field.equals("hf"))end=reader.nextLong();else if(field.equals("t")){title=reader.nextString();if(title.length()>512)title=title.substring(0,512);}else reader.skipValue();}
                        reader.endObject();
                        PlaylistGuide.consider(clocks,new Programme(start,end,title),time);
                    }reader.endArray();
                }else reader.skipValue();
            }reader.endObject();
            if(id!=null&&!id.isEmpty()&&clocks!=null)hasProgramme|=targets.collect(id,clocks,result,time);
        }reader.endArray();
        if(!hasProgramme||reader.peek()!=android.util.JsonToken.END_DOCUMENT)throw new IOException("Invalid programme guide");
        return result;
    }
    static Set<String> favorites(Context c,String source){return new LinkedHashSet<>(VelaWorkspace.prefs(c,"live-tv").getStringSet("favorites-"+hash(source),Collections.emptySet()));}
    static Set<String> toggleFavorite(Context c,String source,Channel channel)throws IOException{
        List<String> variants=new ArrayList<>();
        for(Channel variant:TvChannelNames.variants(channel))variants.add(variant.id);
        return toggleFavorites(c,source,channel.id,variants);
    }
    static void toggle(Context c,String source,String id)throws IOException{
        toggleFavorites(c,source,id,Collections.singleton(id));
    }
    private static synchronized Set<String> toggleFavorites(Context c,String source,String id,Collection<String> variants)throws IOException{
        SharedPreferences prefs=VelaWorkspace.prefs(c,"live-tv");
        String key="favorites-"+hash(source);
        Set<String> selected=new LinkedHashSet<>(prefs.getStringSet(key,Collections.emptySet()));
        if(!selected.removeAll(variants)){
            if(selected.size()>=128)throw new IOException("Favorite limit");
            selected.add(id);
        }
        prefs.edit().putStringSet(key,selected).apply();
        return selected;
    }
    static File cached(Context c,String name){File folder=new File(c.getCacheDir(),"live-tv");folder.mkdirs();return new File(folder,name);}
    static boolean fresh(File file,long limit){long age=System.currentTimeMillis()-file.lastModified();return file.isFile()&&age>=0&&age<limit;}
    static byte[] read(File file,int limit)throws IOException{try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(in,out,limit);return out.toByteArray();}}
    static void copy(InputStream in,OutputStream out,int limit)throws IOException{byte[] buffer=new byte[8192];int n,total=0;while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if((total+=n)>limit)throw new IOException("Response too large");out.write(buffer,0,n);}}
    static HttpURLConnection openConnection(String address,int connectMs,int readMs,String agent)throws IOException{
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(connectMs);
        connection.setReadTimeout(readMs);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent",agent);
        return connection;
    }
    static HttpURLConnection connect(String address,boolean allowHttp,int connectMs,int readMs,String agent)throws IOException{
        Set<String> seen=new HashSet<>();
        for(int request=0;request<5;request++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(!(allowHttp?httpUrl(address):https(address))||!seen.add(address))throw new IOException("Invalid guide or playlist URL");
            HttpURLConnection connection=openConnection(address,connectMs,readMs,agent);
            boolean accepted=false;
            try{
                int status=connection.getResponseCode();
                if(status==200){accepted=true;return connection;}
                String location=connection.getHeaderField("Location");
                if(!(status==301||status==302||status==303||status==307||status==308)
                        ||location==null||location.trim().isEmpty())throw new IOException("Source unavailable");
                address=redirectAddress(connection.getURL(),location);
            }finally{if(!accepted)connection.disconnect();}
        }
        throw new IOException("Too many redirects");
    }
    static void download(String url,File file,int limit)throws Exception{
        File temporary=File.createTempFile("fetch-",".part",file.getParentFile());
        try{
            fetch(url,temporary,limit);
            java.nio.file.Files.move(temporary.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{temporary.delete();}
    }
    private static void fetch(String url,File file,int limit)throws Exception{
        HttpURLConnection connection=connect(url,false,8000,12000,"Vela/1.17");
        try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(file)){
            copy(in,out,limit);
        }finally{connection.disconnect();}
    }
}
