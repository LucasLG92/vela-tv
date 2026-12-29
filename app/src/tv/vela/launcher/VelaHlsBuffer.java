package tv.vela.launcher;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** One selected clear HLS stream, a bounded private disk ring and a loopback-only player endpoint. */
final class VelaHlsBuffer implements AutoCloseable {
    static final long MAX_BYTES=256L*1024*1024;static final int MAX_SEGMENT=16*1024*1024,MAX_SECONDS=15*60,MAX_SEGMENTS=240,MAX_REDIRECTS=5;
    static final class Part {final long sequence;final double seconds;final URI url;final boolean discontinuity;Part(long n,double s,URI u,boolean d){sequence=n;seconds=s;url=u;discontinuity=d;}}
    private static final class MissingResource extends IOException {
        MissingResource(){super("HLS resource no longer available");}
    }
    private static final class ChangedInit extends IOException {
        ChangedInit(){super("HLS with changing initialization sections is played directly");}
    }
    static final class Playlist {
        long sequence;boolean end;URI address,variant,init;
        final List<Part> parts=new ArrayList<>();
        void add(Part part,URI activeInit)throws IOException{
            if(!parts.isEmpty()&&!Objects.equals(init,activeInit))throw new ChangedInit();
            init=activeInit;
            parts.add(part);
        }
    }
    private static final Pattern ATTRIBUTE=Pattern.compile("(?:^|,)([A-Z0-9-]+)=(?:\"([^\"]*)\"|([^,]*))");
    private static Map<String,String> attributes(String line){
        Map<String,String> values=new HashMap<>();
        Matcher fields=ATTRIBUTE.matcher(line.substring(line.indexOf(':')+1));
        while(fields.find())values.put(fields.group(1),fields.group(2)!=null?fields.group(2):fields.group(3));
        return values;
    }
    static Playlist parse(String text,URI base)throws IOException{
        if(text.length()>128*1024||!text.trim().startsWith("#EXTM3U"))throw new IOException("Unsupported HLS");
        Playlist out=new Playlist();out.address=base;
        double seconds=0;boolean variant=false,discontinuity=false,gap=false;long seq=0;int segments=0;
        URI activeInit=null;
        Map<String,String> variantAttributes=Collections.emptyMap();
        List<Map<String,String>> externalTracks=new ArrayList<>();
        for(String raw:text.split("\n",4001)){
            String line=raw.trim();
            if(line.startsWith("#EXT-X-KEY:")&&!line.contains("METHOD=NONE"))throw new IOException("Protected HLS is played directly");
            if(line.startsWith("#EXT-X-BYTERANGE"))throw new IOException("Byte-range HLS is played directly");
            if(line.startsWith("#EXT-X-MEDIA-SEQUENCE:")){
                try{seq=Long.parseLong(line.substring(22).trim());if(seq<0)throw new NumberFormatException();out.sequence=seq;}catch(NumberFormatException e){throw new IOException("Invalid HLS sequence");}
            }else if(line.startsWith("#EXT-X-MAP:")){
                int at=line.indexOf("URI=\"");int end=at<0?-1:line.indexOf('"',at+5);
                if(at<0||end<0||line.contains("BYTERANGE"))throw new IOException("Unsupported HLS map");
                activeInit=resolve(base,line.substring(at+5,end));
            }else if(line.startsWith("#EXT-X-MEDIA:")){
                Map<String,String> track=attributes(line);
                if(track.containsKey("URI"))externalTracks.add(track);
            }else if(line.startsWith("#EXT-X-STREAM-INF:")){
                variant=true;
                if(out.variant==null)variantAttributes=attributes(line);
            }
            else if(line.startsWith("#EXTINF:")){
                try{seconds=Double.parseDouble(line.substring(8).split(",",2)[0]);if(!Double.isFinite(seconds)||seconds<=0||seconds>120)throw new NumberFormatException();}catch(NumberFormatException e){throw new IOException("Invalid HLS duration");}
            }else if(line.equals("#EXT-X-DISCONTINUITY"))discontinuity=true;
            else if(line.equals("#EXT-X-GAP"))gap=true;
            else if(line.equals("#EXT-X-ENDLIST"))out.end=true;
            else if(!line.isEmpty()&&!line.startsWith("#")){
                if(variant){if(out.variant==null)out.variant=resolve(base,line);variant=false;}
                else if(seconds>0){
                    if(++segments>1000||seq==Long.MAX_VALUE)throw new IOException("HLS segment limit");
                    // Advance the origin sequence without requesting unavailable media.
                    // The disk ring marks a single discontinuity at the next playable part.
                    if(!gap)out.add(new Part(seq,seconds,resolve(base,line),discontinuity),activeInit);
                    seq++;seconds=0;discontinuity=gap;gap=false;
                }
            }
        }
        // The disk ring serves a single media playlist. Let the player load linked tracks from the master.
        for(Map<String,String> track:externalTracks){
            String group=track.get("GROUP-ID");
            if(group!=null&&group.equals(variantAttributes.get(track.get("TYPE"))))
                throw new IOException("HLS with external renditions is played directly");
        }
        if(out.variant==null&&out.parts.isEmpty())throw new IOException("No HLS segments");return out;
    }
    private static URI resolve(URI base,String value)throws IOException{URI uri;try{if(base.getRawPath()==null||base.getRawPath().isEmpty())base=new URI(base.getScheme(),base.getRawAuthority(),"/",base.getRawQuery(),null);uri=base.resolve(value);}catch(java.net.URISyntaxException bad){throw new IOException("Invalid HLS URL");}catch(RuntimeException bad){throw new IOException("Invalid HLS URL");}if(!LiveTvData.httpUrl(uri.toString()))throw new IOException("Invalid HLS URL");return uri;}
    private static final Set<String> ACTIVE=new HashSet<>();
    private final Map<String,String> headers;
    private final File directory;private final ServerSocket server;private final String token=VelaConnect.random();private final Thread network,local;private final LinkedHashMap<Long,Part> parts=new LinkedHashMap<>();private volatile boolean closed,failed,end;private volatile HttpURLConnection request;private volatile Socket client;private long bytes;private double duration;private URI initUri;private long lastSequence=-1;
    private long lastLocalSequence=-1,removedDiscontinuities;
    VelaHlsBuffer(Context c,String url)throws IOException{this(c,url,Collections.emptyMap());}
    VelaHlsBuffer(Context c,String url,Map<String,String> headers)throws IOException{this.headers=VelaStreamHeaders.transport(headers);File parent=new File(c.getCacheDir(),"live-buffer");parent.mkdirs();synchronized(ACTIVE){File[] abandoned=parent.listFiles();if(abandoned!=null)for(File dir:abandoned)if(dir.isDirectory()&&!ACTIVE.contains(dir.getName())&&dir.getName().matches("[a-f0-9-]{36}")){File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();dir.delete();}}directory=new File(parent,UUID.randomUUID().toString());if(parent.getUsableSpace()<64L*1024*1024||!directory.mkdir())throw new IOException("Insufficient buffer storage");synchronized(ACTIVE){ACTIVE.add(directory.getName());}server=new ServerSocket();try{server.bind(new InetSocketAddress("127.0.0.1",0));server.setSoTimeout(1000);}catch(IOException failure){try{server.close();}catch(IOException ignored){}directory.delete();synchronized(ACTIVE){ACTIVE.remove(directory.getName());}throw failure;}network=new Thread(()->download(url),"vela-hls-disk-ring");local=new Thread(this::serve,"vela-hls-loopback");network.setPriority(Thread.MIN_PRIORITY);local.setPriority(Thread.MIN_PRIORITY);network.start();local.start();}
    String url(){return "http://127.0.0.1:"+server.getLocalPort()+"/"+token+"/index.m3u8";}
    // A single download worker owns the transfer array. Segment metadata kept on
    // disk needs durations and discontinuities only, never the upstream URLs.
    private final byte[] transfer=new byte[8192];
    private volatile boolean limited;
    boolean providerLimited(){return limited;}
    synchronized double seconds(){return duration;}
    synchronized long bytes(){return bytes;}
    /** Media redirects are independent of account API transport; keep normal TLS validation. */
    private HttpURLConnection connect(URI address)throws IOException{
        Set<URI> seen=new HashSet<>();
        for(int redirects=0;redirects<=MAX_REDIRECTS;redirects++){
            if(closed||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(!LiveTvData.httpUrl(address.toString())||!seen.add(address))throw new IOException("Invalid or repeated HLS redirect");
            HttpURLConnection connection=(HttpURLConnection)address.toURL().openConnection();request=connection;boolean keep=false;
            connection.setConnectTimeout(6000);connection.setReadTimeout(6000);connection.setInstanceFollowRedirects(false);for(Map.Entry<String,String> header:headers.entrySet())connection.setRequestProperty(header.getKey(),header.getValue());
            try{
                int code=connection.getResponseCode();
                if(code==200){keep=true;return connection;}
                if(code==404||code==410)throw new MissingResource();
                if(code==429||code==503&&connection.getHeaderField("Retry-After")!=null){
                    limited=true;
                    throw new IOException("Provider requested a pause");
                }
                String location=connection.getHeaderField("Location");
                if(!(code==301||code==302||code==303||code==307||code==308)||location==null||redirects==MAX_REDIRECTS)throw new IOException("HLS resource unavailable");
                try{address=new URI(LiveTvData.redirectAddress(address.toURL(),location));}catch(URISyntaxException bad){throw new IOException("Invalid HLS redirect");}
            }finally{if(!keep){connection.disconnect();if(request==connection)request=null;}}
        }
        throw new IOException("HLS redirect limit");
    }
    private Playlist fetchPlaylist(URI address)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();URI finalAddress=fetch(address,out,128*1024);
        return parse(out.toString(StandardCharsets.UTF_8.name()),finalAddress);
    }
    private URI fetch(URI address,OutputStream out,int limit)throws IOException{
        HttpURLConnection connection=connect(address);
        try{
            long expected=connection.getContentLengthLong();
            if(expected>limit)throw new IOException("HLS resource limit");
            try(InputStream in=connection.getInputStream()){
                byte[] data=transfer;int total=0;
                for(int n;(n=in.read(data))!=-1;){if(closed||Thread.currentThread().isInterrupted())throw new InterruptedIOException();if((total+=n)>limit)throw new IOException("HLS resource limit");out.write(data,0,n);}
                // Some origins return 200 with no media or close early. Retry before
                // committing the segment. Decoded length can differ for compressed bodies.
                if(total==0)throw new EOFException("Empty HLS resource");
                if(expected>=0&&expected!=total){
                    String encoding=connection.getContentEncoding();
                    if(encoding==null||encoding.isEmpty()||"identity".equalsIgnoreCase(encoding))
                        throw new EOFException("Incomplete HLS resource");
                }
            }
            try{return connection.getURL().toURI();}catch(URISyntaxException bad){throw new IOException("Invalid HLS response address");}
        }finally{connection.disconnect();if(request==connection)request=null;}
    }
    private void download(String url){
        try{
            URI uri=URI.create(url);Playlist list=null;
            for(int depth=0;depth<3;depth++){list=fetchPlaylist(uri);uri=list.address;if(list.variant==null)break;uri=list.variant;if(depth==2)throw new IOException("Nested HLS limit");}
            int errors=0;
            long windowStart=-1,candidate=-1,previousStart=-1,previousEnd=-1;
            long missingSequence=-1,skipFrom=-1,skipThrough=-1;
            while(!closed){
                try{
                    if(list==null){
                        list=fetchPlaylist(uri);
                        uri=list.address;
                    }
                    if(lastSequence>=0&&!Objects.equals(initUri,list.init))throw new ChangedInit();
                    if(list.init!=null&&!list.init.equals(initUri)){
                        File init=new File(directory,"init.bin");
                        try(OutputStream out=new FileOutputStream(init)){fetch(list.init,out,8*1024*1024);}
                    }
                    if(list.parts.isEmpty())throw new IOException("Missing media playlist");
                    long first=list.parts.get(0).sequence,edge=list.parts.get(list.parts.size()-1).sequence;
                    // A stale response from the old encoder must not jump us straight back to it.
                    if(first>lastSequence+1&&edge>=previousStart&&first<=previousEnd)
                        throw new IOException("Stale HLS window");
                    // A single old playlist (or repeated identical polls) is not a restart.
                    // Require two overlapping, advancing live windows entirely below the last one.
                    boolean behind=!list.end&&edge<windowStart;
                    boolean restart=behind&&first<=candidate&&candidate<edge;
                    if(!restart)candidate=behind?edge:-1;
                    int start=lastSequence<0||restart?Math.max(0,list.parts.size()-3):0;
                    for(int i=start;i<list.parts.size()&&!closed;i++){
                        Part p=list.parts.get(i);if(!restart&&p.sequence<=lastSequence)continue;
                        if(p.sequence>=skipFrom&&p.sequence<=skipThrough&&i+1<list.parts.size())continue;
                        if(lastLocalSequence==Long.MAX_VALUE)throw new IOException("HLS sequence limit");
                        long local=lastLocalSequence<0?p.sequence:lastLocalSequence+1;
                        boolean gap=lastSequence>=0&&p.sequence!=lastSequence+1;
                        File temp=new File(directory,local+".part"),dest=new File(directory,local+".seg");
                        try{
                            try(OutputStream out=new FileOutputStream(temp)){fetch(p.url,out,MAX_SEGMENT);}
                            if(!temp.renameTo(dest))throw new IOException("Buffer write failed");
                        }catch(IOException failure){
                            temp.delete();
                            // A part may be advertised before it reaches the CDN. Only
                            // skip a repeated 404/410 if a newer part can take over.
                            // The sequence jump marks the next stored part discontinuous.
                            if(failure instanceof MissingResource){
                                if(missingSequence==p.sequence&&i+1<list.parts.size()){
                                    // Keep a single span until playback resumes so two
                                    // adjacent holes cannot exhaust the retry budget.
                                    if(skipFrom<0||p.sequence!=skipThrough+1)skipFrom=p.sequence;
                                    skipThrough=p.sequence;
                                    continue;
                                }
                                missingSequence=p.sequence;
                            }else missingSequence=-1;
                            throw failure;
                        }
                        missingSequence=skipFrom=skipThrough=-1;
                        synchronized(this){
                            if(closed){dest.delete();return;}
                            initUri=list.init;
                            parts.put(local,new Part(local,p.seconds,null,p.discontinuity||gap));
                            bytes+=dest.length();duration+=p.seconds;
                            // Only commit the new source window after its first segment is on disk.
                            if(restart){
                                previousStart=windowStart;previousEnd=lastSequence;
                                candidate=-1;restart=false;
                            }
                            windowStart=first;
                            lastSequence=p.sequence;lastLocalSequence=local;
                            prune();notifyAll();
                        }
                    }
                    if(list.end){
                        synchronized(this){end=true;notifyAll();}
                        return;
                    }
                    errors=0;
                }catch(ChangedInit unsupported){throw unsupported;}
                catch(IOException transientError){if(closed)return;if(limited||++errors>3)throw transientError;}
                list=null;
                Thread.sleep(1500);
            }
        }catch(Exception unsupported){failed=true;synchronized(this){notifyAll();}}
    }
    private void prune(){
        Iterator<Map.Entry<Long,Part>> it=parts.entrySet().iterator();
        while(parts.size()>2&&(bytes>MAX_BYTES||directory.getUsableSpace()<32L*1024*1024||duration>MAX_SECONDS||parts.size()>MAX_SEGMENTS)){
            Map.Entry<Long,Part> old=it.next();
            File file=new File(directory,old.getKey()+".seg");
            long size=file.length();
            if(!file.delete())break;
            bytes-=size;duration-=old.getValue().seconds;
            if(old.getValue().discontinuity)removedDiscontinuities++;
            it.remove();
        }
    }
    private synchronized byte[] playlist()throws InterruptedException{
        long until=android.os.SystemClock.elapsedRealtime()+12000;
        while(parts.size()<2&&!end&&!failed&&!closed){
            long remaining=until-android.os.SystemClock.elapsedRealtime();
            if(remaining<=0)break;
            wait(remaining);
        }
        if(failed||parts.isEmpty())return null;
        double max=1;for(Part p:parts.values())max=Math.max(max,p.seconds);
        StringBuilder s=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:"+(initUri!=null?6:3)+"\n#EXT-X-TARGETDURATION:")
            .append((int)Math.ceil(max)).append("\n#EXT-X-MEDIA-SEQUENCE:").append(parts.keySet().iterator().next()).append('\n');
        if(removedDiscontinuities>0)s.append("#EXT-X-DISCONTINUITY-SEQUENCE:").append(removedDiscontinuities).append('\n');
        if(initUri!=null)s.append("#EXT-X-MAP:URI=\"init.bin\"\n");
        for(Part p:parts.values()){
            if(p.discontinuity)s.append("#EXT-X-DISCONTINUITY\n");
            s.append("#EXTINF:").append(p.seconds).append(",\n").append(p.sequence).append(".seg\n");
        }
        if(end)s.append("#EXT-X-ENDLIST\n");
        return s.toString().getBytes(StandardCharsets.US_ASCII);
    }
    private void serve(){
        byte[] b=new byte[8192];
        while(!closed){
            try{
                Socket s=server.accept();client=s;
                try{
                    s.setSoTimeout(6000);String[] first=VelaConnect.line(s.getInputStream(),1024).split(" ");
                    if(first.length!=3||!first[0].equals("GET"))continue;
                    for(int i=0;i<20;i++)if(VelaConnect.line(s.getInputStream(),2048).isEmpty())break;
                    String prefix="/"+token+"/";if(!first[1].startsWith(prefix))continue;
                    String path=first[1].substring(prefix.length());
                    if(path.equals("index.m3u8")){
                        byte[] body=playlist();
                        if(body==null){
                            s.getOutputStream().write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                            continue;
                        }
                        header(s,"application/vnd.apple.mpegurl",body.length);s.getOutputStream().write(body);
                    }else if(path.equals("init.bin")||path.matches("[0-9]{1,19}\\.seg")){
                        File file=new File(directory,path);if(!file.isFile())continue;
                        try(InputStream in=new FileInputStream(file)){
                            header(s,"video/mp2t",file.length());
                            for(int n;(n=in.read(b))!=-1&&!closed;)s.getOutputStream().write(b,0,n);
                        }
                    }
                }finally{s.close();client=null;}
            }catch(SocketTimeoutException tick){}catch(Exception invalid){/* No stream URLs or account data are written to logs. */}
        }
    }
    private static void header(Socket s,String type,long size)throws IOException{s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: "+type+"\r\nContent-Length: "+size+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));}
    public synchronized void close(){if(closed)return;closed=true;if(request!=null)request.disconnect();try{server.close();if(client!=null)client.close();}catch(IOException ignored){}network.interrupt();local.interrupt();parts.clear();notifyAll();File[] files=directory.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();directory.delete();synchronized(ACTIVE){ACTIVE.remove(directory.getName());}}
}
