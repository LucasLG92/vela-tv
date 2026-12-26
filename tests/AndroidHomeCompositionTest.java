package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;

/** Owned-emulator composition checks. Real artwork stays in the disposable test APK. */
public final class AndroidHomeCompositionTest extends Instrumentation {
    private Context context; private HomeActivity activity; private CinemaHomeView home;
    private JSONArray catalog; private String profile,previous,phase="setup",fixture,captureLanguage="es";
    private final Bundle result=new Bundle();
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void set(Object o,String name,Object value)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);f.set(o,value);return;}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready{boolean ready()throws Exception;}
    void await(Ready r)throws Exception{long end=SystemClock.elapsedRealtime()+22000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(r.ready())return;Thread.sleep(80);}throw new AssertionError("Timeout: "+phase);}
    void call(String name,Class<?>[] types,Object...args){try{Method m=home.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(home,args);}catch(Exception e){throw new RuntimeException(e);}}
    void key(int k){sendKeyDownUpSync(k);waitForIdleSync();}
    TextView label(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=label(((ViewGroup)v).getChildAt(i),text);if(found!=null)return found;}return null;}
    void compositionChecks()throws Exception{
        List<View> cards=(List<View>)field(home,"cards");List<PlexClient.Film> films=(List<PlexClient.Film>)field(home,"posterFilms");List<ImageView> images=(List<ImageView>)field(home,"posterImages");
        ScrollView viewport=(ScrollView)field(home,"shelvesScroll");View play=(View)field(home,"play");check(play.getBottom()+16<viewport.getTop(),"Hero action overlaps the first heading");check(((View)field(home,"providerMark")).getTop()<170,"Home retains the empty header gap");
        TextView latest=label((View)field(home,"shelfList"),L10n.text("Recently added"));Rect visible=new Rect();check(latest!=null&&latest.getGlobalVisibleRect(visible)&&visible.height()>=latest.getHeight()*1.95f,"Latest uploads is not discoverable without scrolling");
        check(cards.get(3).getGlobalVisibleRect(visible)&&visible.height()>100,"The next row has no visible poster preview");
        for(int i=0;i<3;i++){View picture=(View)images.get(i).getParent();TextView time=label(cards.get(i),ContinueWatching.remaining(films.get(i)));check(time!=null&&time.getParent()==picture,"Playback time is outside the image");FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)time.getLayoutParams();check(p.bottomMargin>=8&&p.bottomMargin<=16,"Playback time is not adjacent to progress");check(cards.get(i).getHeight()-picture.getHeight()<=60,"Card retained the external provider/time spacer");}
    }
    // Count only the card bitmaps actually held by Home, once per allocation.
    void sampleCards()throws Exception{
        List<ImageView> images=(List<ImageView>)field(home,"posterImages");
        ui(()->{
            Set<Bitmap> seen=Collections.newSetFromMap(new IdentityHashMap<Bitmap,Boolean>());
            int bytes=0;
            for(ImageView image:images){
                if(!(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable))continue;
                Bitmap b=((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap();
                if(seen.add(b))bytes+=b.getAllocationByteCount();
            }
            result.putInt("card_count",seen.size());
            result.putInt("card_bytes",bytes);
        });
    }
    void scrollBurst()throws Exception{
        // Recreate repeated scroll callbacks while a visible card needs its artwork.
        // A trailing debounce alone leaves this tile empty until input stops.
        ImageView target=((List<ImageView>)field(home,"posterImages")).get(0);
        Handler handler=new Handler(Looper.getMainLooper());
        java.util.concurrent.CountDownLatch end=new java.util.concurrent.CountDownLatch(1);
        boolean[] loaded={false};
        ui(()->{
            target.setImageDrawable(null);
            Runnable burst=new Runnable(){
                int pass;
                @Override public void run(){
                    if(target.getDrawable()!=null||pass++==30){
                        loaded[0]=target.getDrawable()!=null;end.countDown();return;
                    }
                    call("schedulePosters",new Class[]{});
                    handler.postDelayed(this,12);
                }
            };
            burst.run();
        });
        check(end.await(4,java.util.concurrent.TimeUnit.SECONDS)&&loaded[0],"Continuous scroll starved a visible card");
    }
    void nightChecks()throws Exception{
        phase="night home";
        List<View> cards=(List<View>)field(home,"cards");
        List<PlexClient.Film> films=(List<PlexClient.Film>)field(home,"posterFilms");
        TextView remaining=(TextView)field(home,"remainingTime");
        View play=(View)field(home,"play");
        ProgressBar progress=(ProgressBar)field(home,"heroProgress");
        ui(play::requestFocus);
        PlexClient.Film hero=(PlexClient.Film)field(home,"selected");
        check(hero.continuing&&remaining.isShown()&&progress.isShown(),"Resume lacks actual playback progress");
        check(remaining.getText().toString().equals(ContinueWatching.remaining(hero)),"Wrong remaining time");
        View service=(View)field(home,"providerMark");TextView info=(TextView)field(home,"meta");
        check(info.getText().toString().contains("4K")&&info.getText().toString().contains("5.1")&&info.getText().toString().contains("★")&&info.getLayout().getEllipsisCount(0)==0,"Missing or clipped media facts");
        check(service.getRight()<info.getLeft()&&info.getRight()<progress.getLeft()&&progress.getRight()<remaining.getLeft(),"Provider, details, progress or remaining time overlap");
        check(remaining.getBottom()<play.getTop()&&Math.abs(remaining.getTop()-info.getTop())<=2,"Resume time has drifted away from the metadata line");
        List<?> shelves=(List<?>)field(home,"shelves");
        Object resume=shelves.get(0),recent=shelves.get(1);
        check(((TextView)field(resume,"headingLabel")).getText().toString().equals(L10n.text("Continue watching")),"Resume is not the first shelf");
        TextView recentTitle=(TextView)field(recent,"headingLabel");
        check(recentTitle.getText().toString().equals(L10n.text("Recently added"))&&recentTitle.getGlobalVisibleRect(new Rect()),"Recently added is not visible below Resume");
        List<View> resumeCards=(List<View>)field(resume,"items"),recentCards=(List<View>)field(recent,"items");
        int expandedTop=((View)field(home,"shelvesScroll")).getTop();
        View firstResume=resumeCards.get(0),poster=recentCards.get(0);
        check(films.get(0).continuing&&Math.abs(poster.getHeight()/(float)poster.getWidth()-1.5f)<.02f,"Opening rows lost their card formats");
        check(play.getBottom()<((ScrollView)field(home,"shelvesScroll")).getTop(),"The action overlaps the gallery");
        check(!label(firstResume,ContinueWatching.remaining(hero)).isShown(),"Header and card repeat time");
        shot("home");
        TextView options=(TextView)field(home,"link");
        ui(options::requestFocus);
        check(options.getText().toString().equals(L10n.text("Options")),"Focused option label missing");
        ui(play::requestFocus);
        check((Boolean)field(home,"comfortable"),"Reading preference missing");
        await(()->(Boolean)field(home,"quiet")&&((View)field(home,"shelvesScroll")).getAlpha()==0f);
        shot("cinema");
        check(((View)field(home,"shelvesScroll")).getAlpha()==0f&&play.hasFocus(),"Cinema mode did not keep primary action");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(!(Boolean)field(home,"quiet")&&((View)field(home,"shelvesScroll")).getAlpha()==1f,"Remote did not wake Home");
        if(!play.hasFocus())key(KeyEvent.KEYCODE_DPAD_LEFT);
        sampleCards();
        scrollBurst();
        Object initialArt=field(home,"heroBitmap");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        shot("home-sidebar");
        ProgressBar sidebarProgress=(ProgressBar)field(home,"captionProgress");
        check(sidebarProgress.isShown()&&sidebarProgress.getProgress()==progress.getProgress(),"Drawer lost playback position");
        check(initialArt!=null&&field(home,"heroBitmap")==initialArt&&((View)field(home,"sidebarCaption")).isShown(),
                "Opening the sidebar should reuse the selected title's still");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(activity.getCurrentFocus()==play,"Closing the sidebar lost the primary action");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(activity.getCurrentFocus()==firstResume&&!remaining.isShown()&&!progress.isShown(),"Focused card duplicates hero progress");
        check(((View)field(home,"shelvesScroll")).getTop()<expandedTop&&play.getBottom()<((View)field(home,"shelvesScroll")).getTop(),"Compact header does not free room for the rows");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        PlexClient.Film video=(PlexClient.Film)field(home,"selected");
        check(activity.getCurrentFocus()==resumeCards.get(1)&&video.tvSource&&video.continuing,"The multi-service queue is not reachable");
        await(()->field(home,"heroKey").equals(video.provider+video.key));
        TextView title=(TextView)field(home,"title");
        check(title.getLayout().getHeight()<=title.getHeight()&&title.getBottom()+18<=((View)field(home,"providerMark")).getTop(),"Long title crowds the provider or clips a line");
        shot("continue");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(activity.getCurrentFocus()==recentCards.get(1)&&!remaining.isShown()&&!progress.isShown(),"Down skipped the matching Recently added column");
        PlexClient.Film latest=(PlexClient.Film)field(home,"selected");
        await(()->field(home,"heroKey").equals(latest.provider+latest.key)&&field(home,"heroBitmap")!=null);
        await(()->((View)field(home,"synopsis")).isShown());
        shot("latest");
        check(((TextView)field(home,"synopsis")).getText().toString().contains("Drama"),"Cached genre missing");
        ui(()->home.onKey(new KeyEvent(1,2,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,16)));
        check(recentCards.get(4).hasFocus(),"Held Right should accelerate");
        ui(()->home.onKey(new KeyEvent(1,2,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,16)));
        check(recentCards.get(1).hasFocus(),"Held Left should restore the column");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(activity.getCurrentFocus()==resumeCards.get(1),"Up did not return to the same Continue watching column");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(activity.getCurrentFocus()==play,"Poster cannot return to the hero");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        check((Boolean)field(home,"sidebarOpen"),"Sidebar is not reachable");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        List<View> sections=(List<View>)field(home,"sideButtons");
        check(sections.get(6).hasFocus(),"Down from Home did not select Live TV");
        shot("sidebar");
        View caption=(View)field(home,"sidebarCaption");
        View rail=(View)field(home,"sidebar"),foreground=(View)field(home,"surface");
        check(caption.isShown()&&caption.getLeft()>rail.getRight()&&caption.getBottom()<=1080,
                "Expanded menu should leave room for the film caption");
        check(foreground.getAlpha()==0f&&((View)field(home,"wallpaper")).getAlpha()==1f
                &&((TextView)field(home,"captionTitle")).getText().toString().equals(L10n.text("Live TV")),
                "Television must replace the previous video caption without loading a second backdrop");
        ui(sections.get(1)::requestFocus);shot("movie-preview");
        check(!((TextView)field(home,"captionDetail")).getText().toString().isEmpty(),"No local movies in preview");
        ui(sections.get(6)::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(!caption.isShown()&&foreground.getAlpha()==1f,"Closing the menu lost the shelves");
        check(activity.getCurrentFocus()==play&&!((Boolean)field(home,"sidebarOpen")),"Right should restore Home without opening Live TV");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_BACK);
        check(activity.getCurrentFocus()==firstResume,"Back should restore the exact card");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->(Boolean)field(home,"livePage"));
    }
    void shot(String name)throws Exception{Thread.sleep(500);Bitmap b=getUiAutomation().takeScreenshot();check(b!=null&&(b.getWidth()==3840||fixture.equals("night")&&b.getWidth()==1280),"Expected 4K or the HD Night fixture");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"composition-"+fixture+"-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    JSONObject item(int id,boolean resume)throws Exception{JSONObject art=catalog.getJSONObject((id-101)%catalog.length());JSONObject j=new JSONObject().put("ratingKey",""+id).put("type",art.optString("type","movie")).put("title",art.getString("title")).put("summary",art.optString("summary")).put("year",art.optInt("year",2025)).put("duration",art.optInt("duration",120)*60000L).put("thumb","/library/metadata/"+id+"/thumb").put("art","/library/metadata/"+id+"/art").put("addedAt",1000+id).put("Genre",new JSONArray().put(new JSONObject().put("tag","Drama"))).put("audienceRating",8.6).put("Media",new JSONArray().put(new JSONObject().put("videoResolution","4k").put("audioCodec","eac3").put("audioChannels",6)));if(resume)j.put("viewOffset",35*60000L).put("lastViewedAt",5000);return j;}
    byte[] container(JSONArray a)throws Exception{return RefinementHttp.text(new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",a)).toString());}
    byte[] reply(URL u)throws Exception{String path=u.getPath();if(path.startsWith("/image/"))return RefinementHttp.asset(getContext(),path.substring(7));if(path.startsWith("/photo/")){String q=URLDecoder.decode(u.getQuery(),"UTF-8");java.util.regex.Matcher m=java.util.regex.Pattern.compile("/metadata/([0-9]+)/").matcher(q);int id=m.find()?Integer.parseInt(m.group(1)):101;return RefinementHttp.asset(getContext(),(q.contains("/art")?"backdrop-":"poster-")+((id-101)%catalog.length()+1)+".jpg");}if(path.equals("/hubs"))return RefinementHttp.text("{\"MediaContainer\":{\"Hub\":[]}}");if(path.equals("/hubs/continueWatching"))return container(new JSONArray().put(item(fixture.equals("night")?107:101,true)));if(path.equals("/library/recentlyAdded")){JSONArray a=new JSONArray();for(int i=102;i<113;i++)a.put(item(i,false));return container(a);}return null;}
    PlexClient.Film external(String title,String provider,String pkg,String image,long duration,long position,long played){PlexClient.Film f=new PlexClient.Film();f.key="demo-"+pkg;f.title=title;f.provider=provider;f.packageName=pkg;f.section=L10n.text("Continue watching");f.summary="";f.meta="";f.type="video";f.thumb=f.art="https://vela-fixture.invalid/image/"+image;f.durationMs=duration;f.positionMs=position;f.progress=(float)position/duration;f.lastPlayedMs=played;f.continuing=f.tvSource=f.landscape=true;f.thumbAspect=16f/9;return f;}
    private boolean memorySample;
    public void onCreate(Bundle b){super.onCreate(b);fixture=b.getString("fixture","after");
        memorySample=fixture.equals("night-memory");
        if(memorySample)fixture="night";
        captureLanguage=b.getString("language","es");start();}
    public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        check(!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"No personal accounts allowed");
        catalog=new JSONArray(new String(RefinementHttp.asset(getContext(),"catalog.json"),java.nio.charset.StandardCharsets.UTF_8));RefinementHttp.install(this::reply);
        previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Demo");VelaWorkspace.select(context,profile);L10n.choose(context,captureLanguage);Ui.init(context);Personalization.prepare(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();VelaStyle.apply(context,VelaStyle.CINEMA);
        if(fixture.equals("night")&&!memorySample){
            Visuals.prefs(context).edit().putBoolean("comfortable",true).putBoolean("cleanPosters",true).putBoolean("cinemaIdle",true).commit();
        }
        if(!fixture.equals("night"))VelaLayout.save(context,VelaLayout.read(context).put("hero","cinema"));
        String eveningShow=captureLanguage.equals("en")?"Movie night":"Cine de noche";
        if(fixture.equals("widgets")){VelaWidgets.State widgets=VelaWidgets.read(context);widgets.items.clear();widgets.items.addAll(Arrays.asList("clock","weather","programme","shortcut"));widgets.format=1;widgets.shortcut="tv";VelaWidgets.save(context,widgets);long now=System.currentTimeMillis()/1000;VelaShows.prefs(context).edit().putString("rules",new JSONArray().put(eveningShow).toString()).putString("airings",new JSONArray().put(new JSONObject().put("title",eveningShow).put("channel","La 1").put("start",now+1800).put("end",now+7200)).toString()).commit();}
        PlexClient plex=new PlexClient(context);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverId","composition-"+SystemClock.elapsedRealtime()).putString("serverToken","fixture-session").putString("serverName",captureLanguage.equals("en")?"Demo Library":"Biblioteca Demo").commit();LibraryClient.activate(context,"Plex");
        phase="home";activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");await(()->((List<?>)field(home,"posterFilms")).size()>=10);await(()->field(home,"heroBitmap")!=null);
        PlexClient.Film youtube=external(captureLanguage.equals("en")?"Dune: Part Two · Official trailer":"Dune: Parte dos · Tráiler oficial","YouTube",TvSuggestions.YOUTUBE,"youtube-dune.jpg",180000,60000,4000000),prime=external("Reacher","Prime Video","com.amazon.amazonvideo.livingroom","prime-reacher.jpg",3000000,1020000,3000000);prime.episodeLabel=captureLanguage.equals("en")?"S1 · E2":"T1 · E2";
        ui(()->{try{set(home,"watchGeneration",(Integer)field(home,"watchGeneration")+1);set(home,"watchNext",Arrays.asList(youtube,prime));call("showFilms",new Class[]{});HomeStatusView status=(HomeStatusView)field(home,"headerStatus");set(status,"snapshot",new AmbientWeather.Snapshot(captureLanguage.equals("en")?"Reykjavik · Demo":"Reikiavik · Demo","",4,3,true,System.currentTimeMillis()));status.updateClock();}catch(Exception e){throw new RuntimeException(e);}});
        if(fixture.equals("widgets")){long now=System.currentTimeMillis()/1000;ui(()->VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing(eveningShow,"La 1",now+1800,now+7200))));}
        await(()->{for(ImageView v:(List<ImageView>)field(home,"posterImages"))if(v.getGlobalVisibleRect(new Rect())&&v.getDrawable()==null)return false;return true;});
        if(memorySample){
            // A stable scene before taking screenshots or starting D-pad animations.
            SystemClock.sleep(650);
            sampleCards();
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("loaded_home_pss_kib",Debug.getPss());
            List<View> posters=(List<View>)field(((List<?>)field(home,"shelves")).get(1),"items");
            List<ImageView> pictures=(List<ImageView>)field(home,"posterImages");
            List<View> cards=(List<View>)field(home,"cards");
            android.util.LruCache<?,?> cache=(android.util.LruCache<?,?>)field(field(home,"images"),"images");
            result.putInt("before_cache_kib",cache.size());
            ui(posters.get(0)::requestFocus);
            for(int i=1;i<posters.size();i++){
                key(KeyEvent.KEYCODE_DPAD_RIGHT);
                check(activity.getCurrentFocus()==posters.get(i),"Focus skipped a poster");
            }
            int last=cards.indexOf(posters.get(posters.size()-1));
            await(()->pictures.get(last).getDrawable()!=null);
            SystemClock.sleep(650);
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("end_pss_kib",Debug.getPss());
            result.putInt("end_cache_kib",cache.size());
            int misses=cache.missCount();
            for(int i=posters.size()-2;i>=0;i--)key(KeyEvent.KEYCODE_DPAD_LEFT);
            check(activity.getCurrentFocus()==posters.get(0),"First card not restored");
            int first=cards.indexOf(posters.get(0));
            await(()->pictures.get(first).getDrawable()!=null);
            SystemClock.sleep(650);
            result.putInt("return_cache_misses",cache.missCount()-misses);
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("return_pss_kib",Debug.getPss());
            // Isolate synchronous focus work from display timing and network latency.
            // Warm up both cards, then measure identical changes in one UI turn.
            ui(()->{
                for(int n=0;n<6;n++)check(posters.get(1-n%2).requestFocus(),"Focus warm-up failed");
                long before=Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated"));
                long start=Debug.threadCpuTimeNanos();
                for(int n=0;n<32;n++)check(posters.get(1-n%2).requestFocus(),"Focus move failed");
                result.putLong("focus_cpu_ns",(Debug.threadCpuTimeNanos()-start)/32);
                result.putLong("focus_allocated_bytes",(Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated"))-before)/32);
            });
            // Exercise a longer browsing session without changing the visible shelf.
            // Use 12 fixture files with 40 distinct URLs, five at a time. This
            // measures cache saturation separately from the real D-pad route.
            SystemClock.sleep(500);
            CinemaImages loader=(CinemaImages)field(home,"images");
            for(int page=0;page<8;page++){
                int startIndex=page*5;
                java.util.concurrent.CountDownLatch batch=new java.util.concurrent.CountDownLatch(5);
                ui(()->{
                    for(int i=startIndex;i<startIndex+5;i++){
                        String url="https://vela-fixture.invalid/image/poster-"+(i%12+1)+".jpg?entry="+i;
                        loader.loadTv(url,168,252,b->batch.countDown());
                    }
                });
                check(batch.await(6,java.util.concurrent.TimeUnit.SECONDS),"Poster batch did not finish");
            }
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("saturated_pss_kib",Debug.getPss());
            result.putInt("saturated_cache_kib",cache.size());
            check(cache.size()<=cache.maxSize(),"Artwork cache exceeded budget");
            result.putString("result","PASS populated Home memory sample");
        }else if(fixture.equals("night"))nightChecks();else{
        ui(()->{try{((View)field(home,"play")).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});if(!fixture.equals("before"))compositionChecks();shot("home");
        List<View> cards=(List<View>)field(home,"cards");ui(cards.get(0)::requestFocus);shot("continue");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(activity.getCurrentFocus()==cards.get(1),"Right did not reach the next provider");if(!fixture.equals("before"))check(!((TextView)field(home,"meta")).getText().toString().trim().startsWith("·"),"Empty metadata left a leading separator");shot("youtube");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(activity.getCurrentFocus()==cards.get(2),"Right did not reach Prime Video");shot("prime");
        key(KeyEvent.KEYCODE_DPAD_DOWN);Thread.sleep(250);check(activity.getCurrentFocus()==cards.get(5),"Down skipped matching latest poster");shot("latest");
        key(KeyEvent.KEYCODE_DPAD_UP);check(activity.getCurrentFocus()==cards.get(2),"Up did not return to the resume row");
        ui(()->{try{((List<View>)field(home,"sideButtons")).get(0).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});shot("sidebar");
        }
        if(!memorySample)result.putString("result","PASS native mixed-provider home, original artwork, reserved HTTPS fixture, real D-pad traversal between providers and shelves, sidebar. No personal account or external network.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{shot("failure");}catch(Exception ignored){}}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
}
