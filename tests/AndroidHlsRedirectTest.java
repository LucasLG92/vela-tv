package tv.vela.launcher;

import android.app.*;import android.content.*;import android.os.*;import java.io.*;import java.net.*;import java.lang.reflect.*;import java.nio.charset.StandardCharsets;import java.security.cert.Certificate;import javax.net.ssl.*;import java.util.*;import java.util.concurrent.atomic.AtomicInteger;

/** Redirected HLS on a synthetic loopback origin only; no provider, account or decoder. */
public final class AndroidHlsRedirectTest extends Instrumentation {
    private Fixture fixture;private VelaHlsBuffer buffer;private Context context;private String phase="setup";private final AtomicInteger redirected=new AtomicInteger();
    void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    interface Ready{boolean ready()throws Exception;}
    void await(Ready value)throws Exception{long end=SystemClock.elapsedRealtime()+12000;while(SystemClock.elapsedRealtime()<end){if(value.ready())return;Thread.sleep(30);}throw new AssertionError("Timeout: "+phase);}
    static byte[] text(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static final class Fixture implements AutoCloseable {
        final AtomicInteger polls=new AtomicInteger();
        final AtomicInteger restartPolls=new AtomicInteger();
        final AtomicInteger backToBack=new AtomicInteger();
        final AtomicInteger lostHits=new AtomicInteger(),lateHits=new AtomicInteger(),busyHits=new AtomicInteger();
        final AtomicInteger emptyHits=new AtomicInteger(),shortHits=new AtomicInteger(),badHits=new AtomicInteger();
        final ServerSocket server=new ServerSocket();final Set<String> paths=Collections.synchronizedSet(new HashSet<>());final Thread worker;volatile boolean closed,rotate;volatile int skip;
        Fixture()throws IOException{server.bind(new InetSocketAddress("127.0.0.1",0));worker=new Thread(this::serve,"hls-test-origin");worker.setDaemon(true);worker.start();}
        String url(String path){return "http://127.0.0.1:"+server.getLocalPort()+path;}
        void serve(){while(!closed)try(Socket socket=server.accept()){socket.setSoTimeout(2000);InputStream in=socket.getInputStream();
            String[] first=VelaConnect.line(in,1024).split(" ");if(first.length<2)continue;
            for(int headers=0;!VelaConnect.line(in,2048).isEmpty();headers++)if(headers>=32)throw new IOException("Too many fixture headers");
            String path=first[1];paths.add(path);int status=200;String location="";byte[] body;
            if(path.equals("/p/master/live.m3u8"))body=text("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000000\nlevels/live.m3u8\n");
            else if(path.equals("/p/master/levels/live.m3u8")){status=307;location="../../edge/live.m3u8";body=new byte[0];}
            else if(path.equals("/p/edge/live.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:10\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:4,\none.ts\n#EXTINF:4,\ntwo.ts\n#EXT-X-ENDLIST\n");
            else if(path.equals("/p/edge/two.ts")){status=302;location="chunks/two.ts";body=new byte[0];}
            else if(path.equals("/p/edge/one.ts")||path.equals("/p/edge/chunks/two.ts")||path.equals("/p/edge/init.mp4")){body=new byte[188*4];Arrays.fill(body,(byte)0x47);}
            else if(path.startsWith("/holes/")){
                if(path.equals("/holes/pair.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\none.ts\n"
                    +(paths.contains("/holes/one.ts")?"#EXTINF:4,\ngone.ts\n#EXTINF:4,\ngone2.ts\n#EXTINF:4,\nthree.ts\n#EXT-X-ENDLIST\n":""));
                else if(path.startsWith("/holes/gone")){backToBack.incrementAndGet();status=410;body=new byte[0];}
                else if(path.endsWith(".m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:30\n"
                    +"#EXTINF:4,\none.ts\n#EXTINF:4,\n"+path.substring(7,path.indexOf('.'))+".ts\n#EXTINF:4,\nthree.ts\n#EXT-X-ENDLIST\n");
                else if(path.equals("/holes/lost.ts")){lostHits.incrementAndGet();status=404;body=new byte[0];}
                else if(path.equals("/holes/late.ts")&&lateHits.incrementAndGet()==1){status=404;body=new byte[0];}
                else if(path.equals("/holes/busy.ts")&&busyHits.incrementAndGet()<=2){status=503;body=new byte[0];}
                else body=text(path);
            }
            else if(path.equals("/gaps/live.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:20\n"
                +"#EXTINF:4,\none.ts\n#EXTINF:4,\n#EXT-X-GAP\nmissing.ts\n"
                +"#EXT-X-GAP\n#EXTINF:4,\nabsent.ts\n#EXTINF:4,\nfour.ts\n#EXT-X-ENDLIST\n");
            else if(path.equals("/gaps/one.ts")||path.equals("/gaps/four.ts"))body=text(path);
            else if(path.equals("/partial/live.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\none.ts\n#EXTINF:4,\ntwo.ts\n#EXT-X-ENDLIST\n");
            else if(path.equals("/partial/one.ts"))body=emptyHits.incrementAndGet()==1?new byte[0]:text("first");
            else if(path.equals("/partial/two.ts"))body=text("second");
            else if(path.equals("/partial/bad.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nbad.ts\n#EXT-X-ENDLIST\n");
            else if(path.equals("/partial/bad.ts")){badHits.incrementAndGet();body=new byte[0];}
            else if(path.equals("/restart/live.m3u8")){
                // A stale window twice, a normal refresh, then two advancing windows from a restarted encoder.
                // One stale response from the previous encoder arrives after the new feed is already playing.
                int[] starts={100,5,5,101,0,1,101,2};
                int poll=Math.min(restartPolls.getAndIncrement(),starts.length-1),start=starts[poll];
                StringBuilder list=new StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:").append(start).append('\n');
                for(int n=start;n<start+2;n++)list.append("#EXTINF:4,\n").append(n).append(".ts\n");
                if(poll==starts.length-1)list.append("#EXT-X-ENDLIST\n");
                body=text(list.toString());
            }else if(path.startsWith("/restart/"))body=text(path);
            else if(path.equals("/skip/live.m3u8")){
                StringBuilder list=new StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:120\n");
                int start=skip==0?10:skip==2?16:paths.contains("/skip/lost.ts")?14:12;
                list.append("#EXT-X-MEDIA-SEQUENCE:").append(start).append('\n');
                if(start==12)list.append("#EXTINF:120,\nlost.ts\n");
                else for(int n=start;n<start+(skip==2?10:2);n++)list.append("#EXTINF:120,\n").append(n).append(".ts\n");
                if(skip==2)list.append("#EXT-X-ENDLIST\n");
                body=text(list.toString());
            }else if(path.startsWith("/skip/")&&!path.equals("/skip/lost.ts"))body=text(path);
            else if(path.equals("/resources/media?stage=entry")){status=302;location="?stage=stream%2Fone#edge";body=new byte[0];}
            else if(path.equals("/resources/media?stage=stream%2Fone"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MAP:URI=\"?init=a%2Fb\"\n#EXTINF:4,\n?segment=x%2By\n#EXT-X-ENDLIST\n");
            else if(path.equals("/resources/media?init=a%2Fb")||path.equals("/resources/media?segment=x%2By"))body=text(path);
            else if(path.equals("/recovery/playlist")){
                int attempt=polls.incrementAndGet();
                if(attempt==2||attempt==3){status=503;body=new byte[0];}
                else if(attempt==1)body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nfirst.ts\n");
                else body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:4,\nsecond.ts\n#EXT-X-ENDLIST\n");
            }else if(path.equals("/recovery/first.ts")||path.equals("/recovery/second.ts"))body=text(path);
            else if(path.equals("/rotation/mixed.m3u8"))body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MAP:URI=\"old.mp4\"\n#EXTINF:4,\none.m4s\n#EXT-X-DISCONTINUITY\n#EXT-X-MAP:URI=\"new.mp4\"\n#EXTINF:4,\nthree.m4s\n#EXT-X-ENDLIST\n");
            else if(path.equals("/rotation/live.m3u8")){
                String playlist=rotate
                    ? "#EXT-X-MEDIA-SEQUENCE:12\n#EXT-X-DISCONTINUITY\n#EXT-X-MAP:URI=\"new.mp4\"\n#EXTINF:4,\nthree.m4s\n#EXT-X-ENDLIST\n"
                    : "#EXT-X-MEDIA-SEQUENCE:10\n#EXT-X-MAP:URI=\"old.mp4\"\n#EXTINF:4,\none.m4s\n#EXT-X-MAP:URI=\"old.mp4\"\n#EXTINF:4,\ntwo.m4s\n";
                body=text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n"+playlist);
            }else if(path.startsWith("/rotation/"))body=text(path);
            else{status=404;body=new byte[0];}
            OutputStream out=socket.getOutputStream();out.write(text("HTTP/1.1 "+status+" Test\r\n"+(location.isEmpty()?"":"Location: "+location+"\r\n")+"Content-Length: "+body.length+"\r\nConnection: close\r\n\r\n"));
            boolean truncated=path.equals("/partial/two.ts")&&shortHits.incrementAndGet()==1;
            out.write(body,0,truncated?2:body.length);out.flush();
        }catch(IOException ignored){}}
        public void close(){closed=true;try{server.close();worker.join(1000);}catch(Exception ignored){}}
    }
    private static HttpURLConnection open(String address)throws IOException{
        HttpURLConnection response=(HttpURLConnection)new URL(address).openConnection();
        response.setConnectTimeout(3000);response.setReadTimeout(5000);return response;
    }
    private static String read(String address)throws IOException{
        HttpURLConnection response=open(address);
        try(InputStream in=response.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] bytes=new byte[1024];for(int n;(n=in.read(bytes))!=-1;)out.write(bytes,0,n);
            return out.toString("UTF-8");
        }finally{response.disconnect();}
    }
    private void assertUnavailable()throws Exception{
        HttpURLConnection response=open(buffer.url());
        try{check(response.getResponseCode()==503,"Failed buffer still served a playlist");}finally{response.disconnect();}
    }
    void checkMapRotation()throws Exception{
        phase="map-change-within-playlist";
        buffer=new VelaHlsBuffer(context,fixture.url("/rotation/mixed.m3u8"));
        await(()->(Boolean)field(buffer,"failed"));assertUnavailable();
        check(buffer.bytes()==0&&!fixture.paths.contains("/rotation/three.m4s"),"Segments with different maps entered the ring");
        buffer.close();buffer=null;

        phase="map-change-on-refresh";
        buffer=new VelaHlsBuffer(context,fixture.url("/rotation/live.m3u8"));
        String first=read(buffer.url());
        check(first.contains("10.seg")&&first.contains("11.seg")&&first.contains("#EXT-X-MAP:URI=\"init.bin\""),"Repeated stable map failed to buffer");
        String localInit=new URL(new URL(buffer.url()),"init.bin").toString();
        check(read(localInit).equals("/rotation/old.mp4"),"Wrong initialization data for the first segments");
        fixture.rotate=true;
        await(()->(Boolean)field(buffer,"failed"));assertUnavailable();
        check(!fixture.paths.contains("/rotation/three.m4s"),"New segment downloaded with the old map");
        buffer.close();buffer=null;
    }
    void queryResources()throws Exception{
        phase="query-only HLS resources";
        buffer=new VelaHlsBuffer(context,fixture.url("/resources/media?stage=entry"));
        try{
            await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
            check(!(Boolean)field(buffer,"failed"),"Query redirect, map or segment lost the resource path or encoded query");
            check(read(buffer.url()).contains("0.seg")&&fixture.paths.contains("/resources/media?init=a%2Fb")&&fixture.paths.contains("/resources/media?segment=x%2By"),"Query-only media was not buffered");
        }finally{buffer.close();buffer=null;}
    }
    void temporaryOutage()throws Exception{
        phase="two missed HLS refreshes";
        buffer=new VelaHlsBuffer(context,fixture.url("/recovery/playlist"));
        try{
            await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
            check(!(Boolean)field(buffer,"failed"),"Two temporary refresh failures discarded the working local buffer");
            String list=read(buffer.url());
            check(list.contains("0.seg")&&list.contains("1.seg")&&list.contains("#EXT-X-ENDLIST"),"Recovery lost playable segments");
        }finally{buffer.close();buffer=null;}
    }
    void missedSegments()throws Exception{
        phase="recovery after the provider window skips a segment";
        buffer=new VelaHlsBuffer(context,fixture.url("/skip/live.m3u8"));
        try{
            String first=read(buffer.url());
            check(first.contains("10.seg")&&first.contains("11.seg"),"Initial window missing");
            fixture.skip=1;
            await(()->buffer.seconds()>=480);
            File dir=(File)field(buffer,"directory");
            String recovered=read(buffer.url());
            check(recovered.contains("#EXT-X-DISCONTINUITY\n#EXTINF:120.0,\n12.seg")&&recovered.contains("13.seg"),"A skipped source sequence silently renumbered the live window");
            check(!new File(dir,"12.part").exists(),"Failed segment left an untracked temporary file");
            String segment=new URL(new URL(buffer.url()),"12.seg").toString();
            check(read(segment).equals("/skip/14.ts"),"The first segment after the gap changed identity");
            fixture.skip=2;
            await(()->(Boolean)field(buffer,"end"));
            String pruned=read(buffer.url());
            check(pruned.contains("#EXT-X-MEDIA-SEQUENCE:17\n")&&pruned.contains("#EXT-X-DISCONTINUITY-SEQUENCE:1\n"),"Pruning changed the identity of the retained segments");
        }finally{buffer.close();buffer=null;}
    }
    void declaredGaps()throws Exception{
        phase="declared HLS gaps";
        buffer=new VelaHlsBuffer(context,fixture.url("/gaps/live.m3u8"));
        try{
            await(()->(Boolean)field(buffer,"end")||fixture.paths.contains("/gaps/missing.ts")||fixture.paths.contains("/gaps/absent.ts"));
            check(!fixture.paths.contains("/gaps/missing.ts")&&!fixture.paths.contains("/gaps/absent.ts"),"Requested an unavailable segment");
            String list=read(buffer.url());
            check(buffer.seconds()==8&&list.contains("20.seg\n#EXT-X-DISCONTINUITY\n#EXTINF:4.0,\n21.seg\n#EXT-X-ENDLIST"),
                "Declared gaps changed playable duration or lost the discontinuity");
            check(read(new URL(new URL(buffer.url()),"21.seg").toString()).equals("/gaps/four.ts"),"Wrong content after declared gap");
        }finally{buffer.close();buffer=null;}
    }
    void unmarkedGaps()throws Exception{
        phase="two consecutive unmarked HLS gaps";
        buffer=new VelaHlsBuffer(context,fixture.url("/holes/pair.m3u8"));
        try{
            await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
            check(!(Boolean)field(buffer,"failed")&&fixture.backToBack.get()==4&&buffer.seconds()==8,
                "Retried media already confirmed missing");
            check(read(buffer.url()).contains("0.seg\n#EXT-X-DISCONTINUITY\n#EXTINF:4.0,\n1.seg\n#EXT-X-ENDLIST"),
                "Two adjacent holes should signal a single discontinuity");
        }finally{buffer.close();buffer=null;}
        for(String kind:new String[]{"lost","late","busy"}){
            phase="unmarked HLS gap: "+kind;
            buffer=new VelaHlsBuffer(context,fixture.url("/holes/"+kind+".m3u8"));
            try{
                await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
                check(!(Boolean)field(buffer,"failed"),"A missing middle segment blocked the rest of the window");
                URL local=new URL(buffer.url());
                String list=read(buffer.url());
                if(kind.equals("lost")){
                    check(fixture.lostHits.get()==2&&buffer.seconds()==8&&list.contains("30.seg\n#EXT-X-DISCONTINUITY\n#EXTINF:4.0,\n31.seg\n#EXT-X-ENDLIST"),
                        "Permanent gap was not retried once and marked as a discontinuity");
                    check(read(new URL(local,"31.seg").toString()).equals("/holes/three.ts"),"Skipped the wrong part");
                }else{
                    check((kind.equals("late")?fixture.lateHits.get()==2:fixture.busyHits.get()==3)
                        &&buffer.seconds()==12&&!list.contains("#EXT-X-DISCONTINUITY"),"Dropped recoverable media");
                    check(read(new URL(local,"31.seg").toString()).equals("/holes/"+kind+".ts"),"Lost delayed media");
                }
            }finally{buffer.close();buffer=null;}
        }
    }
    void incompleteSegments()throws Exception{
        phase="empty and truncated HTTP 200 media";
        buffer=new VelaHlsBuffer(context,fixture.url("/partial/live.m3u8"));
        try{
            await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
            check(fixture.emptyHits.get()==2&&fixture.shortHits.get()==2,"Invalid segment cached or complete segment downloaded again");
            URL local=new URL(buffer.url());
            check(buffer.bytes()==11&&buffer.seconds()==8&&read(new URL(local,"0.seg").toString()).equals("first")
                    &&read(new URL(local,"1.seg").toString()).equals("second"),"Partial media reached the decoder");
        }finally{buffer.close();buffer=null;}
        phase="permanently empty segment";
        buffer=new VelaHlsBuffer(context,fixture.url("/partial/bad.m3u8"));
        try{
            await(()->(Boolean)field(buffer,"failed")||(Boolean)field(buffer,"end"));
            check(fixture.badHits.get()==4&&buffer.bytes()==0&&buffer.seconds()==0,"Empty media did not respect retry limits");
            check(!new File((File)field(buffer,"directory"),"0.part").exists(),"Incomplete file left on disk");
            assertUnavailable();
        }finally{buffer.close();buffer=null;}
    }
    void encoderRestart()throws Exception{
        phase="HLS sequence restart with stale refreshes";
        buffer=new VelaHlsBuffer(context,fixture.url("/restart/live.m3u8"));
        try{
            await(()->buffer.seconds()>=12);
            await(()->(Boolean)field(buffer,"end")||(Boolean)field(buffer,"failed"));
            String local=read(buffer.url());
            check(!fixture.paths.contains("/restart/5.ts")&&!fixture.paths.contains("/restart/6.ts"),"Replayed a stale playlist");
            check(buffer.seconds()==24&&local.contains("102.seg\n#EXT-X-DISCONTINUITY\n#EXTINF:4.0,\n103.seg\n")
                    &&local.contains("105.seg\n#EXT-X-ENDLIST"),"Sequence reset stalled the ring or repeated old segments");
            for(int i=0;i<6;i++){
                String address=new URL(new URL(buffer.url()),(100+i)+".seg").toString();
                check(read(address).equals("/restart/"+(i<3?100+i:i-2)+".ts"),"Wrong local sequence after restart");
            }
        }finally{buffer.close();buffer=null;}
    }
    void checkRenditions()throws Exception{
        URI base=new URI("https://vela-fixture.invalid/master.m3u8");
        String video="#EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO=\"main\"\nvideo.m3u8\n";
        String group="#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"main\",NAME=\"Stereo, English\"";
        String sidecar=",URI=\"audio.m3u8\"\n";
        for(String master:new String[]{group+sidecar+video,video+group+sidecar}){
            boolean direct=false;
            try{VelaHlsBuffer.parse("#EXTM3U\n"+master,base);}catch(IOException unsupported){direct=true;}
            check(direct,"External audio was discarded");
        }
        String unused=group.replace("GROUP-ID=\"main\"","GROUP-ID=\"other\"")+sidecar;
        check(VelaHlsBuffer.parse("#EXTM3U\n"+unused+group+"\n"+video,base).variant.equals(base.resolve("video.m3u8")),"In-band audio or unused renditions disabled local pause");
    }
    void transport(){URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL url){return new HttpsURLConnection(url){
        public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}public String getCipherSuite(){return "fixture";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode()throws IOException{if(!url.getHost().equals("vela-fixture.invalid"))throw new IOException("External network disabled");redirected.incrementAndGet();return 302;}
        public String getHeaderField(String name){if(!name.equalsIgnoreCase("Location"))return null;return url.getPath().equals("/cycle.m3u8")?"/cycle.m3u8":url.getPath().equals("/unsafe.m3u8")?"file:///never-request-this":fixture.url("/p/master/live.m3u8");}
        public InputStream getInputStream(){return new ByteArrayInputStream(new byte[0]);}
    };}}:null);}
    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();boolean success=false;try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        fixture=new Fixture();transport();phase="redirected-playlist";buffer=new VelaHlsBuffer(context,"https://vela-fixture.invalid/entry.m3u8");await(()->buffer.seconds()>=8||(Boolean)field(buffer,"failed"));check(!(Boolean)field(buffer,"failed"),"Redirected HLS was rejected before segments could load");check(buffer.bytes()==188*8,"Redirected segments were not stored intact");
        check(fixture.paths.containsAll(Arrays.asList("/p/master/live.m3u8","/p/master/levels/live.m3u8","/p/edge/live.m3u8","/p/edge/init.mp4","/p/edge/one.ts","/p/edge/two.ts","/p/edge/chunks/two.ts")),"Relative URLs were not resolved against the final playlist location");
        String playlist=read(buffer.url());check(playlist.contains("10.seg")&&playlist.contains("11.seg")&&playlist.contains("#EXT-X-MAP")&&playlist.contains("#EXT-X-ENDLIST"),"Loopback playlist lost buffered media");File dir=(File)field(buffer,"directory");buffer.close();buffer=null;check(!dir.exists(),"Closed buffer retained its files");
        checkMapRotation();
        queryResources();temporaryOutage();checkRenditions();declaredGaps();unmarkedGaps();missedSegments();encoderRestart();incompleteSegments();
        phase="redirect-loop";int before=redirected.get();buffer=new VelaHlsBuffer(context,"https://vela-fixture.invalid/cycle.m3u8");await(()->(Boolean)field(buffer,"failed"));check(redirected.get()-before<=6,"Redirect loop was not bounded");buffer.close();buffer=null;
        phase="unsafe-redirect";buffer=new VelaHlsBuffer(context,"https://vela-fixture.invalid/unsafe.m3u8");await(()->(Boolean)field(buffer,"failed"));check(buffer.bytes()==0,"Unsupported redirect scheme loaded data");buffer.close();buffer=null;success=true;result.putString("result","PASS HTTPS-to-HTTP media redirect, master/media/segment redirects, final URI resolution, bounded loop, invalid scheme, query-only resources, stable and rotating maps, missing and delayed segments, temporary outage recovery, linked audio fallback and disk cleanup");
    }catch(Throwable e){result.putString("result","FAIL "+phase+": "+e.getClass().getSimpleName()+" · "+e.getMessage());}finally{if(buffer!=null)buffer.close();if(fixture!=null)fixture.close();}finish(success?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
