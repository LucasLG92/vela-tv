package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Uses Madrid as an explicit test city, restores all personal settings, and never changes home mode. */
public class AndroidWeatherTest extends Instrumentation {
    interface Condition {boolean ready()throws Exception;}
    private Object field(Object owner,String name)throws Exception{if(owner instanceof ScreenActivity)owner=((ScreenActivity)owner).screen;for(Class<?> type=owner.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(owner);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    private void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private void await(Condition condition,String why)throws Exception{
        long end=SystemClock.uptimeMillis()+30_000;
        while(SystemClock.uptimeMillis()<end){boolean[] ready={false};Throwable[] error={null};runOnMainSync(()->{try{ready[0]=condition.ready();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new Exception(error[0]);if(ready[0])return;Thread.sleep(150);}
        throw new AssertionError(why);
    }
    private void restore(SharedPreferences prefs,Map<String,?> saved){
        SharedPreferences.Editor edit=prefs.edit().clear();for(Map.Entry<String,?> e:saved.entrySet()){Object v=e.getValue();if(v instanceof String)edit.putString(e.getKey(),(String)v);else if(v instanceof Boolean)edit.putBoolean(e.getKey(),(Boolean)v);else if(v instanceof Integer)edit.putInt(e.getKey(),(Integer)v);else if(v instanceof Long)edit.putLong(e.getKey(),(Long)v);else if(v instanceof Float)edit.putFloat(e.getKey(),(Float)v);}edit.commit();
    }
    private void screenshot(SettingsActivity activity,Context context,String file)throws Exception{
        Bitmap bitmap=getUiAutomation().takeScreenshot();check(bitmap!=null,"Could not capture native screen");
        try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),file))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}finally{bitmap.recycle();}
    }
    private void infoVisible(AmbientView view)throws Exception{
        await(()->field(view,"weatherSnapshot")!=null,"Live weather never arrived");
        AmbientWeather.Snapshot snapshot=(AmbientWeather.Snapshot)field(view,"weatherSnapshot");check(snapshot.city.equals("Madrid"),"Weather associated with wrong city");
        check(((TextView)field(view,"weatherText")).getText().toString().equals(snapshot.degrees(AmbientWeather.fahrenheit(view.getContext()))+" · "+AmbientWeather.condition(snapshot.code)),"Temperature or localized condition missing");
        check(((TextView)field(view,"clock")).getText().toString().matches("[0-2][0-9]:[0-5][0-9]"),"Clock missing");
        check(((TextView)field(view,"weatherCity")).getText().toString().equals("Madrid"),"City missing");
    }
    private boolean cacheOnly;
    private void automaticFallbackCache(Context c) {
        AmbientWeather.Place city=new AmbientWeather.Place("Madrid","Madrid",40.42,-3.70,"Europe/Madrid");
        String body="{\"current\":{\"temperature_2m\":12,\"weather_code\":3,\"is_day\":1}}";
        AmbientWeather.select(c,city);
        AmbientWeather.prefs(c).edit().putString("cache",body).putString("cacheKey",city.key())
                .putLong("cacheAt",System.currentTimeMillis()).commit();
        SettingsActivity settings=(SettingsActivity)startActivitySync(new Intent(c,SettingsActivity.class)
                .putExtra("fromSetup",true).putExtra("page",9).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Context noProvider=new ContextWrapper(c){
            @Override public Context getApplicationContext(){return this;}
            @Override public Object getSystemService(String name){return LOCATION_SERVICE.equals(name)?null:super.getSystemService(name);}
        };
        try{
            runOnMainSync(()->settings.onRequestPermissionsResult(81,new String[]{AmbientWeather.PERMISSION},
                    new int[]{android.content.pm.PackageManager.PERMISSION_GRANTED}));
            check("auto".equals(AmbientWeather.mode(c)),"Settings did not enable automatic location");
            check(body.equals(AmbientWeather.prefs(c).getString("cache","")),
                    "Enabling automatic location discarded the cached forecast for the fallback city");
            AmbientWeather.Snapshot[] shown={null};
            runOnMainSync(()->{
                AmbientWeather client=new AmbientWeather(noProvider,(snapshot,message)->shown[0]=snapshot);
                try{client.start();}finally{client.close();}
            });
            check(shown[0]!=null&&city.name.equals(shown[0].city)&&shown[0].temperature==12,
                    "Automatic location without a provider did not show the saved Madrid forecast immediately");
        }finally{runOnMainSync(settings::finish);}
    }
    private String value(Object view,String fieldName)throws Exception {
        return ((TextView)field(view,fieldName)).getText().toString();
    }

    private boolean clockIn(AmbientView view,TimeZone zone)throws Exception {
        java.text.SimpleDateFormat time=new java.text.SimpleDateFormat("HH:mm",Ui.locale());
        time.setTimeZone(zone);
        long now=System.currentTimeMillis();
        String shown=value(view,"clock");
        return shown.equals(time.format(new Date(now)))||shown.equals(time.format(new Date(now-1000)));
    }

    private void startClockOnly(AmbientView view)throws Exception {
        TextView clock=(TextView)field(view,"clock");
        Handler timer=(Handler)field(view,"main");
        Runnable minute=(Runnable)field(view,"minute");
        boolean[] painted={false},queued={false};
        android.text.TextWatcher duringPaint=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable text){
                painted[0]=true;
                queued[0]=timer.hasCallbacks(minute);
            }
        };
        runOnMainSync(()->{
            clock.addTextChangedListener(duringPaint);
            try{view.start();}finally{clock.removeTextChangedListener(duringPaint);}
        });
        check(painted[0]&&queued[0],"The next screensaver minute must be queued before painting the clock");
    }

    private void offlineLocationDisplays(Context c)throws Exception {
        SharedPreferences prefs=AmbientWeather.prefs(c);
        SharedPreferences widgets=VelaWidgets.prefs(c);
        Map<String,?> savedWidgets=new HashMap<>(widgets.getAll());
        TimeZone previousZone=TimeZone.getDefault();
        java.net.ProxySelector previousProxy=java.net.ProxySelector.getDefault();
        java.util.concurrent.atomic.AtomicInteger requests=new java.util.concurrent.atomic.AtomicInteger();
        Context noProvider=new ContextWrapper(c){
            @Override public Context getApplicationContext(){return this;}
            @Override public Object getSystemService(String name){return LOCATION_SERVICE.equals(name)?null:super.getSystemService(name);}
        };
        AmbientView[] dream={null};
        VelaWidgets.Strip[] strip={null};
        try{
            java.net.ProxySelector.setDefault(new java.net.ProxySelector(){
                @Override public List<java.net.Proxy> select(java.net.URI uri){
                    if("api.open-meteo.com".equals(uri.getHost())){
                        requests.incrementAndGet();
                        throw new IllegalStateException("Offline forecast fixture");
                    }
                    return previousProxy==null?Collections.singletonList(java.net.Proxy.NO_PROXY):previousProxy.select(uri);
                }
                @Override public void connectFailed(java.net.URI uri,java.net.SocketAddress address,IOException failure){}
            });
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            AmbientPrefs.get(c).edit().putBoolean("info_v2",true).putBoolean("clock",true)
                    .putBoolean("weather",true).putString("style","aerial").commit();
            AmbientWeather.Place city=new AmbientWeather.Place("Kathmandu","Kathmandu",27.72,85.32,"Asia/Kathmandu");
            AmbientWeather.select(c,city);
            String body="{\"timezone\":\"Asia/Kathmandu\",\"current\":{\"temperature_2m\":21,\"weather_code\":0,\"is_day\":1}}";
            prefs.edit().putString("cacheKey",city.key()).putString("cache",body)
                    .putLong("cacheAt",System.currentTimeMillis()).commit();
            runOnMainSync(()->{dream[0]=new AmbientView(c,true);dream[0].start();});
            check(clockIn(dream[0],TimeZone.getTimeZone(city.zone))&&value(dream[0],"weatherText").contains("21 °C"),
                    "Fresh Kathmandu forecast or city clock missing");
            Object client=field(dream[0],"weather"),cached=field(dream[0],"weatherSnapshot");
            int before=requests.get();
            runOnMainSync(()->AmbientWeather.setFahrenheit(c,true));
            await(()->value(dream[0],"weatherText").equals("70 °F · "+AmbientWeather.condition(0)),
                    "Running screensaver did not repaint its cached temperature in Fahrenheit");
            check(field(dream[0],"weather")==client&&field(dream[0],"weatherSnapshot")==cached&&requests.get()==before,
                    "Changing units restarted the screensaver weather client or fetched another forecast");
            runOnMainSync(dream[0]::stop);
            runOnMainSync(dream[0]::start);
            check(value(dream[0],"weatherText").startsWith("70 °F"),"Screensaver forgot the unit on resume");
            runOnMainSync(()->AmbientWeather.setFahrenheit(c,false));
            await(()->value(dream[0],"weatherText").startsWith("21 °C"),"Screensaver did not restore Celsius");
            runOnMainSync(dream[0]::stop);
            prefs.edit().putLong("cacheAt",System.currentTimeMillis()-AmbientWeather.MAX_AGE-1000).commit();
            runOnMainSync(dream[0]::start);
            await(()->value(dream[0],"weatherText").equals(L10n.text("Weather unavailable")),"Expired temperature survived forecast failure");
            List<String> failures=new ArrayList<>();
            if(!clockIn(dream[0],TimeZone.getTimeZone(city.zone)))failures.add("Expired forecast changed the Kathmandu clock to "+value(dream[0],"clock"));
            runOnMainSync(dream[0]::stop);

            AmbientWeather.Place other=new AmbientWeather.Place("Honolulu","Honolulu",21.31,-157.86,"Pacific/Honolulu");
            AmbientWeather.select(c,other);
            runOnMainSync(dream[0]::start);
            await(()->value(dream[0],"weatherText").equals(L10n.text("Weather unavailable")),"Previous city temperature after selecting Honolulu");
            if(!clockIn(dream[0],TimeZone.getTimeZone(other.zone))||!other.name.equals(value(dream[0],"weatherCity"))
                    ||((View)field(dream[0],"weatherIcon")).getVisibility()==View.VISIBLE)failures.add("Offline city change retained the prior clock, city or symbol");
            runOnMainSync(dream[0]::stop);
            AmbientPrefs.get(c).edit().putBoolean("weather",false).commit();
            startClockOnly(dream[0]);
            if(!clockIn(dream[0],TimeZone.getDefault()))failures.add("Clock-only screensaver did not use the TV zone");
            runOnMainSync(dream[0]::stop);
            AmbientPrefs.get(c).edit().putBoolean("weather",true).commit();

            // No manual fallback. The last approximate TV position is recent enough to retry.
            prefs.edit().clear().putString("city","").putString("mode","auto").putString("autoLat","40.42")
                    .putString("autoLon","-3.7").putLong("autoAt",System.currentTimeMillis()).commit();
            VelaWidgets.State chosen=new VelaWidgets.State();chosen.items.add("weather");VelaWidgets.save(c,chosen);
            runOnMainSync(()->{strip[0]=new VelaWidgets.Strip(noProvider);strip[0].start();});
            await(()->L10n.text("Weather unavailable").equals(field(strip[0],"message")),"Automatic forecast never reported the outage");
            if(!value(strip[0],"city").contains(L10n.text("TV location")))failures.add("Known TV location labelled "+value(strip[0],"city"));
            runOnMainSync(()->{strip[0].stop();dream[0]=new AmbientView(noProvider,true);dream[0].start();});
            await(()->value(dream[0],"weatherText").equals(L10n.text("Weather unavailable")),"Ambient automatic forecast never reported the outage");
            if(!value(dream[0],"weatherCity").equals(L10n.text("TV location")))failures.add("Ambient lost the known TV location");
            check(failures.isEmpty(),failures.toString());
        }finally{
            runOnMainSync(()->{if(strip[0]!=null)strip[0].stop();if(dream[0]!=null)dream[0].stop();});
            java.net.ProxySelector.setDefault(previousProxy);TimeZone.setDefault(previousZone);
            restore(widgets,savedWidgets);
        }
    }
    public void onCreate(Bundle args){super.onCreate(args);cacheOnly=args!=null&&"true".equals(args.getString("cache-only"));start();}
    public void onStart(){
        Bundle result=new Bundle();Context c=getTargetContext();Map<String,?> ambient=new HashMap<>(AmbientPrefs.get(c).getAll()),weather=new HashMap<>(AmbientWeather.prefs(c).getAll());SettingsActivity activity=null;
        try{
            AmbientWeather.setFahrenheit(c,false);
            automaticFallbackCache(c);
            if(cacheOnly){
                offlineLocationDisplays(c);
                result.putString("result","PASS offline manual and automatic locations, cached weather, shared temperature unit live repaint without refetch, and screensaver clock on resume.");
                return;
            }
            AmbientPrefs.get(c).edit().clear().commit();check(AmbientPrefs.clock(c)&&AmbientPrefs.weather(c),"Clock/weather not enabled by default");
            AmbientPrefs.get(c).edit().putBoolean("clock",false).commit();check(!AmbientPrefs.clock(c),"Migration overwrote user toggle");
            long now=System.currentTimeMillis();String fixture="{\"timezone\":\"Europe/Madrid\",\"current\":{\"temperature_2m\":-2.4,\"weather_code\":71,\"is_day\":0}}";
            AmbientWeather.Snapshot cold=AmbientWeather.parse(fixture,"Fixture",now);check(cold.degrees().equals("-2 °C")&&!cold.day,"Negative/night parsing failed");
            check(cold.fresh(now+AmbientWeather.FRESH-1)&&!cold.fresh(now+AmbientWeather.FRESH),"Fresh cache expiry failed");check(!cold.usable(now+AmbientWeather.MAX_AGE+1)&&!cold.usable(now-1),"Expired/future weather accepted");
            boolean rejected=false;try{AmbientWeather.parse(fixture.replace("-2.4","null"),"Fixture",now);}catch(Exception expected){rejected=true;}check(rejected,"Missing temperature displayed as real zero");
            check(AmbientWeather.condition(95).equals(L10n.text("Thunderstorm"))&&AmbientWeather.icon(0,false).equals("clear_night"),"Weather symbols incorrect");
            List<AmbientWeather.Place> places=AmbientWeather.search("Madrid");AmbientWeather.Place madrid=null;for(AmbientWeather.Place place:places)if(place.zone.equals("Europe/Madrid")&&place.name.equals("Madrid")){madrid=place;break;}check(madrid!=null,"Real city search failed");
            AmbientWeather.prefs(c).edit().clear().commit();AmbientWeather.select(c,madrid);
            AmbientPrefs.get(c).edit().putString("style","plex").putBoolean("clock",true).putBoolean("weather",true).putBoolean("captions",true).putInt("seconds",120).commit();
            activity=(SettingsActivity)startActivitySync(new Intent(c,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));final SettingsActivity a=activity;
            runOnMainSync(()->a.showPreview());AmbientView plex=(AmbientView)field(a,"preview");
            infoVisible(plex);await(()->{ImageView image=(ImageView)field(plex,"currentPhoto");return image!=null&&image.getAlpha()>.99f;},"Real Plex backdrop missing");
            await(()->((View)field(plex,"caption")).getAlpha()<.01f,"Caption did not disappear after eight seconds");
            check(((View)field(plex,"chrome")).getAlpha()>.99f,"Clock/weather disappeared with title");check(((View)field(plex,"weatherIcon")).getVisibility()==View.VISIBLE,"Weather icon missing");
            screenshot(a,c,"weather-plex.png");AmbientWeather client=(AmbientWeather)field(plex,"weather");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);check(field(plex,"weather")==null&&(Boolean)field(client,"closed"),"Weather client not released");check(((ExecutorService)field(client,"io")).isShutdown(),"Weather executor retained after exit");
            AmbientWeather.prefs(c).edit().putString("mode","auto").commit();
            AmbientPrefs.get(c).edit().putString("style","aerial").putString("theme","landscape").commit();runOnMainSync(()->a.showPreview());AmbientView aerial=(AmbientView)field(a,"preview");
            infoVisible(aerial);await(()->(Boolean)field(aerial,"videoStarted"),"Aerial never rendered");await(()->((View)field(aerial,"caption")).getAlpha()<.01f,"Aerial caption did not disappear");check(((View)field(aerial,"chrome")).getAlpha()>.99f,"Weather vanished on aerial");screenshot(a,c,"weather-aerial.png");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);check(field(aerial,"weather")==null,"Aerial weather retained");
            Object settings=field(a,"view");Method render=settings.getClass().getDeclaredMethod("render",int.class),search=settings.getClass().getDeclaredMethod("searchCities");render.setAccessible(true);search.setAccessible(true);
            runOnMainSync(()->{try{render.invoke(settings,10);((EditText)field(settings,"cityInput")).setText("Madrid");search.invoke(settings);}catch(Exception e){throw new RuntimeException(e);}});
            await(()->!((List<?>)field(settings,"cityResults")).isEmpty(),"Native city search did not show results");
            runOnMainSync(()->{try{((List<View>)field(settings,"rows")).get(1).performClick();}catch(Exception e){throw new RuntimeException(e);}});
            check(AmbientWeather.mode(c).equals("manual")&&AmbientWeather.name(c).equals("Madrid"),"Selecting a search result did not save the city");
            screenshot(a,c,"weather-settings.png");
            // Without a configured location or permission, remain usable and show setup instead of invented data.
            AmbientWeather.prefs(c).edit().clear().putString("mode","auto").commit();
            if(c.checkSelfPermission(AmbientWeather.PERMISSION)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&AmbientWeather.manual(c)==null){
                CountDownLatch updated=new CountDownLatch(1);AmbientWeather[] fallback={null};String[] message={null};runOnMainSync(()->{fallback[0]=new AmbientWeather(c,(snapshot,text)->{message[0]=text;updated.countDown();});fallback[0].start();});check(updated.await(2,TimeUnit.SECONDS)&&message[0].contains("ubicación"),"Permission-free setup fallback failed");runOnMainSync(()->fallback[0].close());
            }
            result.putString("result","PASS defaults, preserved toggles, live native city search and selection, automatic/manual fallback, real weather, invalid/missing data, cache age, persistent clock/weather on Plex and real aerials, and resource cleanup. Madrid was a test city only.");
        }catch(Throwable error){result.putString("error",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){SettingsActivity a=activity;runOnMainSync(()->a.finish());}restore(AmbientPrefs.get(c),ambient);restore(AmbientWeather.prefs(c),weather);finish(result.containsKey("error")?1:-1,result);}
    }
}
