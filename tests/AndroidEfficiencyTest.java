package tv.vela.launcher;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.*;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Owned-emulator regressions with synthetic artwork. No account or network is used. */
public final class AndroidEfficiencyTest extends Instrumentation {
    private Context context;
    private boolean baseline;
    private final Bundle result=new Bundle();
    private final List<CinemaImages> loaders=new ArrayList<>();
    private final CountDownLatch entered=new CountDownLatch(2),release=new CountDownLatch(1);
    private final CountDownLatch concurrent=new CountDownLatch(2);
    private final Map<String,AtomicInteger> calls=new ConcurrentHashMap<>();
    private byte[] poster,panorama,alpha;
    private String phase="setup";
    interface Condition {boolean ready()throws Exception;}
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static Object field(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    void await(Condition condition)throws Exception{long end=SystemClock.elapsedRealtime()+12000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(condition.ready())return;Thread.sleep(15);}throw new AssertionError("Timeout: "+phase);}
    static byte[] png(int width,int height,boolean transparent)throws Exception{
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);canvas.drawColor(transparent?Color.TRANSPARENT:Color.BLUE);
        android.graphics.Paint paint=new android.graphics.Paint();paint.setColor(Color.WHITE);
        canvas.drawRect(width/4f,height/4f,width*3/4f,height*3/4f,paint);
        try(ByteArrayOutputStream out=new ByteArrayOutputStream()){image.compress(Bitmap.CompressFormat.PNG,100,out);return out.toByteArray();}finally{image.recycle();}
    }
    String url(String path){return "https://vela-fixture.invalid/efficiency/"+path;}
    CinemaImages loader(){CinemaImages images=new CinemaImages(context,new LibraryClient(context));loaders.add(images);return images;}
    Bitmap load(CinemaImages images,String path,int width,int height)throws Exception{
        final Bitmap[] delivered={null};ui(()->images.loadTv(url(path),width,height,b->delivered[0]=b));
        await(()->delivered[0]!=null);return delivered[0];
    }
    int count(String path){AtomicInteger n=calls.get("/efficiency/"+path);return n==null?0:n.get();}
    void sizing()throws Exception{
        phase="bounded decode";CinemaImages images=loader();
        Bitmap p=load(images,"poster",180,270),wide=load(images,"panorama",352,198),logo=load(images,"alpha",650,182);
        result.putString("poster",p.getWidth()+"x"+p.getHeight()+" / "+p.getAllocationByteCount()+" bytes");
        result.putString("panorama",wide.getWidth()+"x"+wide.getHeight()+" / "+wide.getAllocationByteCount()+" bytes");
        result.putString("alpha",logo.getWidth()+"x"+logo.getHeight()+" / "+logo.getAllocationByteCount()+" bytes");
        check(p.getConfig()==Bitmap.Config.HARDWARE&&logo.hasAlpha(),"Hardware storage or logo transparency lost");
        Bitmap pixels=logo.copy(Bitmap.Config.ARGB_8888,false);try{check(Color.alpha(pixels.getPixel(0,0))==0&&pixels.getPixel(pixels.getWidth()/2,pixels.getHeight()/2)==Color.WHITE,"Logo's original alpha/pixels changed");}finally{pixels.recycle();}
        if(!baseline){check(p.getWidth()==180&&p.getHeight()==270,"Poster exceeds its display size");check(wide.getWidth()<=352&&wide.getHeight()<=198,"Panorama escapes its decode budget");check(Math.abs((double)wide.getWidth()/wide.getHeight()-16)<0.1,"Artwork aspect ratio changed");check(logo.getWidth()<=650&&logo.getHeight()<=182,"Logo exceeds its display size");}
        ui(images::close);
        check(!p.isRecycled()&&!logo.isRecycled(),"Closing the cache recycled a bitmap already delivered to a view");
    }
    void homeTitleArtwork()throws Exception{
        phase="display-sized Home title";
        AtomicInteger downloads=new AtomicInteger();
        final int[] requested=new int[2];
        CinemaImages images=new CinemaImages(context,new PlexClient(context){
            @Override void writeImage(String path,int width,int height,boolean transparent,OutputStream out)throws IOException{
                if(!transparent)throw new IOException("Missing logo alpha");
                requested[0]=width;requested[1]=height;downloads.incrementAndGet();out.write(alpha);
            }
        });
        loaders.add(images);
        Bitmap[] art=new Bitmap[2];
        ui(()->images.loadLogo("vela-plex:/title",b->art[0]=b));
        await(()->art[0]!=null);
        ui(()->images.loadLogo("vela-plex:/title",b->art[1]=b));
        check(art[0]==art[1]&&downloads.get()==1,"Repeated title bypassed the image cache");
        Bitmap logo=art[0];
        int screen=context.getResources().getDisplayMetrics().widthPixels;
        result.putString("home_title_pixels",screen+" / "+logo.getWidth()+"x"+logo.getHeight());
        result.putInt("home_title_bytes",logo.getAllocationByteCount());
        if(!baseline){
            int minWidth=Math.min(650,(int)Math.ceil(650*screen/1920d));
            int minHeight=Math.min(182,(int)Math.ceil(286*screen/1920d));
            check(logo.getWidth()>=minWidth&&requested[1]>=minHeight,"Title blurred below the visible footprint");
            check(logo.getWidth()<=CinemaHomeView.cardWidth(650,screen)&&requested[0]==logo.getWidth(),"Title exceeds the physical display budget");
            check(logo.hasAlpha()&&Math.abs(logo.getWidth()-5*logo.getHeight())<=2,"Title alpha or aspect lost");
        }
        ui(images::close);
    }
    void cancellation()throws Exception{
        phase="cancelled queue";CinemaImages images=loader();AtomicInteger cancelled=new AtomicInteger(),visible=new AtomicInteger();
        ui(()->{images.loadTv(url("block/1"),64,96,b->{});images.loadTv(url("block/2"),64,96,b->{});});
        check(entered.await(10,TimeUnit.SECONDS),"Workers did not enter the controlled download");
        ui(()->{List<CinemaImages.Request> requests=new ArrayList<>();for(int i=0;i<32;i++)requests.add(images.loadTv(url("abandoned/"+i),64,96,b->cancelled.incrementAndGet()));for(CinemaImages.Request r:requests)r.cancel();});
        ThreadPoolExecutor pool=(ThreadPoolExecutor)field(images,"io");int queued=pool.getQueue().size();
        result.putInt("cancelled_queue",queued);
        ui(()->images.loadTv(url("now-visible"),64,96,b->visible.incrementAndGet()));
        release.countDown();await(()->pool.getActiveCount()==0&&pool.getQueue().isEmpty());waitForIdleSync();
        result.putInt("visible_deliveries",visible.get());check(cancelled.get()==0,"Cancelled poster reached the UI");
        if(!baseline){check(queued==0,"Cancelled requests still occupy the bounded queue");check(visible.get()==1,"Visible poster rejected after abandoned requests");}
        phase="coalesced cancellation";AtomicInteger survivor=new AtomicInteger();int before=count("coalesced");
        ui(()->{CinemaImages.Request first=images.loadTv(url("coalesced"),64,96,b->cancelled.incrementAndGet());images.loadTv(url("coalesced"),64,96,b->survivor.incrementAndGet());first.cancel();});
        await(()->survivor.get()==1&&pool.getActiveCount()==0);check(count("coalesced")==before+1&&cancelled.get()==0,"Cancelling one consumer broke the shared request");
        phase="replace a decoded pending delivery";AtomicInteger replacement=new AtomicInteger();
        android.os.Handler deliveries=(android.os.Handler)field(images,"main");
        ui(()->{
            long completed=pool.getCompletedTaskCount();
            CinemaImages.Request old=images.loadTv(url("replace-delivery"),64,96,b->cancelled.incrementAndGet());
            long until=SystemClock.elapsedRealtime()+10000;
            while(pool.getCompletedTaskCount()==completed&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(5);
            check(pool.getCompletedTaskCount()>completed,"Decode did not finish while UI delivery was held");
            if(!baseline)check(deliveries.hasMessages(0),"Fixture did not hold the decoded bitmap");
            old.cancel();
            if(!baseline)check(!deliveries.hasMessages(0),"Last cancellation left decoded artwork waiting on the main queue");
            images.loadTv(url("replace-delivery"),64,96,b->replacement.incrementAndGet());
        });
        if(!baseline){await(()->replacement.get()==1&&pool.getActiveCount()==0);check(cancelled.get()==0,"An abandoned decoded delivery reached its former view");}
        phase="coalesced decoded image release";
        if(!baseline){
            ui(()->{
                long completed=pool.getCompletedTaskCount();
                CinemaImages.Request first=images.loadTv(url("shared-landscape"),992,558,b->cancelled.incrementAndGet());
                images.loadTv(url("shared-landscape"),992,558,b->cancelled.incrementAndGet());
                long until=SystemClock.elapsedRealtime()+10000;
                while(pool.getCompletedTaskCount()==completed&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(5);
                first.cancel();
                check(deliveries.hasMessages(0),"One consumer cancelled a shared decoded bitmap");
                images.clear();
                check(!deliveries.hasMessages(0),"Hidden Home retained a queued backdrop");
            });
            check(cancelled.get()==0,"Hidden Home received a cleared backdrop");
            result.putString("queued_artwork","PASS queued discard, shared consumers and clear");
        }
        phase="clear during pending delivery";AtomicInteger stale=new AtomicInteger();
        ui(()->{images.loadTv(url("clear"),64,96,b->stale.incrementAndGet());images.clear();});
        await(()->pool.getActiveCount()==0);waitForIdleSync();check(stale.get()==0,"Cleared image reached the UI");
        check(((Map<?,?>)field(images,"pending")).isEmpty(),"Clear retained image listeners");ui(images::close);
    }
    File cached(String path,int width,int height)throws Exception{
        String key="tv:"+url(path)+":"+width+"x"+height;StringBuilder name=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8")))name.append(String.format(Locale.ROOT,"%02x",b&255));return new File(new File(context.getCacheDir(),"plex-art"),name+".img");
    }
    void corruptCache()throws Exception{
        phase="corrupt cache recovery";CinemaImages images=loader();File file=cached("corrupt",64,96);file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){out.write(new byte[]{1,2,3,4});}
        AtomicInteger delivered=new AtomicInteger();ui(()->images.loadTv(url("corrupt"),64,96,b->delivered.incrementAndGet()));
        ThreadPoolExecutor pool=(ThreadPoolExecutor)field(images,"io");await(()->pool.getActiveCount()==0&&pool.getQueue().isEmpty());waitForIdleSync();
        result.putInt("corrupt_recovery",delivered.get());if(!baseline)check(delivered.get()==1&&count("corrupt")==1,"Fresh corrupt cache prevents bounded re-download");
        ui(images::close);
    }
    void sharedDisk()throws Exception{
        phase="concurrent disk writers";CinemaImages first=loader(),second=loader();AtomicInteger delivered=new AtomicInteger();
        ui(()->{first.loadTv(url("concurrent"),64,96,b->delivered.incrementAndGet());second.loadTv(url("concurrent"),64,96,b->delivered.incrementAndGet());});
        await(()->delivered.get()==2);check(count("concurrent")==2,"Fixture did not exercise independent disk writers");
        ui(()->{first.close();second.close();});
        File[] parts=new File(context.getCacheDir(),"plex-art").listFiles((folder,name)->name.endsWith(".part"));check(parts!=null&&parts.length==0,"An image writer left temporary files behind");
    }
    void programmeRebind()throws Exception{
        phase="shared programme rebind";final boolean[] cleared={false,false},reused={false};
        ui(()->{FrameLayout root=new FrameLayout(context);ImageView view=new ImageView(context);root.addView(view);VelaProgrammeArt art=new VelaProgrammeArt(context,root);Bitmap previous=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
            try{view.setImageBitmap(previous);art.bind(view,"");cleared[0]=view.getDrawable()==null;
                view.setImageBitmap(previous);art.bind(view,url("new-programme"));cleared[1]=view.getDrawable()==null;
                try{Object binding=((Map<?,?>)field(art,"bindings")).get(view);view.setImageBitmap(previous);art.bind(view,url("new-programme"));reused[0]=binding==((Map<?,?>)field(art,"bindings")).get(view)&&view.getDrawable()!=null;}catch(Exception e){throw new RuntimeException(e);}
            }finally{art.close();previous.recycle();}
        });
        result.putBoolean("empty_programme_cleared",cleared[0]);result.putBoolean("changed_programme_cleared",cleared[1]);
        result.putBoolean("same_programme_reused",reused[0]);if(!baseline)check(cleared[0]&&cleared[1]&&reused[0],"New/empty programme retained old artwork or an unchanged binding was restarted");
    }
    void guideImageStream()throws Exception{
        phase="programme image stream bounds";
        byte[] image=png(320,180,false);
        for(long declared:new long[]{image.length,-1,4,image.length+32}){
            Bitmap decoded=VelaProgrammeArt.readBitmap(context,new ByteArrayInputStream(image),declared,new android.os.CancellationSignal(),160,90);
            check(decoded!=null&&decoded.getWidth()==160&&decoded.getHeight()==90,"Programme image dimensions changed");
            decoded.recycle();
        }
        // A valid small PNG plus padding models an unknown-size, high-byte-count feed.
        byte[] padded=Arrays.copyOf(image,1536*1024);
        for(byte[] input:new byte[][]{image,padded}){
            for(int[] expected:new int[][]{{72,128,72},{90,160,90},{400,320,180},{0,320,180}}){
                Bitmap still=VelaProgrammeArt.readBitmap(context,new ByteArrayInputStream(input),-1,
                        new android.os.CancellationSignal(),1280,720,expected[0]);
                check(still!=null&&still.getWidth()==expected[1]&&still.getHeight()==expected[2],
                        "Wrong still size for guide frame "+expected[0]);
                still.recycle();
            }
        }
        long before=Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
        Bitmap scaled=VelaProgrammeArt.readBitmap(context,new ByteArrayInputStream(padded),-1,new android.os.CancellationSignal(),160,90);
        long allocated=Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"))-before;
        result.putLong("guide_image_allocated_bytes",allocated);
        check(scaled!=null&&scaled.getWidth()==160&&scaled.getHeight()==90,"Large guide photo changed shape");
        scaled.recycle();
        check(allocated<512*1024,"Guide response allocated full-size copies");
        android.os.CancellationSignal mid=new android.os.CancellationSignal();
        InputStream interrupted=new ByteArrayInputStream(padded){
            @Override public int read(byte[] b,int off,int count){
                int n=super.read(b,off,count);if(pos>80000)mid.cancel();return n;
            }
        };
        try{VelaProgrammeArt.readBitmap(context,interrupted,-1,mid,160,90);throw new AssertionError("Spool ignored cancellation");}
        catch(android.os.OperationCanceledException expected){}
        byte[] large=new byte[2*1024*1024+1];
        for(long declared:new long[]{large.length,-1}){
            try{VelaProgrammeArt.readBitmap(context,new ByteArrayInputStream(large),declared,new android.os.CancellationSignal(),160,90);throw new AssertionError("Oversized image accepted");}
            catch(IOException expected){}
        }
        android.os.CancellationSignal stopped=new android.os.CancellationSignal();
        stopped.cancel();
        try{VelaProgrammeArt.readBitmap(context,new ByteArrayInputStream(image),image.length,stopped,160,90);throw new AssertionError("Cancelled image decoded");}
        catch(android.os.OperationCanceledException expected){}
    }
    void profileLookup()throws Exception{
        phase="active profile catalogue";
        String previous=VelaWorkspace.active(context);
        String id=VelaWorkspace.create(context,"Profile lookup test");
        android.content.SharedPreferences registry=VelaWorkspace.registry(context);
        String catalogue=registry.getString("profiles","[]");
        try{
            VelaWorkspace.select(context,id);
            check(VelaWorkspace.active(context).equals(id),"Named profile not selected");
            VelaLayout.save(context,new org.json.JSONObject().put("hidden",new org.json.JSONArray().put("apps")));
            check(!VelaLayout.visible(context,"apps"),"Saved layout not visible");
            VelaLayout.read(context).remove("hidden");
            check(!VelaLayout.visible(context,"apps"),"An unsaved editor changed the active layout");
            VelaLayout.prefs(context).edit().putString("document","{}").commit();
            check(VelaLayout.visible(context,"apps"),"Restored layout not recognised");
            registry.edit().putString("profiles","[]").commit();
            check(VelaWorkspace.active(context).equals(VelaWorkspace.DEFAULT),"Stale profile after removal");
            registry.edit().putString("profiles",catalogue).commit();
            check(VelaWorkspace.active(context).equals(id),"Restored profile not recognised");
        }finally{
            registry.edit().putString("profiles",catalogue).commit();
            VelaWorkspace.select(context,previous);
            VelaWorkspace.delete(context,id);
        }
    }
    void clockFit()throws Exception{
        phase="clock format bounds";String document=VelaWidgets.prefs(context).getString("document",null),language=L10n.choice();int clipped=0;
        try{
            for(String locale:Arrays.asList("en","es","pt","fr","de","it")){
                L10n.choose(context,locale);Ui.init(context);VelaWidgets.State state=new VelaWidgets.State();state.items.add("clock");state.format=2;VelaWidgets.save(context,state);
                final VelaWidgets.Strip[] strip={null};ui(()->strip[0]=new VelaWidgets.Strip(context));
                TextView clock=(TextView)field(strip[0],"clock");
                for(String suffix:new java.text.DateFormatSymbols(L10n.locale()).getAmPmStrings()){
                    final boolean[] fits={false};ui(()->{
                        clock.setText("11:59 "+suffix);strip[0].measure(View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(72,View.MeasureSpec.EXACTLY));strip[0].layout(0,0,500,72);
                        fits[0]=clock.getLayout()!=null&&clock.getLayout().getEllipsisCount(0)==0&&clock.getPaint().measureText(clock.getText().toString())<=clock.getWidth()-clock.getCompoundPaddingLeft()-clock.getCompoundPaddingRight()+1;
                    });if(!fits[0])clipped++;
                }
                ui(strip[0]::stop);
            }
        }finally{if(document==null)VelaWidgets.prefs(context).edit().remove("document").commit();else VelaWidgets.prefs(context).edit().putString("document",document).commit();L10n.choose(context,language);}
        result.putInt("clipped_clock_locales",clipped);if(!baseline)check(clipped==0,"12-hour clock is ellipsized in a supported language");
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);baseline="baseline".equals(args.getString("fixture"));start();}
    @Override public void onStart(){context=getTargetContext();try{
        if(!baseline){
            guideImageStream();profileLookup();
            android.content.SharedPreferences prefs=Visuals.prefs(context);
            boolean wasBalanced=prefs.getBoolean("balanced",false);
            boolean explicit=prefs.contains("light"),old=prefs.getBoolean("light",false);
            try{
                prefs.edit().remove("light").remove("balanced").apply();
                VelaPerformance.pressure();
                check(Visuals.light(context)&&VelaPerformance.limitMotion(context),"Adaptive did not handle pressure");
                VelaPerformance.cycle(context);
                check(Visuals.light(context)&&prefs.contains("light"),"Light override");
                VelaPerformance.cycle(context);
                check(VelaPerformance.balanced(context)&&!Visuals.light(context),"Balanced override");
                VelaPerformance.cycle(context);
                check(!Visuals.light(context)&&!VelaPerformance.limitMotion(context)&&!VelaPerformance.balanced(context),"High override");
                VelaPerformance.cycle(context);
                check(!prefs.contains("light")&&Visuals.light(context),"Adaptive not restored");
                check(VelaPerformance.stride(0)==1&&VelaPerformance.stride(6)==2&&VelaPerformance.stride(15)==3,"Remote repeat");
            }finally{
                prefs.edit().putBoolean("balanced",wasBalanced).apply();
                if(explicit)prefs.edit().putBoolean("light",old).apply();else prefs.edit().remove("light").apply();
            }
        }
        if(android.os.Build.VERSION.SDK_INT<30){programmeRebind();clockFit();result.putString("result",baseline?"BASELINE shared programme/clock behaviour recorded":"PASS shared programme rebinding and six-language clock bounds on Android "+android.os.Build.VERSION.SDK_INT);finish(-1,result);return;}
        check(!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"Synthetic test requires an account-free emulator");
        CinemaImages.purgeDisk(context);poster=png(2048,3072,false);panorama=png(4096,256,false);alpha=png(2000,400,true);
        // Allocate the source outside the measurement. Padding simulates a large network response
        // without changing the decoded image or introducing compression noise into the comparison.
        final byte[] padded=Arrays.copyOf(poster,3*1024*1024);
        byte[] landscape=png(1600,900,false);
        RefinementHttp.install(u->{String path=u.getPath();if(path.endsWith("landscape"))return landscape;if(path.endsWith("/large-photo"))return padded;calls.computeIfAbsent(path,k->new AtomicInteger()).incrementAndGet();if(path.contains("/block/")){entered.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new IOException("Controlled download timed out");}if(path.endsWith("/concurrent")){concurrent.countDown();if(!concurrent.await(10,TimeUnit.SECONDS))throw new IOException("Independent writers did not overlap");}return path.endsWith("panorama")?panorama:path.endsWith("alpha")?alpha:poster;});
        sizing();homeTitleArtwork();
        if(!baseline){
            phase="display-sized Home artwork";
            CinemaImages heroes=loader();
            int target=CinemaHomeView.backdropWidth(1440,1280,true);
            check(target==992&&CinemaHomeView.backdropWidth(1440,1920,true)==1440&&
                    CinemaHomeView.backdropWidth(960,3840,true)==960,"Unexpected display limits");
            Bitmap full=load(heroes,"landscape",1440,810);
            Bitmap small=load(heroes,"landscape",target,target*9/16);
            result.putInt("reference_bytes",full.getAllocationByteCount());
            result.putInt("hd_backdrop_bytes",small.getAllocationByteCount());
            check(small.getWidth()==target&&small.getHeight()==target*9/16&&
                    small.getAllocationByteCount()<=full.getAllocationByteCount()/2,"Oversized HD backdrop");
            check(((android.util.LruCache<?,?>)field(heroes,"images")).size()==0,"Backdrop retained in poster cache");
            phase="smaller than HD artwork";
            CinemaImages compact=loader();
            android.util.LruCache<?,?> posters=(android.util.LruCache<?,?>)field(compact,"images");
            Bitmap card=load(compact,"poster",180,270);
            int before=posters.size();
            check(before>0&&compact.brightness()==0,"Poster incorrectly classified as a backdrop");
            for(int display:new int[]{720,1024}){
                int width=CinemaHomeView.backdropWidth(960,display,true);
                Bitmap art=load(compact,"landscape",width,width*9/16);
                result.putInt("backdrop_"+display+"_cached_kib",posters.size()-before);
                check(art.getWidth()==width&&posters.size()==before,"Small backdrop displaced the poster cache");
                check(compact.brightness()>0,"Small backdrop skipped contrast sampling");
            }
            check(load(compact,"poster",180,270)==card,"Existing poster was decoded again");
            ui(compact::close);
        }
        phase="response bounds";
        ByteArrayOutputStream copy=new ByteArrayOutputStream();
        BoundedResponse.copy(new ByteArrayInputStream(poster),copy,poster.length,0,"over limit");
        check(Arrays.equals(poster,copy.toByteArray()),"Exact-limit response changed");
        copy.reset();
        try{BoundedResponse.copy(new ByteArrayInputStream(poster),copy,poster.length-1,0,"over limit");throw new AssertionError("Oversized response accepted");}
        catch(IOException expected){check(copy.size()<poster.length,"Wrote beyond response limit");}
        phase="streamed art";
        CinemaImages large=loader();
        long allocated=Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
        Bitmap scaled=load(large,"large-photo",180,270);
        allocated=Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"))-allocated;
        result.putLong("large_photo_allocated_bytes",allocated);
        if(!baseline){
            check(scaled.getWidth()==180&&scaled.getHeight()==270,"Streamed art changed size");
            check(allocated<padded.length,"Artwork buffered a full response");
        }
        cancellation();corruptCache();if(!baseline)sharedDisk();programmeRebind();clockFit();result.putString("result",baseline?"BASELINE recorded":"PASS bounded hardware decode, alpha/aspect, queue cancellation, coalesced consumers, clear isolation, corrupt-cache recovery, independent disk writers, shared programme rebinding and six-language clock bounds");
    }catch(Throwable error){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(error));}finally{release.countDown();for(CinemaImages images:loaders)ui(images::close);}
        finish(result.containsKey("error")?1:-1,result);
    }
}
