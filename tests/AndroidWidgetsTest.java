package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.time.*;
import java.util.concurrent.atomic.AtomicInteger;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ExecutorService;

/** Shared native widget checks on a clean, explicitly selected emulator. No external requests. */
public final class AndroidWidgetsTest extends Instrumentation {
    private Context context;private Activity activity;private String previous,profile,phase="setup";private boolean lite;private final Bundle result=new Bundle();
    private String previousMode,language;
    private boolean nativeResolution;
    private volatile java.util.concurrent.CountDownLatch releaseForecast;
    private final AtomicInteger weatherRequests=new AtomicInteger();
    private Map<String,?> savedWeather;private SharedPreferences weatherPrefs;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready {boolean ready()throws Exception;}
    void await(Ready r)throws Exception{long end=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(r.ready())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    void restore(SharedPreferences p,Map<String,?> values){SharedPreferences.Editor e=p.edit().clear();for(Map.Entry<String,?> v:values.entrySet()){Object o=v.getValue();if(o instanceof String)e.putString(v.getKey(),(String)o);else if(o instanceof Long)e.putLong(v.getKey(),(Long)o);else if(o instanceof Integer)e.putInt(v.getKey(),(Integer)o);else if(o instanceof Boolean)e.putBoolean(v.getKey(),(Boolean)o);else if(o instanceof Set)e.putStringSet(v.getKey(),(Set<String>)o);}e.commit();}
    VelaWidgets.Strip strip()throws Exception{return (VelaWidgets.Strip)(lite?field(activity,"headerWidgets"):field(field(activity,"home"),"headerStatus"));}
    VelaHub hub()throws Exception{return (VelaHub)field(activity,"hub");}
    List<View> controls()throws Exception{return (List<View>)field(hub(),"controls");}
    View card(String id)throws Exception{return (View)((Map<?,?>)field(strip(),"cards")).get(id);}
    void click(int index)throws Exception{View v=controls().get(index);ui(v::requestFocus);key(KeyEvent.KEYCODE_DPAD_CENTER);}
    void shot(String name)throws Exception{Thread.sleep(300);Bitmap b=getUiAutomation().takeScreenshot();check(b!=null&&(nativeResolution||b.getWidth()==3840),"Native 4K required");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"widgets-"+(lite?"lite-":"full-")+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    String temperature()throws Exception{return ((TextView)field(strip(),"temperature")).getText().toString();}

    JSONObject current(String zone,double temp,int code)throws JSONException{
        return new JSONObject().put("timezone",zone).put("current",new JSONObject()
                .put("temperature_2m",temp).put("weather_code",code).put("is_day",1));
    }

    JSONObject daily(String[] dates,Object[] lows,Object[] highs)throws JSONException{
        return new JSONObject().put("time",new JSONArray(Arrays.asList(dates)))
                .put("temperature_2m_min",new JSONArray(Arrays.asList(lows)))
                .put("temperature_2m_max",new JSONArray(Arrays.asList(highs)));
    }

    void seedWeather()throws Exception{
        String zone="Atlantic/Reykjavik";
        LocalDate today=LocalDate.now(ZoneId.of(zone));
        JSONObject days=daily(new String[]{today.toString(),today.plusDays(1).toString(),today.plusDays(2).toString()},
                new Object[]{2,-3,1},new Object[]{10,6,9});
        days.put("weather_code",new JSONArray("[0,71,95]")).put("precipitation_probability_max",new JSONArray("[0,null,87]"));
        AmbientWeather.Place place=new AmbientWeather.Place("Reikiavik · Demo","",64.14,-21.94,zone);
        AmbientWeather.select(context,place);
        weatherPrefs.edit().putString("cacheKey",place.key()).putString("cache",current(zone,4,51).put("daily",days).toString())
                .putLong("cacheAt",System.currentTimeMillis()).commit();
    }

    String forecastText(AmbientWeather.Snapshot snapshot,long now,boolean fahrenheit){
        StringBuilder text=new StringBuilder();
        for(AmbientWeather.ForecastDay day:snapshot.forecast(now)){
            text.append(day.label).append(day.condition()).append(day.low(fahrenheit)).append(day.high(fahrenheit)).append(day.precipitation());
        }
        return text.toString();
    }
    void forecastDates()throws Exception{
        String zone="Pacific/Kiritimati";
        long midnight=Instant.parse("2026-02-28T10:00:00Z").toEpochMilli();
        JSONObject body=current(zone,4.4,51);
        AmbientWeather.Snapshot legacy=AmbientWeather.parse(body.toString(),"Test",midnight);
        check(legacy.degrees().equals("4 °C")&&legacy.degrees(true).equals("40 °F"),"Conversion rounded the source temperature prematurely");
        check(forecastText(legacy,midnight,false).isEmpty(),"Current-only cache fabricated a daily forecast");

        JSONObject days=daily(new String[]{"2026-02-28","2026-03-01","2026-03-02","2026-03-03"},
                new Object[]{1,-3,4,7},new Object[]{5,6,9,10});
        days.put("weather_code",new JSONArray("[95,71,0,45]")).put("precipitation_probability_max",new JSONArray("[99,0,null,84]"));
        body.put("daily",days);
        AmbientWeather.Snapshot forecast=AmbientWeather.parse(body.toString(),"Test",midnight-1);
        String before=forecastText(forecast,midnight-1,false),after=forecastText(forecast,midnight,false),alternate=forecastText(forecast,midnight,true);
        check(before.contains(AmbientWeather.condition(95))&&!before.contains(AmbientWeather.condition(45)),"City-local window before midnight: "+before);
        check(!after.contains(AmbientWeather.condition(95))&&after.contains(AmbientWeather.condition(71))
                &&after.contains(AmbientWeather.condition(0))&&after.contains(AmbientWeather.condition(45)),
                "City-local window after midnight: "+after);
        check(after.replace(" ","").contains("0%")&&after.replace(" ","").contains("84%")
                &&after.chars().filter(ch->ch=='%').count()==2,"Null and zero precipitation became indistinguishable: "+after);
        check(alternate.contains("°F")&&!alternate.contains("°C")&&alternate.contains("27")&&alternate.contains("50"),
                "Daily low/high were not converted to Fahrenheit: "+alternate);
        long later=midnight+4*86400000L;
        check(forecastText(AmbientWeather.parse(body.toString(),"Test",later),later,false).isEmpty(),
                "Outdated dates in a newly received response were relabelled as upcoming");
        check(forecastText(forecast,midnight+AmbientWeather.MAX_AGE,false).isEmpty(),
                "Expired cache displayed a forecast even though the calendar dates still matched");

        for(JSONObject broken:Arrays.asList(
                daily(new String[]{"2026-02-30"},new Object[]{1},new Object[]{2}),
                daily(new String[]{"2026-03-01"},new Object[]{null},new Object[]{2}),
                daily(new String[]{"2026-03-01"},new Object[]{2},new Object[]{"Infinity"}),
                daily(new String[]{"2026-03-01"},new Object[]{7},new Object[]{2}))){
            AmbientWeather.Snapshot snapshot=AmbientWeather.parse(body.put("daily",broken).toString(),"Test",midnight);
            check(forecastText(snapshot,midnight,false).isEmpty()&&snapshot.degrees().equals("4 °C"),
                    "Invalid daily values were displayed or damaged current weather: "+broken);
        }
        JSONObject optional=daily(new String[]{"2026-03-01","2026-03-02"},new Object[]{null,1},new Object[]{8,2});
        String line=forecastText(AmbientWeather.parse(body.put("daily",optional).toString(),"Test",midnight),midnight,false);
        check(line.contains(L10n.text("Tomorrow"))&&!line.contains(L10n.text("Today"))&&line.contains("°C")&&!line.contains("%")&&!line.contains(AmbientWeather.condition(0)),
                "Missing optional weather falsely displayed as clear or dry: "+line);
    }

    boolean windowText(String text){
        AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
        if(root==null)return false;
        try{
            List<AccessibilityNodeInfo> matches=root.findAccessibilityNodeInfosByText(text);
            boolean found=!matches.isEmpty();
            for(AccessibilityNodeInfo node:matches)node.recycle();
            return found;
        }finally{root.recycle();}
    }

    void dialogButton(int which,String text)throws Exception{
        AlertDialog dialog=(AlertDialog)field(strip(),"forecastDialog");
        check(dialog!=null&&dialog.isShowing(),"Missing forecast dialog");
        Button button=dialog.getButton(which);
        check(button.getText().toString().equalsIgnoreCase(text),"Wrong forecast action: "+button.getText());
        await(()->button.hasWindowFocus()&&button.isShown());
        ui(button::requestFocus);
        await(()->button.hasWindowFocus()&&dialog.getCurrentFocus()==button);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    void openWeather()throws Exception{
        await(()->{
            View weather=card("weather");
            if(weather==null||!weather.isAttachedToWindow()||!weather.isShown()||!activity.hasWindowFocus())return false;
            ui(weather::requestFocus);
            return weather==card("weather")&&activity.getCurrentFocus()==weather;
        });
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    void backFromForecast()throws Exception{
        AlertDialog dialog=(AlertDialog)field(strip(),"forecastDialog");
        await(()->dialog!=null&&dialog.isShowing()&&dialog.getWindow().getDecorView().hasWindowFocus());
        key(KeyEvent.KEYCODE_BACK);
    }
    void forecastDialog()throws Exception{
        String title=L10n.text("Weather forecast");
        String[] permissions=context.getPackageManager().getPackageInfo(context.getPackageName(),
                android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
        List<String> requested=permissions==null?Collections.emptyList():Arrays.asList(permissions);
        check(!requested.contains("android.permission.ACCESS_FINE_LOCATION")
                &&!requested.contains("android.permission.ACCESS_BACKGROUND_LOCATION"),"Forecast requested precise or background location");
        int permission=context.checkSelfPermission(AmbientWeather.PERMISSION);
        AmbientWeather client=(AmbientWeather)field(strip(),"weather");
        int requests=weatherRequests.get();
        openWeather();
        await(()->windowText(title)&&windowText("Reikiavik")&&windowText(AmbientWeather.condition(95)));
        AlertDialog panel=(AlertDialog)field(strip(),"forecastDialog");
        check(panel.getCurrentFocus()==panel.getButton(AlertDialog.BUTTON_POSITIVE),"Forecast opened without a visible Close action");
        shot("forecast");
        dialogButton(AlertDialog.BUTTON_NEGATIVE,String.format(L10n.locale(),L10n.text("Show in %s"),"°F"));
        await(()->temperature().equals("39 °F")&&windowText("°C")&&windowText("50"));
        check(AmbientWeather.fahrenheit(context)&&field(strip(),"weather")==client,
                "Unit change lost the active cached forecast");
        backFromForecast();
        await(()->activity.hasWindowFocus()&&activity.getCurrentFocus()==card("weather"));
        check(hub()==null&&weatherRequests.get()==requests,"Opening or reformatting a cached forecast started a fetch or left Home");
        openWeather();
        await(()->windowText(title));
        dialogButton(AlertDialog.BUTTON_NEUTRAL,L10n.text("Weather location"));
        await(()->activity.hasWindowFocus()&&hub()!=null&&hub().page()==VelaHub.WEATHER);
        check(permission==context.checkSelfPermission(AmbientWeather.PERMISSION),"Manual forecast changed location permission");
        key(KeyEvent.KEYCODE_BACK);
        await(()->hub().page()==VelaHub.WIDGETS);
        clickRow("Temperature unit");
        await(()->temperature().equals("4 °C")&&!AmbientWeather.fahrenheit(context));
        check(weatherRequests.get()==requests,"Changing temperature units in Settings refetched weather");
        VelaHub settings=hub();
        ui(settings::close);
        await(()->hub()==null);
    }

    void restartWeather(){
        ui(()->{VelaWidgets.Strip bar=stripUnchecked();bar.stop();bar.start();});
    }
    void recoverWeather()throws Exception{
        for(boolean saved:new boolean[]{true,false}){
            seedWeather();
            long age=saved?50*60_000L:AmbientWeather.MAX_AGE+60_000L;
            weatherPrefs.edit().putLong("cacheAt",System.currentTimeMillis()-age).commit();
            restartWeather();
            AmbientWeather client=(AmbientWeather)field(strip(),"weather");
            await(client::canRetry);
            if(!saved){
                check(temperature().equals(L10n.text("No data")) && !((View)field(strip(),"icon")).isShown(),
                        "No forecast displayed a temperature or weather symbol");
            }
            openWeather();
            await(()->windowText(L10n.text("Try again")));
            AlertDialog panel=(AlertDialog)field(strip(),"forecastDialog");
            Button unit=panel.getButton(AlertDialog.BUTTON_NEGATIVE);
            check(unit.isShown()==saved,"Unit must only be offered when a temperature is visible");
            if(saved){
                String ageLabel=String.format(L10n.locale(),L10n.text("Saved %d min ago"),50);
                check(windowText(ageLabel) && card("weather").getContentDescription().toString().contains(ageLabel)
                        && ((TextView)field(strip(),"city")).getText().toString().equals(String.format(L10n.locale(),L10n.text("%d min ago"),50)),
                        "The age of the saved forecast is missing");
            }
            shot(saved?"saved":"offline");
            Button retry=(Button)field(field(strip(),"forecastView"),"retry");
            int requests=weatherRequests.get();
            java.util.concurrent.CountDownLatch gate=new java.util.concurrent.CountDownLatch(1);
            releaseForecast=gate;
            try{
                if(saved)key(KeyEvent.KEYCODE_DPAD_UP);
                await(()->panel.getCurrentFocus()==retry);
                key(KeyEvent.KEYCODE_DPAD_CENTER);
                await(()->client.recovering() && !retry.isEnabled() && weatherRequests.get()==requests+1);
                ui(client::retry);
                check(weatherRequests.get()==requests+1,"Duplicate retry started another request");
            }finally{gate.countDown();}
            await(()->temperature().equals("9 °C") && !client.recovering() && !client.canRetry());
            check(panel.getCurrentFocus()==panel.getButton(AlertDialog.BUTTON_POSITIVE),"Retry left the remote without a return action");
            check(!retry.isShown() && unit.isShown() && panel.isShowing(),"Recovery lost the forecast or its unit control");
            releaseForecast=null;
            backFromForecast();
            await(()->activity.hasWindowFocus() && activity.getCurrentFocus()==card("weather"));
        }
        seedWeather();restartWeather();
        await(()->temperature().equals("4 °C"));
    }

    void clickRow(String key)throws Exception{
        String title=L10n.text(key);
        for(int i=0;i<controls().size();i++){
            View row=controls().get(i);
            if(row instanceof TextView&&((TextView)row).getText().toString().startsWith(title)){click(i);return;}
        }
        throw new AssertionError("Missing row: "+title);
    }

    void missingCity()throws Exception{
        VelaHub settings=hub();
        if(settings!=null){ui(settings::close);await(()->hub()==null);}
        openWeather();
        await(()->windowText(L10n.text("Daily forecast unavailable."))&&windowText("Bergen"));
        check(!windowText("Reikiavik")&&!windowText(L10n.text("Tomorrow")),"Current-only city displayed another city's forecast");
        backFromForecast();
        await(activity::hasWindowFocus);
        weatherPrefs.edit().clear().putString("city","").putString("mode","manual").commit();
        await(()->field(strip(),"snapshot")==null&&card("weather")!=null
                &&((TextView)field(strip(),"city")).getText().toString().equals(L10n.text("Choose your city")));
        if((Boolean)field(strip(),"ambient")){
            await(()->((View)field(strip(),"city")).getHeight()==72);
            check(((View)field(strip(),"temperature")).getVisibility()==View.GONE,"Empty weather duplicated its title");
            check(card("weather").getContentDescription().toString().contains(L10n.text("Choose your city")),"Missing weather location prompt");
        }
        openWeather();
        await(()->hub()!=null&&hub().page()==VelaHub.WEATHER);
        check(!windowText(L10n.text("Weather forecast")),"Unconfigured location displayed a forecast");
    }

    byte[] weatherResponse(java.net.URL url)throws Exception{
        if(url.getHost().equals("geocoding-api.open-meteo.com")){
            String query=android.net.Uri.parse(url.toString()).getQueryParameter("name");
            if("missing".equals(query))return RefinementHttp.text("{\"results\":[]}");
            if("offline".equals(query))throw new IOException("Offline fixture");
            return RefinementHttp.text("{\"results\":[{\"name\":\"Bergen · Demo\",\"admin1\":\"Vestland\",\"country\":\"Norway\",\"latitude\":60.39,\"longitude\":5.32}]}");
        }
        weatherRequests.incrementAndGet();
        java.util.concurrent.CountDownLatch gate=releaseForecast;
        if(gate!=null){
            check(gate.await(8,java.util.concurrent.TimeUnit.SECONDS),"Timed out waiting for retry");
            return RefinementHttp.text(current("Atlantic/Reykjavik",9,2).toString());
        }
        android.net.Uri uri=android.net.Uri.parse(url.toString());
        String daily=uri.getQueryParameter("daily");
        if("60.39".equals(uri.getQueryParameter("latitude"))&&"5.32".equals(uri.getQueryParameter("longitude"))
                &&daily!=null&&Arrays.asList(daily.split(",")).containsAll(Arrays.asList("temperature_2m_min","temperature_2m_max","weather_code","precipitation_probability_max"))
                &&"3".equals(uri.getQueryParameter("forecast_days")))
            return RefinementHttp.text(current("Europe/Oslo",7,42).toString());
        return null;
    }
    private Bundle arguments;public void onCreate(Bundle b){super.onCreate(b);arguments=b;start();}
    public void onStart(){context=getTargetContext();lite=context.getPackageName().endsWith(".lite");try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        RefinementHttp.install(this::weatherResponse,new HashSet<>(Arrays.asList("geocoding-api.open-meteo.com","api.open-meteo.com")));
        String fixture=arguments.getString("fixture","");
        nativeResolution=fixture.equals("unified-lite")||fixture.equals("unified-full")||fixture.equals("native");
        if(fixture.startsWith("unified-")){
            previousMode=VelaEdition.prefs(context).getString("mode","");
            VelaEdition.select(context,fixture.substring("unified-".length()));
        }
        lite=VelaEdition.lite(context);
        Ui.init(context);language=L10n.choice();
        previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Widgets · Demo");VelaWorkspace.select(context,profile);L10n.choose(context,arguments.getString("language","es"));Ui.init(context);weatherPrefs=AmbientWeather.prefs(context);savedWeather=new HashMap<>(weatherPrefs.getAll());weatherPrefs.edit().clear().commit();check(!AmbientWeather.fahrenheit(context),"Clean installs must default to Celsius");seedWeather();
        phase="forecast calendar and data";forecastDates();
        VelaWidgets.State s=VelaWidgets.read(context);s.items.clear();s.items.addAll(Arrays.asList("clock","weather","programme","shortcut"));s.format=1;s.shortcut="apps";VelaWidgets.save(context,s);check(!VelaWidgets.toggle(context,"date")&&VelaWidgets.read(context).items.size()==4,"A fifth widget overflowed the header");
        long now=System.currentTimeMillis()/1000;VelaShows.prefs(context).edit().putString("rules","[\"Cine de noche\"]").putString("airings",new JSONArray().put(new JSONObject().put("title","Cine de noche").put("channel","La 1").put("start",now+1800).put("end",now+7200)).toString()).commit();
        String cls="tv.vela.launcher."+(lite?"LiteHomeActivity":"HomeActivity");activity=startActivitySync(new Intent().setClassName(context,cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));await(()->strip()!=null&&field(strip(),"snapshot")!=null);
        phase="native-header";await(()->{Object refresh=field(activity,"programmes");return refresh==null||field(refresh,"job")==null||((java.util.concurrent.Future<?>)field(refresh,"job")).isDone();});ui(()->{VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing("Cine de noche","La 1",now+1800,now+7200)));});check(((Map<?,?>)field(strip(),"cards")).size()==4,"Header did not render the selected widgets");check(((TextView)field(strip(),"temperature")).getText().toString().equals("4 °C"),"Cached weather did not reach the header");check(!((View)((Map<?,?>)field(strip(),"details")).get("clock")).isShown(),"Clock still shows a subtitle");TextView clockOnly=(TextView)field(strip(),"clock");check(clockOnly.getTop()==0&&clockOnly.getHeight()==72,"Clock is not centred in its existing card");View parent=(View)strip().getParent();check(strip().getRight()<=parent.getWidth(),"Widget strip leaves its canvas");List<View> cards=new ArrayList<>((Collection<View>)((Map<?,?>)field(strip(),"cards")).values());for(int i=1;i<cards.size();i++)check(cards.get(i-1).getRight()<cards.get(i).getLeft(),"Widget cards overlap");
        if((Boolean)field(strip(),"ambient")){
            LinearLayout line=(LinearLayout)field(strip(),"line");
            check(line.getShowDividers()==LinearLayout.SHOW_DIVIDER_MIDDLE,"Missing quiet header separators");
            for(View v:cards)check((v.getBackground()!=null)==v.hasFocus(),"Only the active widget should have a plate");
        }
        phase="programme widget invalidation";
        SharedPreferences.OnSharedPreferenceChangeListener observer=(SharedPreferences.OnSharedPreferenceChangeListener)field(strip(),"showsChanged");
        TextView headerClock=(TextView)field(strip(),"clock");
        AtomicInteger edits=new AtomicInteger();
        android.text.TextWatcher changes=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){edits.incrementAndGet();}
            public void afterTextChanged(android.text.Editable text){}
        };
        ui(()->{
            headerClock.addTextChangedListener(changes);
            try{
                for(String key:Arrays.asList("posted-airings","scan","guide"))observer.onSharedPreferenceChanged(null,key);
                check(edits.get()==0,"Guide housekeeping triggered redundant widget work");
                observer.onSharedPreferenceChanged(null,"rules");
                observer.onSharedPreferenceChanged(null,"airings");
                check(edits.get()==2,"Changing followed programmes or the schedule did not refresh the clock");
            }finally{headerClock.removeTextChangedListener(changes);}
        });
        phase="reselecting the current city while offline";
        AmbientWeather.Place sameCity=AmbientWeather.manual(context);
        ui(()->{
            AmbientWeather.select(context,sameCity);
            VelaWidgets.Strip header=stripUnchecked();
            header.stop();
            header.start();
        });
        check(((TextView)field(strip(),"temperature")).getText().toString().equals("4 °C"),
                "Reselecting the same city discarded its cached temperature");
        check(AmbientWeather.condition(1).equals(L10n.text("Mostly clear")),"Screensaver lost the selected language");
        check(card("weather").getContentDescription().toString().endsWith(L10n.text("Drizzle")),"Header announced the wrong weather condition");
        check(AmbientWeather.condition(42).equals(L10n.text("Local weather"))&&AmbientWeather.icon(42,true).isEmpty(),"Unknown weather was shown as rain");
        phase="forecast remote actions";forecastDialog();
        phase="offline forecast and retry";recoverWeather();
        ui(()->VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing("Cine de noche","La 1",now+1800,now+7200))));
        cards=new ArrayList<>((Collection<View>)((Map<?,?>)field(strip(),"cards")).values());
        if(!lite){View play=(View)field(field(activity,"home"),"play");ui(play::requestFocus);key(KeyEvent.KEYCODE_DPAD_UP);check(activity.getCurrentFocus()==card("clock"),"Up cannot reach the header");}else ui(()->stripUnchecked().focusFirst());
        for(int i=1;i<cards.size();i++){key(KeyEvent.KEYCODE_DPAD_RIGHT);check(activity.getCurrentFocus()==cards.get(i),"Right skipped a widget");}shot("home");key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->lite?(Integer)field(activity,"section")==2:field(field(activity,"home"),"panels")!=null);shot("apps");
        phase="programme-action";View programme=card("programme");ui(programme::requestFocus);key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->hub()!=null&&((TextView)field(hub(),"heading")).getText().toString().equals("Cine de noche"));shot("programme");key(KeyEvent.KEYCODE_BACK);
        phase="settings";ui(()->((VelaHub.Owner)activity).tools(VelaHub.WIDGETS));await(()->hub()!=null&&hub().page()==VelaHub.WIDGETS);shot("settings");
        click(2);check(VelaWidgets.read(context).items.size()==4&&((TextView)field(hub(),"status")).getText().toString().contains(L10n.text("Hide a widget before adding another.")),"Settings did not explain the selection limit");
        AmbientWeather old=(AmbientWeather)field(strip(),"weather");click(1);await(()->field(strip(),"weather")==null);if(old!=null)check(((ExecutorService)field(old,"io")).isShutdown(),"Hidden weather retained its worker");click(2);check(VelaWidgets.read(context).has("date"),"Date cannot replace another widget");shot("date");click(2);click(1);await(()->field(strip(),"weather")!=null);AmbientWeather client=(AmbientWeather)field(strip(),"weather");clickRow("Clock format");check(VelaWidgets.read(context).format==2,"Clock format not saved");TextView clock=(TextView)field(strip(),"clock");check(clock.getLayout().getEllipsisCount(0)==0,"Twelve-hour clock clipped its time");check(field(strip(),"weather")==client,"Clock formatting recreated the weather client");
        String startTime=new java.text.SimpleDateFormat("h:mm a",Ui.locale()).format(new Date((now+1800)*1000));
        check(card("programme").getContentDescription().toString().contains(startTime+" · La 1"),"Next programme ignored the selected clock format");
        phase="order";clickRow("Widget order");View first=controls().get(0);ui(first::requestFocus);key(KeyEvent.KEYCODE_DPAD_RIGHT);check(VelaWidgets.read(context).items.get(1).equals("clock"),"Widget ordering did not move the selected module");key(KeyEvent.KEYCODE_BACK);
        ui(()->((VelaHub.Owner)activity).tools(VelaHub.WEATHER));await(()->hub()!=null&&hub().page()==VelaHub.WEATHER);EditText input=(EditText)field(hub(),"input");
        for(String query:new String[]{"B","missing","offline"}){
            String expected=query.equals("B")?"Enter at least two characters.":query.equals("missing")
                    ?"No results. Try a city name or add the country.":"Search failed. Check your connection and try again.";
            ui(()->input.setText(query));click(1);
            await(()->((TextView)field(hub(),"status")).getText().toString().equals(L10n.text(expected)));
            check(input.hasFocus()&&query.contentEquals(input.getText()),"City search lost the query or remote focus");
        }
        ui(()->input.setText("Bergen"));click(1);await(()->controls().size()==3&&field(hub(),"input")==null);click(0);await(()->AmbientWeather.name(context).contains("Bergen"));await(()->((TextView)field(strip(),"temperature")).getText().toString().equals("7 °C"));check(((View)field(strip(),"icon")).getVisibility()==View.GONE&&card("weather").getContentDescription().toString().endsWith(L10n.text("Local weather")),"Unknown weather kept the previous icon or description");
        shot("location");
        phase="profiles-and-portability";VelaWidgets.State saved=VelaWidgets.read(context);ui(()->{VelaWidgets.State none=new VelaWidgets.State();VelaWidgets.save(context,none);});await(()->strip().getVisibility()==View.GONE&&field(strip(),"weather")==null);ui(()->VelaWidgets.save(context,saved));await(()->strip().getVisibility()==View.VISIBLE);String snapshot=VelaWorkspace.snapshot(context).toString();check(snapshot.contains("vela-widgets")&&!snapshot.contains("Bergen")&&!snapshot.contains("60.39")&&!snapshot.contains("ambient-weather"),"Widget choices were omitted or the private location entered a backup");JSONObject portable=VelaWorkspace.read(new ByteArrayInputStream(snapshot.getBytes(java.nio.charset.StandardCharsets.UTF_8)));VelaWidgets.prefs(context).edit().clear().commit();VelaWorkspace.apply(context,portable,false);check(VelaWidgets.read(context).items.equals(saved.items),"Widget choices did not survive backup validation and restore");phase="switching profiles while the header is active";
        String other=VelaWorkspace.create(context,"Other widgets");
        try{
            VelaWorkspace.select(context,other);
            await(()->card("programme")==null);
            VelaWidgets.State otherWidgets=new VelaWidgets.State();
            otherWidgets.items.add("programme");
            VelaWidgets.save(context,otherWidgets);
            await(()->card("programme")!=null&&card("clock")==null);
            VelaShows.toggle(context,"Other show");
            ui(()->VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing("Other show","Demo",now+3600,now+7200))));
            await(()->card("programme").getContentDescription().toString().contains("Other show"));
        }finally{
            VelaWorkspace.select(context,profile);
            VelaWorkspace.delete(context,other);
        }
        await(()->card("clock")!=null&&card("programme")!=null&&!card("programme").getContentDescription().toString().contains("Other show"));
        boolean rejected=false;try{VelaWidgets.validate(new JSONObject("{\"items\":[\"account-token\"],\"format\":0,\"shortcut\":\"apps\"}"));}catch(JSONException expected){rejected=true;}check(rejected,"Unknown imported widget type accepted");
        phase="missing city";missingCity();
        result.putString("result","PASS cached three-day forecast, local midnight rollover, partial/legacy data, Celsius/Fahrenheit in dialog and settings without refetch, remote Back and location setup, shared native widgets, four-module limit, real remote header navigation, themed selection, hidden weather worker shutdown, clock format without weather restart, ordering, synthetic city search and weather, profile isolation and credential-free portable choices. No physical device or external network.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{shot("failure");}catch(Exception ignored){}}finally{try{if(activity!=null)ui(activity::finish);if(savedWeather!=null)restore(weatherPrefs,savedWeather);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(language!=null)L10n.choose(context,language);if(previousMode!=null){if(previousMode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,previousMode);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
    VelaWidgets.Strip stripUnchecked(){try{return strip();}catch(Exception e){throw new RuntimeException(e);}}
}
