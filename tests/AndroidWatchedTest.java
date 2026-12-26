package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.cert.Certificate;
import java.lang.reflect.*;
import java.util.*;

/** Disposable emulator only. Intercepts HTTPS in this test process; never contacts a Plex account. */
public final class AndroidWatchedTest extends Instrumentation {
    private volatile int writes,stage;
    private volatile boolean reject;
    private volatile String writtenKey="";
    private CinemaHomeView home;
    private HomeActivity activity;
    private void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private Object field(Object o,String n)throws Exception{if(o instanceof ScreenActivity)o=((ScreenActivity)o).screen;for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(n);}
    private void set(Object o,String n,Object value)throws Exception{if(o instanceof ScreenActivity)o=((ScreenActivity)o).screen;for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(n);f.setAccessible(true);f.set(o,value);return;}catch(NoSuchFieldException next){}throw new NoSuchFieldException(n);}
    private void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    private interface Ready{boolean ready()throws Exception;}
    private void await(Ready ready,String why)throws Exception{long end=SystemClock.uptimeMillis()+15000;while(SystemClock.uptimeMillis()<end){boolean[] ok={false};ui(()->{try{ok[0]=ready.ready();}catch(Exception e){throw new RuntimeException(e);}});if(ok[0])return;Thread.sleep(50);}throw new AssertionError(why);}
    private List<PlexClient.Film> queue()throws Exception{return (List<PlexClient.Film>)field(home,"resumeQueue");}
    private View play()throws Exception{return (View)field(home,"play");}
    private boolean menu()throws Exception{return ((View)field(home,"overlay")).getVisibility()==View.VISIBLE;}
    private void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    private void hold()throws Exception{
        View action=play();
        check(action.hasFocus(),"Resume lost primary focus before holding OK");
        long time=SystemClock.uptimeMillis();
        sendKeySync(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
        Thread.sleep(ViewConfiguration.getLongPressTimeout()+200);waitForIdleSync();
        check(menu(),"Held OK did not show watched actions");
        sendKeySync(new KeyEvent(time,SystemClock.uptimeMillis(),KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,1));
        sendKeySync(new KeyEvent(time,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
        waitForIdleSync();
    }
    private void restore(SharedPreferences p,Map<String,?> values){SharedPreferences.Editor e=p.edit().clear();for(Map.Entry<String,?> v:values.entrySet()){Object x=v.getValue();if(x instanceof String)e.putString(v.getKey(),(String)x);else if(x instanceof Boolean)e.putBoolean(v.getKey(),(Boolean)x);else if(x instanceof Integer)e.putInt(v.getKey(),(Integer)x);else if(x instanceof Long)e.putLong(v.getKey(),(Long)x);else if(x instanceof Float)e.putFloat(v.getKey(),(Float)x);else if(x instanceof Set)e.putStringSet(v.getKey(),new HashSet<>((Set<String>)x));}e.commit();}
    private String feed(){return "{\"MediaContainer\":{\"Metadata\":[{\"ratingKey\":\""+(101+stage)+"\",\"type\":\"episode\",\"grandparentRatingKey\":\"100\",\"grandparentTitle\":\"Serie de prueba\",\"title\":\"Episodio\",\"parentIndex\":1,\"index\":"+(1+stage)+",\"duration\":2700000,\"viewOffset\":"+(stage==0?600000:0)+"}]}}";}
    private final class FakeHttps extends HttpsURLConnection {
        private String response="{}";private int status=-1;
        FakeHttps(URL url){super(url);}
        public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
        public String getCipherSuite(){return "test";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode()throws IOException{
            if(status!=-1)return status;if(!url.getHost().equals("vela-fixture.invalid"))throw new IOException("External network disabled in this test");status=200;
            if(url.getPath().equals("/:/scrobble")){
                check(getRequestMethod().equals("PUT"),"Plex watched action must use PUT");check("fixture-session".equals(getRequestProperty("X-Plex-Token")),"Wrong watched account header");check(url.getQuery().equals("identifier=com.plexapp.plugins.library&key="+(101+stage)),"Wrong watched item or token leaked into URL");writes++;writtenKey=String.valueOf(101+stage);try{Thread.sleep(250);}catch(InterruptedException e){throw new InterruptedIOException();}if(reject)status=503;else stage++;
            }else if(url.getPath().equals("/hubs/continueWatching"))response=feed();else if(url.getPath().equals("/hubs"))response="{\"MediaContainer\":{\"Hub\":[]}}";else if(url.getPath().equals("/library/recentlyAdded"))response="{\"MediaContainer\":{\"Metadata\":[]}}";
            return status;
        }
        public InputStream getInputStream()throws IOException{getResponseCode();return new ByteArrayInputStream(response.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    }
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){Context c=getTargetContext();Bundle result=new Bundle();Map<SharedPreferences,Map<String,?>> saved=new LinkedHashMap<>();
        try{
            check(TestEmulator.running(this),"Clean emulator required");
            Locale.setDefault(new Locale("es","ES"));L10n.choose(c,"es");PlexClient plex=new PlexClient(c);check(!plex.connected()&&!new JellyfinClient(c).connected(),"Refusing a personal library");
            for(SharedPreferences p:new SharedPreferences[]{VelaLayout.prefs(c),plex.prefs,JellyfinClient.prefs(c),c.getSharedPreferences("library",0),Updates.prefs(c),Personalization.prefs(c),Visuals.prefs(c),SidebarApps.prefs(c),AmbientWeather.prefs(c)})saved.put(p,new HashMap<>(p.getAll()));
            VelaLayout.save(c,new org.json.JSONObject().put("hero","night").put("appResume",false));
            URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL url){return new FakeHttps(url);}}:null);
            plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverId","fixture").putString("serverToken","fixture-session").putString("serverName","Plex Demo").commit();LibraryClient.activate(c,"Plex");c.getSharedPreferences("updates",0).edit().putBoolean("automatic",false).commit();Personalization.prepare(c);Personalization.complete(c);
            List<PlexClient.Film> before=plex.library();check(before.size()==1&&!before.get(0).nextEpisode,"Initial resume fixture missing");int cache=Visuals.cacheKb(c);
            activity=(HomeActivity)startActivitySync(new Intent(c,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");
            await(()->queue().size()==1&&play().hasFocus()&&activity.hasWindowFocus(),"Resume-only Home did not focus Play");
            check(((List<?>)field(home,"cards")).isEmpty()&&((List<?>)field(home,"shelves")).isEmpty(),"Resume-only Home repeated the queue as a shelf");
            check(queue().get(0).key.equals("101")&&field(home,"selected")==queue().get(0),"Resume-only Home selected the wrong episode");
            check(!((View)field(home,"link")).isShown()&&!((View)field(home,"detailsButton")).isShown(),"Expanded resume still shows secondary buttons");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check(play().hasFocus()&&field(home,"selected")==queue().get(0),"Right escaped the single-entry resume queue");
            key(KeyEvent.KEYCODE_DPAD_DOWN);check(play().hasFocus(),"Down left Play with no posters to focus");
            View first=play();hold();check(writes==0&&menu(),"Initial held release submitted a watched action");key(KeyEvent.KEYCODE_BACK);check(!menu()&&activity.getCurrentFocus()==first&&writes==0,"Cancel modified state or lost focus");
            hold();key(KeyEvent.KEYCODE_DPAD_CENTER);key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!((Boolean)field(home,"watchedBusy"))&&!menu()&&stage==1,"Watched action did not complete");check(writes==1&&writtenKey.equals("101"),"Repeated OK wrote twice or marked an entire series");
            List<PlexClient.Film> entries=queue();
            check(entries.size()==1&&entries.get(0).key.equals("102")&&entries.get(0).nextEpisode,"Next episode did not replace the watched episode");
            check(field(home,"selected")==entries.get(0)&&play().hasFocus(),"Next episode was not selected for playback");
            check(plex.cached().get(0).key.equals("102"),"Cache resurrected the watched episode");
            reject=true;hold();key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!((Boolean)field(home,"watchedBusy")),"Failed write did not finish");check(menu()&&stage==1&&writes==2&&((TextView)field(home,"watchedStatus")).getText().toString().contains("confirmar"),"Failed write removed the item or claimed success");key(KeyEvent.KEYCODE_BACK);
            hold();plex.prefs.edit().putString("serverId","changed-account").commit();key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!((Boolean)field(home,"watchedBusy")),"Account switch guard hung");check(writes==2,"Menu sent a watched action after an account switch");key(KeyEvent.KEYCODE_BACK);plex.prefs.edit().putString("serverId","fixture").commit();
            PlexClient.Film external=new PlexClient.Film();external.key="watchnext:test";external.type="video";external.title="Vídeo de otra app";external.provider="YouTube";external.packageName=TvSuggestions.YOUTUBE;external.tvSource=true;external.continuing=true;external.thumb="";external.art="";external.summary="";external.meta="";
            VelaLayout.save(c,new org.json.JSONObject().put("hero","night"));
            ui(()->{try{set(home,"films",Collections.emptyList());set(home,"watchNext",Collections.singletonList(external));Method render=home.getClass().getDeclaredMethod("showFilms");render.setAccessible(true);render.invoke(home);}catch(Exception e){throw new RuntimeException(e);}});
            check(queue().size()==1&&field(home,"selected")==external,"Watch Next item missing from the hero");
            check(!((View)field(home,"remainingTime")).isShown()&&!((View)field(home,"heroProgress")).isShown(),"Unknown duration inherited the previous provider's progress");
            hold();check(field(home,"watchedMark")==null&&writes==2,"Unsupported app offered a fake server watched action");key(KeyEvent.KEYCODE_BACK);check(Visuals.cacheKb(c)==cache,"Watched actions increased the image budget");
            hold();
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            check(((TextView)activity.getCurrentFocus()).getText().toString().contains(L10n.text("Hide from Continue watching")),"Watch Next dismissal missing from details");
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->field(activity,"hub")!=null&&field(field(activity,"hub"),"homeEditor")!=null,"Resume action did not open the Home editor");
            check(writes==2,"Editing Home modified a provider");
            result.putString("result","PASS native Home editor shortcut, held OK and repeat/release guard, cancel/focus, single per-episode Plex PUT with token header, immediate next episode/cache, failed write, account switch isolation, unsupported app honesty and unchanged image budget. No Plex account contacted.");
        }catch(Throwable error){result.putString("error",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null)ui(()->activity.finish());for(Map.Entry<SharedPreferences,Map<String,?>> entry:saved.entrySet())restore(entry.getKey(),entry.getValue());}
        finish(result.containsKey("error")?1:-1,result);
    }
}
