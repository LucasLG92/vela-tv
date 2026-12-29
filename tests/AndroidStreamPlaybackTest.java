package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.graphics.*;
import java.util.concurrent.FutureTask;
import android.view.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;

/** Real HTTP/HLS/TS decoding on an explicitly owned emulator; never a subscriber's account. */
public final class AndroidStreamPlaybackTest extends Instrumentation {
    private Context context;private Activity activity;private LiveTvPlayer player;private Bundle args;
    private String base,profile,previous,mode,phase="setup";private final Bundle result=new Bundle();
    interface Ready {boolean ready()throws Exception;}
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    Object field(Object target,String name)throws Exception{for(Class<?> c=target.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void ui(Runnable work){runOnMainSync(work);waitForIdleSync();}
    void await(Ready work)throws Exception{long until=SystemClock.elapsedRealtime()+35000;while(SystemClock.elapsedRealtime()<until){waitForIdleSync();if(work.ready())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    JSONObject metrics()throws Exception{try(InputStream in=new URL(base+"/metrics").openStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] block=new byte[4096];for(int n;(n=in.read(block))!=-1;)out.write(block,0,n);return new JSONObject(out.toString("UTF-8"));}}
    LiveTvData.Channel channel(String id,String url){return new LiveTvData.Channel(id,"Fixture FHD","Fixture",base+"/logo.png",Collections.singletonList(base+url));}
    void tune(LiveTvData.Channel channel){ui(()->{player.pause();player.select(channel);player.resume();});}
    void decoded()throws Exception{await(()->player.rendered);check((player.dvr==null)!=(player.player==null),"Two playback engines are active");}
    void stop(){ui(player::pause);check(player.dvr==null&&player.player==null,"Pause retained a decoder");}
    void cachedChannels(String mode,String source)throws Exception{
        File file=new File(context.getCacheDir(),"tv-catalogs/channels.db");
        String active=LiveTvData.source(context);
        try(android.database.sqlite.SQLiteDatabase db=android.database.sqlite.SQLiteDatabase.openDatabase(
                file.getPath(),null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE)){
            db.execSQL("UPDATE catalogs SET updated=? WHERE source=?",new Object[]{System.currentTimeMillis()-5*3600_000L,source});
            TvCatalogCache.Page saved=TvPlayerCatalog.warmPage(context,mode,active,"@all",0);
            check(saved!=null&&!saved.channels.isEmpty()&&saved.channels.get(0).playable(),"No warm "+mode+" channels");
            check(TvPlayerCatalog.warmPage(context,mode,active+"-other","@all",0)==null,"Mismatched provider opened");
            db.execSQL("UPDATE catalogs SET updated=0 WHERE source=?",new Object[]{source});
            check(TvPlayerCatalog.warmPage(context,mode,active,"@all",0)==null,"Expired provider opened");
            db.execSQL("UPDATE catalogs SET updated=? WHERE source=?",new Object[]{System.currentTimeMillis(),source});
        }
    }
    void sports()throws Exception{
        VelaPlaybackPanel.prefs(context).edit().putInt("buffer",1).commit();
        VelaFrameRate.mode(context,VelaFrameRate.SEAMLESS);
        for(int rate:new int[]{50,60}){
            phase="sports "+rate;
            long start=SystemClock.elapsedRealtime();
            tune(channel("sports"+rate,"/sport"+rate+"/game.m3u8"));decoded();
            result.putLong("sports_"+rate+"_start_ms",SystemClock.elapsedRealtime()-start);
            final float[] current={0};
            final long[] frames={0,0};
            ui(()->frames[0]=player.dvr.progress());
            Thread.sleep(3400);
            ui(()->{current[0]=player.dvr.frameRate();frames[1]=player.dvr.progress();});
            ui(()->{
                check(player.dvr.diagnostics().contains("fps")&&!player.dvr.diagnostics().contains("http"),
                    "Live metrics contain a URL or no video timing");
                check(player.dvr.targetMs(Long.MAX_VALUE)==4000,"Unbounded steady-state buffer");
            });
            result.putFloat("sports_"+rate+"_fps",current[0]);
            result.putLong("sports_"+rate+"_frames",frames[1]-frames[0]);
            check(Math.abs(current[0]-rate)<0.1&&frames[1]>frames[0],"Bad timing or no video "+rate);
            stop();
        }
        VelaFrameRate.mode(context,0);
        phase="warm zap and memory";
        tune(channel("warm","/alternate.m3u8"));decoded();
        Thread.sleep(1300);
        long[] times=new long[5],pss=new long[5];
        for(int i=0;i<times.length;i++){
            LiveTvData.Channel next=channel("bench-"+i,"/bench"+i+".m3u8");
            long started=SystemClock.elapsedRealtime();
            ui(()->player.select(next));decoded();
            times[i]=SystemClock.elapsedRealtime()-started;
            Thread.sleep(1600);
            check(player.selected==next&&player.rendered&&player.dvr!=null&&player.player==null,"Wrong channel or extra engine");
            pss[i]=Debug.getPss();
        }
        Object load=field(player.dvr,"load");
        Method protect=load.getClass().getDeclaredMethod("protect",long.class);
        protect.setAccessible(true);protect.invoke(load,5000L);
        check(player.dvr.targetMs(5001)==6000&&player.dvr.targetMs(50000)==4000,"Buffer failed to settle after a cut");
        result.putString("zap_samples",Arrays.toString(times));
        result.putString("pss_samples_kib",Arrays.toString(pss));
        Arrays.sort(times);Arrays.sort(pss);
        result.putLong("zap_median_ms",times[2]);result.putLong("video_pss_kib",pss[2]);
        stop();
    }
    void memoryPressure()throws Exception{
        phase="idle vs in-use Media3 pages";
        Class<?> type=Class.forName("tv.vela.launcher.VelaLiveLoadControl");
        Constructor<?> ctor=type.getDeclaredConstructor(VelaPlaybackPolicy.Buffer.class,boolean.class,boolean.class);
        ctor.setAccessible(true);
        Object load=ctor.newInstance(new VelaPlaybackPolicy.Buffer(1,false),false,true);
        Object pool=field(load,"pool");
        Class<?> allocator=pool.getClass();
        Method allocate=allocator.getMethod("allocate");
        Method unused=allocator.getMethod("getUnusedBytesAllocated");
        Method page=allocator.getMethod("getIndividualAllocationLength");
        Method reclaim=type.getDeclaredMethod("reclaim",long.class,boolean.class);
        reclaim.setAccessible(true);
        allocator.getMethod("setTargetBufferSize",int.class).invoke(pool,4*1024*1024);
        Object playing=allocate.invoke(pool);
        Method release=allocator.getMethod("release",playing.getClass());
        Object[] pages=new Object[40];
        for(int i=0;i<pages.length;i++)pages[i]=allocate.invoke(pool);
        for(int i=0;i<pages.length;i++){release.invoke(pool,pages[i]);pages[i]=null;}
        int before=(int)unused.invoke(pool);
        reclaim.invoke(load,5000L,false);reclaim.invoke(load,24999L,false);
        check((int)unused.invoke(pool)==before&&before==1280*1024,"Trim during a short burst");
        reclaim.invoke(load,25000L,false);
        int steady=(int)unused.invoke(pool);
        check(steady==256*1024,"Unexpected spare pages after idle");
        reclaim.invoke(load,26000L,true);
        check((int)unused.invoke(pool)==0&&(int)page.invoke(pool)==32*1024,"Pressure retained spare pages");
        release.invoke(pool,playing);
        check((int)unused.invoke(pool)==32*1024,"Active page not returned after trim");
        result.putString("pool_spare_kib",before/1024+" -> "+steady/1024+" -> 0");
    }
    private int drawerPage=-1;
    private void drawerRollover()throws Exception{
        phase="side list programme changes while a different channel keeps playing";
        LiveTvData.Channel tuned=player.selected;
        Object engine=player.dvr;
        List<LiveTvData.Channel> list=new ArrayList<>();
        list.add(tuned);
        for(int i=1;i<12;i++)list.add(channel("drawer-"+i,"/plain.ts"));
        ui(()->player.channels(list,Collections.emptyMap(),"Fixture",0,25));
        pressPlayerKey(KeyEvent.KEYCODE_DPAD_RIGHT);
        android.widget.ListView rows=(android.widget.ListView)field(player,"quickList");
        ui(()->{rows.requestFocusFromTouch();rows.setSelection(1);});
        await(()->rows.getSelectedItemPosition()==1&&rows.getSelectedView()!=null);
        View row=rows.getSelectedView();
        android.widget.TextView title=(android.widget.TextView)field(row,"show");
        android.widget.TextView footer=(android.widget.TextView)field(player,"quickStatus");
        int[] resets={0};
        android.database.DataSetObserver observer=new android.database.DataSetObserver(){
            @Override public void onChanged(){resets[0]++;}
        };
        LiveTvData.Guide entry=new LiveTvData.Guide();
        long now=System.currentTimeMillis()/1000;
        entry.now=new LiveTvData.Programme(now-120,now+3,"Current listing");
        entry.next=new LiveTvData.Programme(now+3,now+3600,"Later listing");
        ui(()->{
            rows.getAdapter().registerDataSetObserver(observer);
            player.channelGuide(Collections.singletonMap(list.get(1).id,entry));
            player.metadata(null,null);
        });
        check("Current listing".contentEquals(title.getText())&&footer.getText().toString().contains("Later listing"),
                "Drawer did not bind the new guide and next programme");
        long deadline=SystemClock.elapsedRealtime()+5500;
        while(SystemClock.elapsedRealtime()<deadline&&!"Later listing".contentEquals(title.getText())){
            Thread.sleep(100);waitForIdleSync();
        }
        check("Later listing".contentEquals(title.getText())&&!footer.getText().toString().contains("Later listing")
                &&row.getContentDescription().toString().contains("Later listing"),"Drawer kept an expired programme");
        check(row==rows.getSelectedView()&&resets[0]==0,"Programme refresh reset the list or rebound unchanged stations");
        ui(()->rows.getAdapter().unregisterDataSetObserver(observer));
        phase="reuse live drawer rows across channels";
        Set<View> before=new HashSet<>();
        ui(()->{for(int i=0;i<rows.getChildCount();i++)before.add(rows.getChildAt(i));});
        List<LiveTvData.Channel> second=new ArrayList<>();
        for(int i=0;i<12;i++)second.add(channel("station-"+i,"/plain.ts"));
        pressPlayerKey(KeyEvent.KEYCODE_CHANNEL_UP);
        check(drawerPage==1,"CH+ did not request the next drawer page");
        ui(()->player.channels(second,Collections.emptyMap(),"Fixture",1,25));
        await(()->rows.getSelectedItemPosition()==0&&rows.getSelectedView()!=null
                &&second.get(0).id.equals(field(rows.getSelectedView(),"station")));
        int reused=0;
        for(int i=0;i<rows.getChildCount();i++){
            View child=rows.getChildAt(i);
            if(before.contains(child))reused++;
            check(second.get(rows.getFirstVisiblePosition()+i).id.equals(field(child,"station"))
                    &&!child.getContentDescription().toString().contains("Later listing"),
                    "Recycled row kept the previous channel or programme");
        }
        result.putString("drawer_rows_reused",reused+"/"+rows.getChildCount());
        check(reused>0,"Paging rebuilt the entire drawer");
        pressPlayerKey(KeyEvent.KEYCODE_PAGE_DOWN);
        check(drawerPage==2,"Page Down did not advance to the partial page");
        ui(()->player.channels(Collections.singletonList(channel("drawer-end","/plain.ts")),Collections.emptyMap(),"Fixture",2,25));
        await(()->rows.getChildCount()==1&&rows.getSelectedItemPosition()==0);
        pressPlayerKey(KeyEvent.KEYCODE_PAGE_UP);
        check(drawerPage==1,"Page Up did not return from the partial page");
        ui(()->player.channels(second,Collections.emptyMap(),"Fixture",1,25));
        await(()->rows.getSelectedItemPosition()==11);
        pressPlayerKey(KeyEvent.KEYCODE_PAGE_UP);
        check(drawerPage==0,"Page Up did not return to the previous drawer page");
        ui(()->player.channels(list,Collections.emptyMap(),"Fixture",0,25));
        await(()->rows.getSelectedItemPosition()==11);
        pressPlayerKey(KeyEvent.KEYCODE_BACK);
        check(rows.getChildCount()==0&&rows.getAdapter()==null,"Closed drawer retained channel views");
        check(player.selected==tuned&&player.dvr==engine&&player.rendered,"Browsing the drawer disturbed playback");
        result.putString("drawer","PASS focused row, mid-minute rollover, page keys, no adapter reset or decoder change");
    }
    void stability()throws Exception{
        phase="cached guide during a slow refresh";
        XmlTvGuide guide=new XmlTvGuide(context);
        String url="https://vela-fixture.invalid/slow.xml";
        LiveTvData.Channel sample=channel("station","/plain.ts");
        long now=System.currentTimeMillis()/1000;
        java.text.SimpleDateFormat time=new java.text.SimpleDateFormat("yyyyMMddHHmmss Z",Locale.ROOT);
        String xml="<tv><channel id='demo'><display-name>Fixture FHD</display-name></channel>"
            +"<programme channel='demo' start='"+time.format(new Date((now-60)*1000))+"' stop='"
            +time.format(new Date((now+3600)*1000))+"'><title>In progress</title></programme></tv>";
        guide.configure(url);
        guide.importGuide(new ByteArrayInputStream(xml.getBytes("UTF-8")),LiveTvData.hash(url),now);
        java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1);
        FutureTask<Void> refresh=new FutureTask<>(()->{
            synchronized(XmlTvGuide.class){
                File file=new File(context.getCacheDir(),"tv-guide/xmltv.db");
                try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,
                        SQLiteDatabase.OPEN_READWRITE|SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)){
                    db.beginTransactionNonExclusive();
                    try{
                        db.delete("programmes",null,null);
                        entered.countDown();
                        SystemClock.sleep(2200);
                    }finally{db.endTransaction();} // Roll back the incomplete import.
                }
            }
            return null;
        });
        new Thread(refresh).start();
        check(entered.await(5,java.util.concurrent.TimeUnit.SECONDS),"No concurrent writer");
        long begin=SystemClock.elapsedRealtime();
        List<LiveTvData.Programme> programmes=guide.window(Collections.singletonList(sample),now).get(sample.id);
        long elapsed=SystemClock.elapsedRealtime()-begin;
        result.putLong("cached_window_ms",elapsed);
        refresh.get();guide.configure("");
        check(programmes!=null&&!programmes.isEmpty()&&"In progress".equals(programmes.get(0).title),"Cached window empty");
        phase="warm M3U and Xtream pages";
        M3uClient m3u=new M3uClient(context);
        m3u.configure(base+"/warm.m3u","",true);
        String catalog=M3uClient.identity(context);
        try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(catalog)){
            writer.add(sample,false);
            writer.commit(new JSONObject().put("headersVersion",1).toString());
        }
        cachedChannels("m3u",catalog);
        XtreamClient xc=new XtreamClient(context);
        XtreamClient.Account account=xc.login(base,"bare","fixture",true);
        xc.save(account);
        List<XtreamClient.Category> labels=xc.browseCategories();
        check(labels.isEmpty(),"Fixture should have no categories");
        LiveTvData.Channel first=TvPlayerCatalog.page(context,"xtream","@all","Fixture","",0,null,labels).channels.get(0);
        check(metrics().getJSONObject("hits").optInt("bare-categories")==1,"Duplicate category request");
        cachedChannels("xtream","xc:"+account.id+":*");
        XtreamClient.Page fallback=xc.page("*","Fixture",0,"",true);
        check(metrics().getJSONObject("hits").optInt("bare-streams")==2&&fallback.channels.size()==1
            &&fallback.channels.get(0).id.equals(first.id),"Empty refresh replaced the working catalogue");
        LiveTvData.Channel second=new LiveTvData.Channel("xc-102","Slow","Fixture","",Collections.emptyList(),"102",account.id);
        phase="progressive Xtream listings";
        long[] firstAt={0};
        Map<String,LiveTvData.Guide> all=TvPlayerCatalog.cachedGuide(context,Arrays.asList(first,second),
            missing->{throw new AssertionError("Wrong guide source");},xc,partial->{
                if(firstAt[0]==0&&partial.containsKey(first.id))firstAt[0]=SystemClock.elapsedRealtime();
            });
        check(all.size()==2&&firstAt[0]>0,"Missing partial guide");
        long lead=SystemClock.elapsedRealtime()-firstAt[0];
        result.putLong("xtream_first_row_lead_ms",lead);
        check(lead>=500,"Fast channel waited for slow neighbour");
        xc.disconnect();
        phase="HLS via explicit output on an extensionless endpoint";
        tune(channel("query","/watch.php?output=m3u8"));decoded();
        // Live playlists refresh independently of decoder startup.
        result.putInt("hls_playlist_reads",metrics().getJSONObject("hits").optInt("/watch.php"));
        check(player.dvr!=null&&result.getInt("hls_playlist_reads")>0
                &&((VelaPlaybackRecovery)field(player,"recovery")).starts()==1,
            "HLS output should decode directly on Media3");
        drawerRollover();
        stop();
        phase="fast zap collapses intermediate starts";
        tune(channel("initial","/initial.m3u8"));decoded();
        ui(()->{
            player.select(channel("skip1","/skip1.m3u8"));
            player.select(channel("skip2","/skip2.m3u8"));
            player.select(channel("winner","/winner.m3u8"));
        });
        await(()->player.rendered&&player.selected.id.equals("winner"));
        check(metrics().getJSONObject("hits").optInt("/skip2.m3u8")==0,"Opened intermediate channel");
        stop();
        phase="persistent network error with another signal available";
        LiveTvData.Channel unstable=new LiveTvData.Channel("unhealthy","Fixture","Fixture","",
            Arrays.asList(base+"/unhealthy.m3u8",base+"/alternate.m3u8"));
        long start=SystemClock.elapsedRealtime();
        tune(unstable);decoded();
        check(((TvSignalFallback.Signal)field(player,"signal")).url.endsWith("/alternate.m3u8"),"Healthy signal not used");
        int hits=metrics().getJSONObject("hits").optInt("/unhealthy.m3u8");
        check(hits>=1&&hits<=2,"Restarted an unavailable signal after transport retry");
        result.putLong("alternative_first_frame_ms",SystemClock.elapsedRealtime()-start);
        result.putInt("unhealthy_requests",hits);
        stop();
        phase="remember a working backup without changing the guide identity";
        LiveTvData.Channel primary=new LiveTvData.Channel("main-hint","Example HD","Test","",Collections.singletonList(base+"/broken.ts"));
        LiveTvData.Channel backup=new LiveTvData.Channel("spare-hint","Example SD","Test","",Collections.singletonList(base+"/backup.m3u8"));
        primary.variants=Arrays.asList(primary,backup);
        tune(primary);decoded();
        check(player.selected==primary&&((TvSignalFallback.Signal)field(player,"signal")).channel==backup,"Fallback replaced the selected channel");
        int broken=metrics().getJSONObject("hits").optInt("/broken.ts");
        check(broken>0,"Fixture skipped the first failure");
        await(()->VelaPlaybackPolicy.choice(context,primary).backup.equals(VelaPlaybackPolicy.variantKey(backup)));
        stop();
        tune(primary);decoded();
        check(player.selected==primary&&((TvSignalFallback.Signal)field(player,"signal")).channel==backup,"Working backup did not start");
        check(metrics().getJSONObject("hits").optInt("/broken.ts")==broken,"Failed primary reopened on return");
        result.putInt("dead_primary_requests_on_return",0);
        stop();
        TvChannelNames.prefer(context,LiveTvData.source(context),primary);
        tune(primary);decoded();
        check(metrics().getJSONObject("hits").optInt("/broken.ts")>broken,"A saved quality lost priority");
        stop();
        phase="stale live playlist switches to moving alternative";
        LiveTvData.Channel frozen=new LiveTvData.Channel("frozen","Fixture","Fixture","",
            Arrays.asList(base+"/frozen.m3u8",base+"/alternate.m3u8"));
        tune(frozen);decoded();
        check(((TvSignalFallback.Signal)field(player,"signal")).url.endsWith("/frozen.m3u8"),
            "Fixture must play before it stalls");
        long frozenStart=SystemClock.elapsedRealtime();
        await(()->player.rendered&&((TvSignalFallback.Signal)field(player,"signal")).url.endsWith("/alternate.m3u8"));
        check(((VelaPlaybackRecovery)field(player,"recovery")).starts()==2,"Frozen signal restarted before alternative");
        result.putLong("stale_playlist_switch_ms",SystemClock.elapsedRealtime()-frozenStart);
        stop();
        phase="finite HLS played repeatedly as a live signal";
        LiveTvData.Channel live=new LiveTvData.Channel("loop","Loop FHD","Fixture",base+"/logo.png",
            Arrays.asList(base+"/ended.m3u8",base+"/alternate.m3u8"));
        int attempts=metrics().getJSONObject("hits").optInt("/ended.m3u8");
        tune(live);decoded();
        long until=SystemClock.elapsedRealtime()+14500;
        while(SystemClock.elapsedRealtime()<until){
            Thread.sleep(200);
            if(player.rendered&&((TvSignalFallback.Signal)field(player,"signal")).url.endsWith("/alternate.m3u8"))break;
        }
        int requests=metrics().getJSONObject("hits").optInt("/ended.m3u8")-attempts;
        boolean switched=player.rendered&&((TvSignalFallback.Signal)field(player,"signal")).url.endsWith("/alternate.m3u8");
        stop();
        result.putInt("ended_playlist_requests",requests);
        result.putBoolean("live_alternative_rendered",switched);
        check(requests==1&&switched,"Repeated completed broadcast instead of advancing");
        check(elapsed<1800,"Reading an indexed guide waited for a remote refresh");
        phase="zapping away from an unresponsive provider";
        tune(channel("loading","/late.m3u8"));
        await(()->metrics().getJSONObject("hits").optInt("/late.m3u8")>0);
        LiveTvData.Channel replacement=channel("replacement","/alternate.m3u8");
        ui(()->player.select(replacement));
        decoded();
        Thread.sleep(1500);
        check(player.selected==replacement&&player.rendered&&player.dvr!=null,
            "An old startup response disturbed the current signal");
        check(metrics().getJSONObject("hits").optInt("/late.m3u8")==1,"Obsolete signal was retried");
        stop();
    }
    static void longSessionRecovery(){
        for(int engine:new int[]{VelaPlaybackPolicy.MEDIA3,VelaPlaybackPolicy.SYSTEM}){
            VelaPlaybackRecovery session=new VelaPlaybackRecovery();
            session.start("live",engine,0);
            session.linkReturned(0);
            session.playing(0,0);
            long token=0;
            int renewedAt=0;
            for(int seconds=5;seconds<=100;seconds+=5){
                // One held sample every 30 s is too short to trip the stall watchdog.
                if(seconds%30!=0)token++;
                if(session.progress(engine,seconds*1000L,token,false)){
                    check(renewedAt==0,"A single tune renewed twice");
                    renewedAt=seconds;
                }
            }
            check(session.start("live",engine,101000),"Brief stalls exhausted recovery during long playback");
            check(renewedAt==70&&session.starts()==1,"Only advancing intervals should renew the budget");
            check(session.canWaitForLink(VelaPlaybackRecovery.Failure.NETWORK),"Network listener stayed exhausted");

            VelaPlaybackRecovery clip=new VelaPlaybackRecovery();
            clip.start("short",engine,0);
            clip.playing(0,0);
            clip.progress(engine,35000,1,false);
            clip.progress(engine,40000,0,false);
            check(!clip.progress(engine,75000,1,false),"A looping clip renewed recovery after a rewind");
            clip.start("next",engine,76000);
            clip.playing(76000,0);
            check(!clip.progress(engine,111000,2,false),"Separate attempts shared healthy playback");
            check(!clip.progress(engine,151000,3,true),"Paused playback renewed recovery");
            check(!clip.start("late",engine,152000),"Short clips bypassed the overall retry limit");
        }
    }
    static void duplicateFallbacks(String base){
        LiveTvData.Channel primary=new LiveTvData.Channel("main","World HD","News","",Collections.singletonList(base+"/world.ts"));
        LiveTvData.Channel mirror=new LiveTvData.Channel("mirror","World SD","News","",primary.streams);
        primary.variants=Arrays.asList(primary,mirror);
        TvSignalFallback plan=new TvSignalFallback(primary);
        TvSignalFallback.Signal active=plan.next(c->c.streams);
        check(active.channel==primary&&!plan.hasAlternative(false),"Duplicate quality suppressed a retry");
        VelaPlaybackRecovery recovery=new VelaPlaybackRecovery();
        int engine=VelaPlaybackPolicy.MEDIA3;
        recovery.start("world",engine);
        check(recovery.failed(VelaPlaybackRecovery.Failure.NETWORK,engine,true,plan.hasAlternative(false))
            ==VelaPlaybackRecovery.Action.RETRY,"Duplicate URLs exhausted the primary stream");
        recovery.start("world",engine);
        check(recovery.failed(VelaPlaybackRecovery.Failure.STALLED,engine,true,plan.hasAlternative(false))
            ==VelaPlaybackRecovery.Action.NEXT_SIGNAL&&plan.next(c->c.streams)==null&&plan.attempts()==1,
            "The duplicate offered an extra retry");

        LiveTvData.Channel spare=new LiveTvData.Channel("backup","World FHD","News","",
            Arrays.asList(active.url,base+"/other.ts"));
        primary.variants=Arrays.asList(primary,mirror,spare);
        plan=new TvSignalFallback(primary);
        plan.next(c->c.streams);
        check(plan.hasAlternative(false)&&!plan.hasAlternative(true)&&plan.attempts()==1,
            "Lookahead changed the plan or ignored the quality restriction");
        TvSignalFallback.Signal found=plan.next(c->c.streams);
        check(found.channel==spare&&found.url.endsWith("/other.ts")&&!plan.hasAlternative(false),
            "Real alternative behind duplicate URLs was lost or offered twice");
        plan.renew(found);
        check(plan.hasAlternative(true)&&plan.next(c->c.streams,true).url.equals(active.url)
            &&!plan.hasAlternative(false),"Renewal did not refresh the remaining signals");
    }
    static void liveWindowRecovery(){
        VelaPlaybackRecovery.LiveWindow window=new VelaPlaybackRecovery.LiveWindow();
        check(window.claim()&&!window.claim(),"Unlimited live-edge jumps");
        window.sample(1000,1,true);window.sample(61000,1,true);
        check(!window.claim(),"Frozen frames renewed live-edge jump");
        window.sample(62000,2,false);window.sample(125000,3,true);
        check(!window.claim(),"Pause renewed live-edge jump");
        window.sample(185000,4,true);
        check(window.claim()&&!window.claim(),"Stable playback failed to renew one live-edge jump");

        // Count only intervals with observed progress, even if a short hold interrupts them.
        window.sample(0,0,true);
        for(int seconds=5,token=0;seconds<=70;seconds+=5){
            if(seconds%30!=0)token++;
            window.sample(seconds*1000L,token,true);
            if(seconds<70)check(!window.claim(),"Held frames counted as playback");
        }
        check(window.claim()&&!window.claim(),"Short holds permanently disabled live-edge recovery");

        window.sample(0,0,true);window.sample(20000,1,true);
        window.sample(25000,1,false);window.sample(125000,2,true);
        check(!window.claim(),"Resume counted an unobserved pause");
        window.sample(165000,3,true);
        check(window.claim(),"Buffering discarded healthy playback");

        for(long reset:new long[]{0,Long.MIN_VALUE}){
            window.sample(0,0,true);window.sample(35000,1,true);
            window.sample(40000,reset,true);window.sample(45000,2,true);
            window.sample(80000,3,true);
            check(!window.claim(),"Rewound or unknown position renewed live-edge recovery");
            window.sample(105000,4,true);
            check(window.claim(),"Fresh playback after a rewind did not recover");
        }
    }
    void policy()throws Exception{
        longSessionRecovery();
        duplicateFallbacks(base);
        phase="bounded recovery policy";
        liveWindowRecovery();
        check(VelaPlaybackPolicy.capHeight(2160,true)==720&&VelaPlaybackPolicy.capHeight(720,false)==720
            &&VelaPlaybackPolicy.capHeight(1080,false)==1080&&VelaPlaybackPolicy.capHeight(2160,false)==2160,
            "The player ignored the native screen or low RAM");
        LiveTvData.Channel uhd=new LiveTvData.Channel("uhd","Arena 4K","Sport","",Arrays.asList(base+"/uhd.ts"));
        LiveTvData.Channel hd=new LiveTvData.Channel("hd","Arena HD","Sport","",Arrays.asList(base+"/hd.ts"));
        LiveTvData.Channel fhd=new LiveTvData.Channel("fhd","Arena FHD","Sport","",Arrays.asList(base+"/fhd.ts"));
        uhd.variants=Arrays.asList(uhd,hd,fhd);
        check(new TvSignalFallback(uhd,1080).next(v->v.streams).channel==fhd,"Failed to choose 1080p");
        check(new TvSignalFallback(uhd,720).next(v->v.streams).channel==hd,"Failed to choose 720p");
        check(new TvSignalFallback(uhd).next(v->v.streams).channel==uhd,"Manual quality overridden");
        JSONObject backupHint=new JSONObject().put("backup","test").put("backupAt",1000);
        check(new VelaPlaybackPolicy.Choice(backupHint,999).backup.isEmpty()
            &&!new VelaPlaybackPolicy.Choice(backupHint,600999).backup.isEmpty()
            &&new VelaPlaybackPolicy.Choice(backupHint,601000).backup.isEmpty(),"Backup must expire after ten minutes");
        TvSignalFallback capped=new TvSignalFallback(uhd,720);
        capped.preferRecent(VelaPlaybackPolicy.variantKey(fhd),720);
        check(capped.next(v->v.streams).channel==hd,"Recent backup bypassed display limit");
        LiveTvData.Channel same=new LiveTvData.Channel("variants","Sports","Test","",Arrays.asList(base+"/a.ts",base+"/b.ts"));
        TvSignalFallback pool=new TvSignalFallback(same);
        pool.next(v->v.streams);
        TvSignalFallback.Signal secondChoice=pool.next(v->v.streams);
        check(!pool.hasAlternative(false),"Retry loop before stable playback");
        pool.renew(secondChoice);
        check(pool.hasAlternative(false)&&pool.next(v->v.streams).url.endsWith("/a.ts")&&pool.next(v->v.streams)==null,
            "Stable playback must renew alternatives once and exclude the active URL");
        TvSignalFallback multi=new TvSignalFallback(uhd);
        multi.next(v->v.streams);
        TvSignalFallback.Signal other=multi.next(v->v.streams);
        multi.renew(other);
        check(!multi.hasAlternative(true)&&multi.next(v->v.streams,true)==null,"Renewal ignored access restrictions");
        TvSignalFallback.Picture picture=new TvSignalFallback.Picture();
        check(!picture.frozen(0,125,0,true)&&!picture.frozen(5000,125,5000,true)
            &&picture.frozen(10000,125,10000,true),"Playing clock masked frozen video");
        check(!picture.frozen(25000,125,22000,false)&&!picture.frozen(30000,125,22000,true)
            &&!picture.frozen(43000,150,29000,true)&&!picture.frozen(60000,-1,46000,true),
            "False freeze on pause, resumed picture or radio");
        check("hls".equals(VelaPlaybackPolicy.format(base+"/go?token=x&FORMAT=HLS")),"Explicit HLS format");
        check("ts".equals(VelaPlaybackPolicy.format(base+"/go.ts?output=hls")),"URL path takes priority");
        check(VelaPlaybackPolicy.format(base+"/go?token=output=m3u8").isEmpty(),"Opaque token misread as MIME hint");
        TvSignalFallback.Progress monitor=new TvSignalFallback.Progress();
        monitor.reset(0,5);
        check(monitor.nextCheck(5000,8000)==3000&&!monitor.stalled(7999,5,false,8000)
            &&monitor.stalled(8000,5,false,8000),"Watchdog rounded up or fired early");
        check(!monitor.stalled(20000,5,true,8000)&&!monitor.stalled(27999,5,false,8000),"Watchdog interrupted pause");
        VelaPlaybackRecovery stalled=new VelaPlaybackRecovery();
        stalled.start("first",1,1000);
        check(stalled.failed(VelaPlaybackRecovery.Failure.STALLED,1,true,true)==VelaPlaybackRecovery.Action.NEXT_SIGNAL,
            "Frozen signal reopened despite another option");
        for(int p=0;p<3;p++)for(boolean light:new boolean[]{false,true}){VelaPlaybackPolicy.Buffer b=new VelaPlaybackPolicy.Buffer(p,light);check(b.bytes<=(light?4:8)*1024*1024&&b.startMs<=b.minMs&&b.rebufferMs<=b.minMs&&b.minMs<=b.maxMs,"Buffer profile escaped its bounds");}
        VelaPlaybackRecovery r=new VelaPlaybackRecovery();check(r.start("a",1,0),"Initial start refused");check(r.failed(VelaPlaybackRecovery.Failure.NETWORK,1,true)==VelaPlaybackRecovery.Action.RETRY,"Network fault changed decoder immediately");r.start("a",1,1000);check(r.failed(VelaPlaybackRecovery.Failure.NETWORK,1,true)==VelaPlaybackRecovery.Action.NEXT_SIGNAL,"Network retries are unbounded");
        r=new VelaPlaybackRecovery();r.start("a",1,0);check(r.failed(VelaPlaybackRecovery.Failure.DECODER,1,true)==VelaPlaybackRecovery.Action.OTHER_ENGINE,"Codec failure did not offer compatibility");r.start("a",2,1);check(r.failed(VelaPlaybackRecovery.Failure.DECODER,2,true)==VelaPlaybackRecovery.Action.NEXT_SIGNAL,"Codec fallback loops");
        r=new VelaPlaybackRecovery();r.start("a",1,0);r.failed(VelaPlaybackRecovery.Failure.ACCESS,1,true);check(r.sameVariantOnly(),"Denied access would probe other channel qualities");check(!r.start("b",1,90000),"Recovery time budget escaped");r.stable(1);check(r.start("b",1,90001),"A later interruption cannot recover after stable playback");
        r=new VelaPlaybackRecovery();r.start("a",1,0);r.playing(1000,1);
        r.progress(1,9000,200,false);
        check(r.starts()==1&&r.failed(VelaPlaybackRecovery.Failure.ENDED,1,true)==VelaPlaybackRecovery.Action.NEXT_SIGNAL,"Short clip renewed retries");
        r.progress(1,150000,200,true);
        check(r.start("b",1,151000),"A user pause expired the retry budget");
        r.playing(152000,1000);r.progress(1,212000,2000,false);
        check(r.starts()==0,"Healthy playback did not renew the retry budget");
        r=new VelaPlaybackRecovery();for(int i=0;i<10;i++)check(r.start("a"+i,1,i),"Early attempt budget");check(!r.start("overflow",1,11),"Attempt budget escaped");
    }
    void m3u()throws Exception{
        phase="M3U headers and encrypted catalogue";String source="m3u:"+LiveTvData.hash(base+"/owned.m3u");
        String list="#EXTM3U\n#EXTINF:-1 tvg-id=\"guarded\",Guarded FHD\n#EXTVLCOPT:http-user-agent=Vela-Stream-Fixture\n#EXTVLCOPT:http-referrer=https://vela-fixture.invalid/watch\n"+base+"/protected/master.m3u8\n#EXTINF:-1 tvg-id=\"guarded\",Guarded FHD\n"+base+"/protected2/live.m3u8|User-Agent=Vela-Stream-Fixture-2&Referer=https%3A%2F%2Fvela-fixture.invalid%2Fwatch\n#EXTINF:-1 tvg-id=\"plain\",Plain\n"+base+"/plain.ts\n#EXTINF:-1 tvg-id=\"kodi\",Passive HLS\n#KODIPROP:inputstream=inputstream.adaptive\n#KODIPROP:inputstream.adaptive.manifest_type=hls\n#KODIPROP:inputstream.adaptive.stream_headers=User-Agent=Vela-Stream-Fixture&Referer=https%3A%2F%2Fvela-fixture.invalid%2Fwatch\n"+base+"/protected/live.m3u8\n#EXTINF:-1,Unsupported DRM\n#KODIPROP:inputstream.adaptive.license_type=unsupported\n"+base+"/never.m3u8\n";
        TvCatalogCache cache=new TvCatalogCache(context);try(TvCatalogCache.Writer writer=cache.writer(source)){M3uClient.parse(new StringReader(list),true,writer);writer.commit("{}");}
        TvCatalogCache.Page page=cache.page(source,null,"",null,0);check(page.total==3,"Header support dropped ordinary channels or accepted executable/DRM options");
        LiveTvData.Channel protectedChannel=null;for(LiveTvData.Channel c:page.channels)if(c.id.equals("guarded"))protectedChannel=c;
        check(protectedChannel!=null&&protectedChannel.streams.size()==2,"Same-channel alternatives did not merge");
        check("Vela-Stream-Fixture".equals(VelaStreamHeaders.forSignal(protectedChannel,protectedChannel.streams.get(0)).get("User-Agent")),"VLC header not retained");check("Vela-Stream-Fixture-2".equals(VelaStreamHeaders.forSignal(protectedChannel,protectedChannel.streams.get(1)).get("User-Agent")),"Per-URL headers crossed alternatives");
        for(LiveTvData.Channel c:page.channels)if(c.id.equals("plain"))check(c.requestHeaders.isEmpty(),"M3U headers leaked into the next entry");
        Map<String,String> invalid=new HashMap<>();invalid.put("User-Agent","Bad\r\nInjected: value");invalid.put("Authorization","not-allowed");invalid.put("Referer","file:///not-allowed");check(VelaStreamHeaders.clean(invalid).isEmpty(),"Unsafe header accepted");
        new M3uClient(context).configure(base+"/owned.m3u","",true);VelaPlaybackPanel.prefs(context).edit().putInt("engine",VelaPlaybackPolicy.AUTO).commit();
        tune(protectedChannel);long at=SystemClock.elapsedRealtime();decoded();check(player.dvr!=null,"Automatic HLS did not use Media3");result.putLong("protected_hls_first_frame_ms",SystemClock.elapsedRealtime()-at);check(metrics().getJSONObject("denied").length()==0,"Headers were lost on the master, media playlist or segment");stop();
        phase="headers through local pause";VelaPlaybackPanel.prefs(context).edit().putBoolean("timeshift",true).commit();tune(protectedChannel);decoded();check(field(player,"buffer")!=null,"Local pause did not preserve the source headers");check(metrics().getJSONObject("denied").length()==0,"Disk-ring fetch lost headers");stop();
        phase="local pause after returning to the channel";
        ui(player::resume);decoded();
        check(field(player,"buffer")!=null&&player.dvr!=null,"Returning from the background lost local pause on the same working HLS signal");
        phase="local pause transport buttons";
        Object ring=field(player,"buffer");
        synchronized(ring){
            Map<?,?> parts=(Map<?,?>)field(ring,"parts");
            check(!parts.isEmpty(),"Empty disk ring");
            for(Object part:parts.values())check(field(part,"url")==null,"Upstream segment URL retained after download");
        }
        // Force the ordering where Media3 renders before STATE_READY on a fresh tune.
        Field readyFlag=LiveTvPlayer.class.getDeclaredField("prepared");
        readyFlag.setAccessible(true);
        check(onPlayerThread(()->{
            boolean before=readyFlag.getBoolean(player);
            readyFlag.setBoolean(player,false);
            try{return player.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PAUSE));}
            finally{readyFlag.setBoolean(player,before);}
        }),"Pause ignored between first frame and ready");
        check((Boolean)field(player,"paused"),"First frame pause failed");
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
        check((Boolean)field(player,"paused"),"Dedicated pause restarted the stream");
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        check(!(Boolean)field(player,"paused"),"Dedicated play paused the stream");
        await(()->onPlayerThread(()->player.dvr.seekable()));
        int seeks=player.dvr.seeks;
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_REWIND);
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
        await(()->onPlayerThread(()->player.dvr.seeks>=seeks+2&&player.dvr.playing()));
        check(!(Boolean)field(player,"paused"),"Live shortcut did not resume");
        stop();
        phase="provider limit with local pause";
        tune(channel("local-quota","/local-quota.m3u8"));
        await(()->player.player==null&&player.dvr==null&&field(player,"lastFailure")==VelaPlaybackRecovery.Failure.BUSY);
        Thread.sleep(1100);
        check(metrics().getJSONObject("hits").optInt("/local-quota.m3u8")==1,"Local pause bypassed provider cooldown");
        stop();
        captionPresentation();
        subtitleChoices();
        phase="explicit system fallback from local pause";
        VelaPlaybackPanel.prefs(context).edit().putInt("engine",VelaPlaybackPolicy.SYSTEM).commit();
        tune(channel("local-pause-fallback","/short.m3u8"));decoded();
        check(field(player,"buffer")!=null&&player.dvr!=null,"Local pause did not start with its required Media3 engine");
        // The four-second fixture ends during a live tune, triggering direct recovery on the same URL.
        await(()->field(player,"buffer")==null&&(player.player!=null||player.dvr!=null));
        check(player.player!=null&&player.dvr==null,"Direct recovery ignored the explicit System player preference");
        stop();VelaPlaybackPanel.prefs(context).edit().putBoolean("timeshift",false).commit();
        phase="explicit system compatibility";VelaPlaybackPanel.prefs(context).edit().putInt("engine",VelaPlaybackPolicy.SYSTEM).commit();tune(channel("system","/plain.ts"));decoded();check(player.player!=null&&player.dvr==null,"Explicit compatibility mode opened Media3");stop();
        VelaPlaybackPanel.prefs(context).edit().putInt("engine",VelaPlaybackPolicy.AUTO).commit();
    }
    VelaPlaybackPanel.Item subtitle(String title){
        List<VelaPlaybackPanel.Item> items=new ArrayList<>();
        ui(()->{if(player.dvr!=null)player.dvr.items(items);});
        for(VelaPlaybackPanel.Item item:items)
            if(item.group==VelaPlaybackPanel.Group.SUBTITLES&&item.title.equals(title))return item;
        return null;
    }
    void awaitSubtitle(String title)throws Exception{
        await(()->{VelaPlaybackPanel.Item item=subtitle(title);return item!=null&&item.selected;});
    }
    void subtitleChoices()throws Exception{
        phase="selecting a second Spanish HLS rendition with local pause enabled";
        LiveTvData.Channel original=channel("subtitled","/subtitled/master.m3u8");
        LiveTvData.Channel reversed=channel("subtitled","/subtitled/reversed.m3u8");
        tune(original);decoded();
        VelaPlaybackPanel.Item sdh=subtitle("Vela SDH");
        check(sdh!=null&&subtitle("Vela captions")!=null,"The provider's Spanish subtitle choices disappeared");
        ui(sdh.action);awaitSubtitle("Vela SDH");
        await(()->metrics().getJSONObject("hits").optInt("/subtitled/sdh.vtt")>0);
        phase="restoring the same rendition from a reordered HLS master";
        tune(reversed);decoded();awaitSubtitle("Vela SDH");
        phase="restoring the second rendition instead of the first Spanish track";
        tune(original);decoded();awaitSubtitle("Vela SDH");
        String off=L10n.text("Off");
        ui(subtitle(off).action);awaitSubtitle(off);
        tune(reversed);decoded();awaitSubtitle(off);stop();
    }
    VelaPlaybackPanel.Item audio(String title){
        List<VelaPlaybackPanel.Item> items=new ArrayList<>();
        ui(()->{if(player.dvr!=null)player.dvr.items(items);});
        for(VelaPlaybackPanel.Item item:items)
            if(item.group==VelaPlaybackPanel.Group.AUDIO&&item.title.equals(title))return item;
        return null;
    }
    String systemAudio(){
        String[] language={""};
        ui(()->{
            android.media.MediaPlayer p=player.player;
            if(p==null)return;
            int index=p.getSelectedTrack(android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO);
            if(index>=0)language[0]=p.getTrackInfo()[index].getLanguage();
        });
        return language[0];
    }
    void audioChoices()throws Exception{
        phase="restoring a Media3 audio choice in the system player";
        LiveTvData.Channel channel=channel("two-audio","/audio.mp4");
        SharedPreferences prefs=VelaPlaybackPanel.prefs(context);
        String key=VelaPlaybackPanel.key(channel.name,"audio");
        prefs.edit().putInt("engine",VelaPlaybackPolicy.MEDIA3).putString(key,"lang:en").commit();
        tune(channel);decoded();
        String english=Locale.forLanguageTag("en").getDisplayName(Ui.locale());
        await(()->{VelaPlaybackPanel.Item item=audio(english);return item!=null&&item.selected;});
        String spanish=Locale.forLanguageTag("es").getDisplayName(Ui.locale());
        VelaPlaybackPanel.Item second=audio(spanish);
        check(second!=null&&!second.selected,"Expected the saved English track and an alternate Spanish track");
        ui(second.action);
        await(()->{VelaPlaybackPanel.Item item=audio(spanish);return item!=null&&item.selected;});
        phase="same-name IPTV channels keep independent audio in the system player";
        prefs.edit().putInt("engine",VelaPlaybackPolicy.SYSTEM).commit();
        tune(channel("second-two-audio","/audio.mp4"));decoded();
        await(()->Arrays.asList("en","eng").contains(systemAudio()));
        LiveTvData.Channel renamed=new LiveTvData.Channel(channel.id,"Updated name",channel.group,channel.logo,channel.streams);
        tune(renamed);decoded();
        await(()->Arrays.asList("es","spa").contains(systemAudio()));
        phase="restoring legacy three-letter Spanish in Media3";
        prefs.edit().putInt("engine",VelaPlaybackPolicy.MEDIA3).putString(key,"lang:spa").commit();
        tune(channel("import-three-letter","/audio.mp4"));decoded();
        await(()->{VelaPlaybackPanel.Item item=audio(spanish);return item!=null&&item.selected;});
        stop();prefs.edit().remove(key).putInt("engine",VelaPlaybackPolicy.AUTO).commit();
    }
    void networkReturn()throws Exception{
        phase="connection return, cancellation and timeout";
        class Fake implements VelaNetworkReturn.Link{
            boolean online;
            android.net.ConnectivityManager.NetworkCallback listener;
            int resumes,expired,removed;
            public boolean connected(){return online;}
            public void listen(android.net.ConnectivityManager.NetworkCallback callback,Handler main){listener=callback;}
            public void remove(android.net.ConnectivityManager.NetworkCallback callback){check(listener==callback,"Wrong link listener");removed++;}
        }
        Fake link=new Fake();
        VelaNetworkReturn wait=new VelaNetworkReturn(link,new Handler(Looper.getMainLooper()),()->link.resumes++,()->link.expired++);
        Runnable deadline=(Runnable)field(wait,"deadline");
        ui(()->{
            link.online=true;
            check(!wait.start()&&link.listener==null,"Wait while online");
            link.online=false;
            check(wait.start()&&!wait.start(),"Duplicate network listener");
            link.listener.onAvailable(null);
            wait.cancel();
            link.listener.onAvailable(null);
            deadline.run();
            check(link.removed==1&&link.resumes+link.expired==0,"Callback after exit");
            check(wait.start(),"Timeout listener");
            deadline.run();deadline.run();
            check(link.removed==2&&link.expired==1,"Deadline did not release listener");
            check(wait.start(),"Reconnect listener");
            link.online=true;
            link.listener.onAvailable(null);link.listener.onAvailable(null);
        });
        Thread.sleep(950);waitForIdleSync();
        check(link.resumes==1&&link.removed==3,"Repeated or lost reconnect");
        VelaPlaybackRecovery r=new VelaPlaybackRecovery();
        r.start("test",1,0);
        check(!r.canWaitForLink(VelaPlaybackRecovery.Failure.ACCESS)&&r.canWaitForLink(VelaPlaybackRecovery.Failure.NETWORK),"Network classification");
        r.linkReturned(50000);
        check(r.start("test",1,100000)&&!r.canWaitForLink(VelaPlaybackRecovery.Failure.NETWORK),"Offline time consumed budget or repeated wait");
        r.stable(1);
        check(r.canWaitForLink(VelaPlaybackRecovery.Failure.STALLED),"Wait not renewed after stable reception");
    }
    void providerLimits()throws Exception{
        phase="short provider delay";
        tune(channel("brief","/brief.m3u8"));decoded();
        // A live playlist can refresh again before the first frame. Measure the first retry at the server.
        long elapsed=metrics().getLong("brief_delay_ms");
        check(elapsed>=980,"Provider delay ignored: "+elapsed);
        result.putLong("provider_backoff_ms",elapsed);stop();
        phase="provider rate limit";
        tune(new LiveTvData.Channel("quota","Quota FHD","Fixture","",Arrays.asList(base+"/quota.m3u8",base+"/quota-alt.m3u8")));
        await(()->player.player==null&&player.dvr==null&&field(player,"lastFailure")==VelaPlaybackRecovery.Failure.BUSY);
        Thread.sleep(1250);
        JSONObject hits=metrics().getJSONObject("hits");
        check(hits.optInt("/quota.m3u8")==1&&hits.optInt("/quota-alt.m3u8")==0,"Rate limit caused requests to other signals");
        stop();
    }
    void xtream()throws Exception{
        phase="Xtream format recovery";XtreamClient client=new XtreamClient(context);XtreamClient.Account account=client.login(base,"demo","fixture",true);client.save(account);
        LiveTvData.Channel c=new LiveTvData.Channel("format-fixture","Fixture FHD","Fixture",base+"/logo.png",Collections.emptyList(),"101",account.id);
        int before=metrics().getJSONObject("hits").optInt("/live/demo/fixture/101.m3u8");tune(c);decoded();check(((TvSignalFallback.Signal)field(player,"signal")).url.endsWith(".ts"),"Missing HLS did not fall back to TS");
        await(()->VelaWorkspace.prefs(context,"vela-playback-hints").getString("items","{}").contains("\"ts\""));stop();
        phase="remember successful format";int tried=metrics().getJSONObject("hits").optInt("/live/demo/fixture/101.m3u8");check(tried==before+1,"Missing HLS retried unnecessarily");tune(c);decoded();check(metrics().getJSONObject("hits").optInt("/live/demo/fixture/101.m3u8")==tried,"Learned TS still retried failed HLS");stop();
        phase="access refusal stays bounded";LiveTvData.Channel denied=new LiveTvData.Channel("denied","Denied FHD","Fixture",base+"/logo.png",Collections.emptyList(),"401",account.id);tune(denied);await(()->player.player==null&&player.dvr==null&&((TvSignalFallback)field(player,"signals")).attempts()==2&&((android.widget.TextView)field(player,"message")).getText().toString().equals(L10n.text("The source refused access. Check the source settings.")));check(((android.widget.TextView)field(player,"message")).getText().toString().equals(L10n.text("The source refused access. Check the source settings.")),"Denied source did not explain access failure");stop();
        phase="transient network recovery";tune(channel("transient","/transient.m3u8"));decoded();check(metrics().getJSONObject("hits").optInt("/transient.m3u8")>=2,"Temporary server failure was not retried");stop();
    }
    void hints()throws Exception{
        phase="hint limits and portable preferences";for(int i=0;i<40;i++)VelaPlaybackPolicy.success(context,channel("bounded-"+i,"/plain.ts"),base+"/plain.ts?fixture="+i,VelaPlaybackPolicy.MEDIA3);
        String raw=VelaWorkspace.prefs(context,"vela-playback-hints").getString("items","");check(new JSONObject(raw).length()==32&&raw.length()<=16384&&!raw.contains(base)&&!raw.contains("fixture="),"Playback learning retained a catalogue, URL or secret");
        VelaPlaybackPanel.prefs(context).edit().putInt("engine",1).putInt("buffer",2).commit();JSONObject portable=VelaWorkspace.snapshot(context);check(portable.getJSONObject("settings").getJSONObject("vela-playback").getInt("buffer")==2&&!portable.toString().contains("vela-playback-hints")&&!portable.toString().contains(base),"Backup omitted choices or included connection data");
        JSONObject malformed=new JSONObject(portable.toString());malformed.getJSONObject("settings").getJSONObject("vela-playback").put("engine",true);boolean refused=false;try{VelaWorkspace.apply(context,malformed,true);}catch(IOException expected){refused=true;}check(refused,"Invalid playback setting type accepted");
        String other=VelaWorkspace.create(context,"Other playback");VelaWorkspace.select(context,other);check(VelaPlaybackPolicy.engine(context)==0&&VelaPlaybackPolicy.profile(context)==1&&VelaWorkspace.prefs(context,"vela-playback-hints").getString("items","").isEmpty(),"Playback choices or hints crossed profiles");VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);this.args=args;start();}
    @Override public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor file=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(file)){check(in.read()=='1',"Owned emulator required");}
        base=args.getString("fixture","");URI uri=new URI(base);if(uri.getQuery()!=null)base=base.substring(0,base.indexOf('?'));check("http".equals(uri.getScheme())&&"127.0.0.1".equals(uri.getHost())&&uri.getPort()>0&&uri.getRawPath().isEmpty(),"Owned loopback fixture required");
        check(!new XtreamClient(context).connected()&&!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"Personal accounts are not allowed");previous=VelaWorkspace.active(context);mode=VelaEdition.prefs(context).getString("mode","");VelaEdition.select(context,"full");profile=VelaWorkspace.create(context,"Playback fixture");VelaWorkspace.select(context,profile);Personalization.prepare(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();new XmlTvGuide(context).configure("");Ui.init(context);VelaFrameRate.mode(context,0);VelaPlaybackPanel.prefs(context).edit().putInt("buffer",0).commit();policy();
        activity=startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));ui(()->{player=new LiveTvPlayer(activity,new LiveTvPlayer.Actions(){public void back(){}public void zap(int d){}public void channels(int p){drawerPage=p;}public void choose(LiveTvData.Channel c){}});activity.setContentView(player);});
        if("memory".equals(uri.getQuery())){
            memoryPressure();
            result.putString("result","PASS idle and pressure trim, live sample retained");
        }else if("sports".equals(uri.getQuery())){
            sports();
            result.putString("result","PASS 50/60 fps, five channel changes and player PSS");
        }else{
        boolean focused="stability".equals(uri.getQuery());
        stability();
        if(focused)result.putString("result","PASS cached guide, backup memory and live fallback");
        else{networkReturn();providerLimits();bitmapPresentation();m3u();audioChoices();xtream();hints();result.putString("result","PASS live-edge recovery budget, transport keys, provider limits with and without local pause, protected HLS master/media/segments, visible PGS pixels in Fit, Crop and Stretch, timed bitmap clearing, styled WebVTT, disk-ring headers, explicit system TS, visible timed subtitles across playback controls and retunes, reordered same-language subtitles, independent channels, cross-engine and legacy audio choices, single-engine lifecycle, Xtream HLS-to-TS learning, bounded access/network recovery, buffer policy, per-signal headers, profile isolation and credential-free portable choices. Synthetic loopback media only.");}}
    }catch(Throwable failure){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(failure));}finally{try{if(player!=null)ui(player::pause);if(profile!=null)new XtreamClient(context).disconnect();if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(mode!=null){if(mode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,mode);}}catch(Exception ignored){}}
        finish(result.containsKey("error")?1:-1,result);
    }

    <T> T onPlayerThread(java.util.concurrent.Callable<T> action)throws Exception{
        FutureTask<T> task=new FutureTask<>(action);
        runOnMainSync(task);
        return task.get();
    }
    static boolean green(int pixel){
        return Color.green(pixel)>205&&Color.red(pixel)<45&&Color.blue(pixel)<45;
    }
    void pauseOnBitmap(boolean visible)throws Exception{
        // The fixture alternates three seconds of PGS and three seconds of clear video.
        await(()->onPlayerThread(()->{
            long phaseMs=player.dvr.position()%6000;
            long start=visible?0:3000;
            if(phaseMs<start+650||phaseMs>start+2350)return false;
            return player.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        }));
        check((Boolean)field(player,"paused"),"Could not hold the decoded PGS display set");
        pressPlayerKey(KeyEvent.KEYCODE_BACK);
    }
    Rect screenRect(View view)throws Exception{
        return onPlayerThread(()->{
            int[] xy=new int[2];view.getLocationOnScreen(xy);
            return new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());
        });
    }
    Rect greenPixels(Rect viewport){
        Bitmap capture=getUiAutomation().takeScreenshot();
        check(capture!=null,"No display capture");
        if(capture.getConfig()==Bitmap.Config.HARDWARE){
            Bitmap software=capture.copy(Bitmap.Config.ARGB_8888,false);capture.recycle();capture=software;
        }
        try{
            Rect found=new Rect();
            int[] row=new int[viewport.width()];
            // Skip the top status badge while checking the whole image width for displaced pixels.
            for(int y=viewport.top+viewport.height()/4;y<viewport.bottom;y+=2){
                capture.getPixels(row,0,row.length,viewport.left,y,row.length,1);
                for(int x=0;x<row.length;x+=2)if(green(row[x]))found.union(viewport.left+x,y,viewport.left+x+1,y+1);
            }
            return found;
        }finally{capture.recycle();}
    }
    static boolean near(Rect actual,Rect expected){
        return Math.abs(actual.left-expected.left)<=3&&Math.abs(actual.right-expected.right)<=3
                &&Math.abs(actual.top-expected.top)<=3&&Math.abs(actual.bottom-expected.bottom)<=3;
    }
    void expectBitmap(Rect viewport,Rect expected){
        long until=SystemClock.elapsedRealtime()+2500;
        Rect actual;
        do{
            actual=greenPixels(viewport);
            if(near(actual,expected))return;
            SystemClock.sleep(80);
        }while(SystemClock.elapsedRealtime()<until);
        throw new AssertionError("Displayed green PGS bounds "+actual+"; expected "+expected);
    }
    Rect expectedVideo(Rect viewport,int mode){
        if(mode==2)return new Rect(viewport);
        float scale=mode==1?Math.max(viewport.width()/4f,viewport.height()/3f):Math.min(viewport.width()/4f,viewport.height()/3f);
        int w=Math.round(4*scale),h=Math.round(3*scale);
        int x=viewport.left+(viewport.width()-w)/2,y=viewport.top+(viewport.height()-h)/2;
        return new Rect(x,y,x+w,y+h);
    }
    void checkBitmapLayout(Rect viewport,int mode)throws Exception{
        Rect video=expectedVideo(viewport,mode);
        Rect expected=new Rect(video.left+Math.round(video.width()*.10f),video.top+Math.round(video.height()*.60f),
                video.left+Math.round(video.width()*.30f),video.top+Math.round(video.height()*.80f));
        expectBitmap(viewport,expected);
        Rect surface=screenRect(player.video);
        check(near(surface,video),"Video surface "+surface+" failed DAR 4:3 in "+mode+", expected "+video);
    }
    void bitmapPresentation()throws Exception{
        phase="selecting the PGS stream in the Matroska recording";
        SharedPreferences prefs=VelaPlaybackPanel.prefs(context);
        int engine=prefs.getInt("engine",VelaPlaybackPolicy.AUTO);
        prefs.edit().putInt("engine",VelaPlaybackPolicy.MEDIA3).commit();
        LiveTvData.Channel channel=channel("anamorphic-pgs","/bitmap.mkv");
        long end=System.currentTimeMillis()/1000-60;
        ui(()->{player.selectReplay(channel,new LiveTvData.Programme(end-33,end,"PGS fixture"),base+"/bitmap.mkv");player.resume();});
        decoded();
        await(()->subtitle("Green PGS")!=null);
        ui(subtitle("Green PGS").action);awaitSubtitle("Green PGS");
        phase="holding the PGS presentation at its authored time";
        pauseOnBitmap(true);
        Rect viewport=screenRect(player);
        check(Math.abs(viewport.width()/(float)viewport.height()-4f/3)>.08f,"The TV must have a different aspect ratio from the fixture");
        phase="displaying decoded PGS pixels over fitted anamorphic video";
        checkBitmapLayout(viewport,0);
        Method items=LiveTvPlayer.class.getDeclaredMethod("playbackItems");items.setAccessible(true);
        String[] modes={"Original · Fit","Fill · Crop","Stretch"};
        for(int mode=1;mode<=2;mode++){
            String label=L10n.text(modes[mode]);
            phase="displaying the paused PGS bitmap in "+label;
            onPlayerThread(()->{
                for(Object entry:(List<?>)items.invoke(player)){
                    VelaPlaybackPanel.Item item=(VelaPlaybackPanel.Item)entry;
                    if(item.group==VelaPlaybackPanel.Group.PICTURE&&item.title.equals(label)){item.action.run();return true;}
                }
                throw new AssertionError("Missing picture option "+label);
            });
            checkBitmapLayout(viewport,mode);
        }
        phase="clearing a displayed PGS bitmap at the authored gap";
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);pauseOnBitmap(false);
        expectBitmap(viewport,new Rect());
        phase="disabling a displayed PGS track on pause";
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);pauseOnBitmap(true);
        checkBitmapLayout(viewport,2);
        ui(subtitle(L10n.text("Off")).action);awaitSubtitle(L10n.text("Off"));
        expectBitmap(viewport,new Rect());
        stop();prefs.edit().putInt("engine",engine).commit();
    }

    boolean captionOnScreen(String expected)throws Exception{
        android.widget.TextView view=(android.widget.TextView)field(player,"captions");
        if(view==null)return expected.isEmpty();
        boolean[] matches={false};
        runOnMainSync(()->{
            boolean shown=view.isShown()&&view.getGlobalVisibleRect(new android.graphics.Rect())&&view.getLayout()!=null;
            matches[0]=expected.contentEquals(view.getText())&&(expected.isEmpty()?!shown:shown);
        });
        return matches[0];
    }
    boolean hasItalicCaption()throws Exception{
        return onPlayerThread(()->{
            CharSequence text=((android.widget.TextView)field(player,"captions")).getText();
            if(!(text instanceof android.text.Spanned)||!"Vela captions".contentEquals(text))return false;
            android.text.Spanned spans=(android.text.Spanned)text;
            for(android.text.style.StyleSpan style:spans.getSpans(5,text.length(),android.text.style.StyleSpan.class)){
                if((style.getStyle()&android.graphics.Typeface.ITALIC)!=0&&spans.getSpanStart(style)==5&&spans.getSpanEnd(style)==13)return true;
            }
            return false;
        });
    }
    void pressPlayerKey(int code){
        ui(()->{player.key(new KeyEvent(KeyEvent.ACTION_DOWN,code));player.key(new KeyEvent(KeyEvent.ACTION_UP,code));});
    }
    void checkCaptionLayer(String overlayField)throws Exception{
        View caption=(View)field(player,"captions");
        View overlay=(View)field(player,overlayField);
        check(overlay!=null,"Playback overlay did not open: "+overlayField);
        boolean[] covered={false};
        runOnMainSync(()->{
            View layer=overlay;
            while(layer.getParent() instanceof View&&layer.getParent()!=player)layer=(View)layer.getParent();
            int captionIndex=player.indexOfChild(caption);
            covered[0]=overlay.isShown()&&captionIndex>=0&&captionIndex<player.indexOfChild(layer);
        });
        check(covered[0],"Subtitle drawn over "+overlayField);
    }
    void captionPresentation()throws Exception{
        phase="rendering the first HLS subtitle while playback options are open";
        LiveTvData.Channel original=channel("caption-presentation","/subtitled/master.m3u8");
        String key=VelaPlaybackPanel.key(original.name,"sub");
        SharedPreferences prefs=VelaPlaybackPanel.prefs(context);
        String previousChoice=prefs.getString(key,null);
        prefs.edit().putString(key,"off").commit();
        tune(original);decoded();awaitSubtitle(L10n.text("Off"));
        pressPlayerKey(KeyEvent.KEYCODE_MENU);
        ui(subtitle("Vela SDH").action);awaitSubtitle("Vela SDH");
        await(()->field(player,"captions")!=null);
        checkCaptionLayer("controls");
        pressPlayerKey(KeyEvent.KEYCODE_MENU);
        await(()->captionOnScreen("Accessible captions"));
        phase="rendering the alternate HLS subtitle and its scheduled gap";
        ui(subtitle("Vela captions").action);awaitSubtitle("Vela captions");
        await(()->captionOnScreen("Vela captions"));
        await(this::hasItalicCaption);
        await(()->captionOnScreen(""));
        await(()->captionOnScreen("Vela captions"));
        pressPlayerKey(KeyEvent.KEYCODE_DPAD_RIGHT);
        checkCaptionLayer("quickDrawer");
        pressPlayerKey(KeyEvent.KEYCODE_BACK);
        await(()->captionOnScreen("Vela captions"));
        phase="clearing HLS subtitles when disabled, suspended or tuned away";
        ui(subtitle(L10n.text("Off")).action);awaitSubtitle(L10n.text("Off"));
        await(()->captionOnScreen(""));
        ui(subtitle("Vela SDH").action);await(()->captionOnScreen("Accessible captions"));
        stop();check(captionOnScreen(""),"Background playback retained a subtitle");
        ui(player::resume);decoded();await(()->captionOnScreen("Accessible captions"));
        ui(()->player.select(channel("no-captions","/live.m3u8")));
        check(captionOnScreen(""),"Channel change retained a subtitle");
        decoded();check(captionOnScreen(""),"Previous channel repainted a subtitle");
        phase="disabling a subtitle on a paused HLS recording";
        long end=System.currentTimeMillis()/1000-60;
        LiveTvData.Programme recording=new LiveTvData.Programme(end-24,end,"Recorded fixture");
        ui(()->player.selectReplay(original,recording,base+"/subtitled/replay/master.m3u8"));
        decoded();await(()->captionOnScreen("Accessible captions"));
        android.widget.TextView cue=(android.widget.TextView)field(player,"captions");
        boolean[] held={false};
        await(()->{
            ui(()->{
                if(cue.isShown()&&"Accessible captions".contentEquals(cue.getText()))
                    held[0]=player.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            });
            return held[0];
        });
        check((Boolean)field(player,"paused")&&captionOnScreen("Accessible captions"),"Pausing lost the active cue");
        ui(subtitle(L10n.text("Off")).action);awaitSubtitle(L10n.text("Off"));
        await(()->captionOnScreen(""));
        pressPlayerKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        check(!(Boolean)field(player,"paused")&&captionOnScreen(""),"Resuming repainted a disabled subtitle");stop();
        prefs.edit().putString(key,previousChoice).commit();
    }
}
