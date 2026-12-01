package tv.vela.launcher;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;

/** Weather only, approximate location, bounded HTTP and a private thirty-minute cache. */
final class AmbientWeather {
    static final String PERMISSION=Manifest.permission.ACCESS_COARSE_LOCATION;
    static final long FRESH=30*60_000L,MAX_AGE=3*60*60_000L;
    interface Listener {void update(Snapshot snapshot,String message);}
    static final class Place {
        final String name,label,zone;final double lat,lon;
        Place(String name,String label,double lat,double lon,String zone){this.name=name;this.label=label;this.lat=round(lat);this.lon=round(lon);this.zone=zone;}
        String key(){return lat+","+lon;}
    }
    private static final class Day {
        final double low,high,rain;
        final int code;
        Day(double low,double high,double rain,int code){
            this.low=low;this.high=high;this.rain=rain;this.code=code;
        }
    }
    static final class ForecastDay {
        final String label;
        private final Day value;
        ForecastDay(String label, Day value){this.label=label;this.value=value;}
        String condition(){return Condition.from(value.code)==Condition.UNKNOWN?"":AmbientWeather.condition(value.code);}
        String low(boolean fahrenheit){return L10n.text("Low temp.")+" "+formatTemperature(value.low,fahrenheit);}
        String high(boolean fahrenheit){return L10n.text("High temp.")+" "+formatTemperature(value.high,fahrenheit);}
        String precipitation(){return value.rain>=0 && value.rain<=100?L10n.text("Precipitation chance")+" "+Math.round(value.rain)+"%":"";}
        String icon(){return AmbientWeather.icon(value.code,true);}
    }
    static final class Snapshot {
        final String city,zone;final double temperature;final int code;final boolean day;final long at;
        private final Map<LocalDate,Day> days;
        Snapshot(String city,String zone,double t,int code,boolean day,long at){
            this(city,zone,t,code,day,at,Collections.emptyMap());
        }
        private Snapshot(String city,String zone,double t,int code,boolean day,long at,Map<LocalDate,Day> days){
            this.city=city;this.zone=zone;temperature=t;this.code=code;this.day=day;this.at=at;this.days=days;
        }
        boolean usable(long now){return now>=at&&now-at<=MAX_AGE;}
        boolean fresh(long now){return now>=at&&now-at<FRESH;}
        String savedAge(long now){
            return String.format(L10n.locale(),L10n.text("Saved %d min ago"),(now-at)/60_000L);
        }
        String compactAge(long now){
            return String.format(L10n.locale(),L10n.text("%d min ago"),(now-at)/60_000L);
        }
        String degrees(){return degrees(false);}
        String degrees(boolean fahrenheit){return formatTemperature(temperature,fahrenheit);}
        List<ForecastDay> forecast(long now){
            if(!usable(now)||days.isEmpty())return Collections.emptyList();
            LocalDate today;
            try{today=Instant.ofEpochMilli(now).atZone(ZoneId.of(zone)).toLocalDate();}
            catch(DateTimeException invalid){return Collections.emptyList();}
            DateTimeFormatter weekday=DateTimeFormatter.ofPattern(
                    android.text.format.DateFormat.getBestDateTimePattern(L10n.locale(),"EEEMMMd"),L10n.locale());
            List<ForecastDay> result=new ArrayList<>(3);
            for(int offset=0;offset<3;offset++){
                LocalDate date=today.plusDays(offset);
                Day value=days.get(date);
                if(value!=null){
                    String label=offset==0?L10n.text("Today"):offset==1?L10n.text("Tomorrow"):weekday.format(date);
                    result.add(new ForecastDay(label,value));
                }
            }
            return result;
        }
    }
    private static String formatTemperature(double celsius,boolean fahrenheit){
        return Math.round(fahrenheit?celsius*9/5+32:celsius)+(fahrenheit?" °F":" °C");
    }
    static boolean fahrenheit(Context c){return prefs(c).getBoolean("fahrenheit",false);}
    static void setFahrenheit(Context c,boolean value){prefs(c).edit().putBoolean("fahrenheit",value).apply();}
    private final Context context;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=new ThreadPoolExecutor(0,1,5,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2),r->{Thread t=new Thread(r,"vela-weather");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private CancellationSignal location;
    private boolean closed,resolved,failed,recovering;
    private Place selected;
    private Snapshot last;
    private final Runnable refresh=this::refresh;
    AmbientWeather(Context c,Listener listener){context=c.getApplicationContext();this.listener=listener;}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("ambient-weather",Context.MODE_PRIVATE);}
    static double round(double n){return Math.round(n*100d)/100d;}
    static Place manual(Context c){
        SharedPreferences p=prefs(c);String name=p.getString("city",Config.CITY).trim();
        try{double lat=Double.parseDouble(p.getString("lat",Config.LATITUDE)),lon=Double.parseDouble(p.getString("lon",Config.LONGITUDE));
            if(!name.isEmpty()&&Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180&&(lat!=0||lon!=0))return new Place(name,name,lat,lon,p.getString("zone",""));
        }catch(Exception ignored){}return null;
    }
    static String mode(Context c){return prefs(c).getString("mode",manual(c)==null?"auto":"manual");}
    static String name(Context c){Place p=manual(c);return "manual".equals(mode(c))&&p!=null?p.name:Ui.tr("Automática","Automatic","Automática");}
    static void select(Context c,Place place){
        SharedPreferences p=prefs(c);
        SharedPreferences.Editor edit=p.edit().putString("mode","manual").putString("city",place.name)
                .putString("lat",Double.toString(place.lat)).putString("lon",Double.toString(place.lon)).putString("zone",place.zone);
        if(!place.key().equals(p.getString("cacheKey","")))edit.remove("cache");
        edit.apply();
    }
    static List<Place> search(String query)throws Exception{
        query=query.trim();if(query.length()<2||query.length()>100)return Collections.emptyList();
        JSONObject body=new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name="+URLEncoder.encode(query,"UTF-8")+"&count=5&language="+Ui.locale().getLanguage()+"&format=json"));
        JSONArray results=body.optJSONArray("results");List<Place> places=new ArrayList<>();
        for(int i=0;results!=null&&i<results.length();i++){
            JSONObject o=results.getJSONObject(i);String name=o.getString("name"),area=o.optString("admin1"),country=o.optString("country");
            String label=name+(area.isEmpty()||area.equals(name)?"":" · "+area)+(country.isEmpty()?"":" · "+country);
            places.add(new Place(name,label,o.getDouble("latitude"),o.getDouble("longitude"),o.optString("timezone")));
        }return places;
    }
    static Snapshot parse(String body,String city,long at)throws Exception{
        JSONObject root=new JSONObject(body),current=root.getJSONObject("current");
        if(current.isNull("temperature_2m"))throw new IOException("Sin temperatura.");
        double t=current.getDouble("temperature_2m");if(!Double.isFinite(t)||t < -100||t > 100)throw new IOException("Temperatura no válida.");
        return new Snapshot(city,root.optString("timezone",""),t,current.getInt("weather_code"),
                current.optInt("is_day",1)==1,at,parseDays(root.optJSONObject("daily")));
    }
    private static Map<LocalDate,Day> parseDays(JSONObject daily){
        if(daily==null)return Collections.emptyMap();
        JSONArray dates=daily.optJSONArray("time"),lows=daily.optJSONArray("temperature_2m_min"),highs=daily.optJSONArray("temperature_2m_max");
        if(dates==null||lows==null||highs==null)return Collections.emptyMap();
        JSONArray rain=daily.optJSONArray("precipitation_probability_max"),codes=daily.optJSONArray("weather_code");
        Map<LocalDate,Day> result=new HashMap<>();
        for(int i=0;i<Math.min(7,dates.length());i++){
            double low=lows.optDouble(i),high=highs.optDouble(i);
            if(!Double.isFinite(low)||!Double.isFinite(high)||low < -100||high > 100||low>high)continue;
            try{
                LocalDate date=LocalDate.parse(dates.optString(i));
                result.putIfAbsent(date,new Day(low,high,rain==null?Double.NaN:rain.optDouble(i),codes==null?-1:codes.optInt(i,-1)));
            }catch(DateTimeException invalid){/* A malformed daily entry does not invalidate current conditions. */}
        }
        return result;
    }
    private enum Condition {
        CLEAR("Clear","sunny","clear_night"),
        MOSTLY_CLEAR("Mostly clear","partly_cloudy_day","partly_cloudy_night"),
        PARTLY_CLOUDY("Partly cloudy","partly_cloudy_day","partly_cloudy_night"),
        CLOUDY("Cloudy","cloud"), FOG("Fog","foggy"), DRIZZLE("Drizzle","rainy"),
        RAIN("Rain","rainy"), SNOW("Snow","snowflake"), STORM("Thunderstorm","thunderstorm"),
        UNKNOWN("Local weather","");

        final String label,dayIcon,nightIcon;
        Condition(String label,String icon){this(label,icon,icon);}
        Condition(String label,String dayIcon,String nightIcon){
            this.label=label;this.dayIcon=dayIcon;this.nightIcon=nightIcon;
        }
        static Condition from(int code){
            switch(code){
                case 0:return CLEAR;
                case 1:return MOSTLY_CLEAR;
                case 2:return PARTLY_CLOUDY;
                case 3:return CLOUDY;
                case 45:case 48:return FOG;
                case 51:case 53:case 55:case 56:case 57:return DRIZZLE;
                case 61:case 63:case 65:case 66:case 67:case 80:case 81:case 82:return RAIN;
                case 71:case 73:case 75:case 77:case 85:case 86:return SNOW;
                case 95:case 96:case 99:return STORM;
                default:return UNKNOWN;
            }
        }
    }
    static String condition(int code){return L10n.text(Condition.from(code).label);}
    static String icon(int code,boolean day){
        Condition condition=Condition.from(code);
        return day?condition.dayIcon:condition.nightIcon;
    }
    static String get(String url)throws Exception{
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();connection.setConnectTimeout(8000);connection.setReadTimeout(8000);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("User-Agent","Vela/1.2.0");
        try{if(connection.getResponseCode()!=200)throw new IOException("Servicio no disponible.");
            try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(out.size()+n>256*1024)throw new IOException("Respuesta demasiado grande.");out.write(b,0,n);}return new String(out.toByteArray(),"UTF-8");
            }
        }finally{connection.disconnect();}
    }
    Place place(){return selected;}
    String zone(){
        if(selected==null)return "";
        return selected.zone.isEmpty()&&last!=null?last.zone:selected.zone;
    }
    void start(){
        if(closed)return;
        if(!"auto".equals(mode(context))){use(manual(context));return;}
        try{
            LocationManager manager=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
            if(Build.VERSION.SDK_INT>=30&&context.checkSelfPermission(PERMISSION)==PackageManager.PERMISSION_GRANTED&&manager!=null&&manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)){
                location=new CancellationSignal();main.postDelayed(()->fallback(),10_000);
                manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER,location,command->main.post(command),fix->{
                    if(closed||resolved)return;
                    if(fix==null){fallback();return;}
                    resolved=true;main.removeCallbacksAndMessages(null);location.cancel();
                    Place p=new Place(L10n.text("TV location"),"",fix.getLatitude(),fix.getLongitude(),"");
                    prefs(context).edit().putString("autoLat",Double.toString(p.lat)).putString("autoLon",Double.toString(p.lon)).putLong("autoAt",System.currentTimeMillis()).apply();use(p);
                });return;
            }
        }catch(SecurityException|IllegalArgumentException ignored){}
        fallback();
    }
    private void fallback(){
        if(closed||resolved)return;resolved=true;if(location!=null)location.cancel();main.removeCallbacksAndMessages(null);
        Place p=manual(context);if(p==null)try{SharedPreferences stored=prefs(context);long age=System.currentTimeMillis()-stored.getLong("autoAt",0);if(age>=0&&age<7*86400_000L)p=new Place(L10n.text("TV location"),"",Double.parseDouble(stored.getString("autoLat","")),Double.parseDouble(stored.getString("autoLon","")),"");}catch(Exception ignored){}
        use(p);
    }
    private void use(Place place){
        if(closed)return;selected=place;
        if(place==null){listener.update(null,Ui.tr("Escolha sua localização nos Ajustes","Choose your location in Settings","Elige tu ubicación en Ajustes"));return;}
        SharedPreferences p=prefs(context);
        if(place.key().equals(p.getString("cacheKey","")))try{last=parse(p.getString("cache",""),place.name,p.getLong("cacheAt",0));}catch(Exception ignored){}
        long now=System.currentTimeMillis();if(last!=null&&last.usable(now))listener.update(last,"");else listener.update(null,L10n.text("Loading weather for ")+place.name+"…");
        if(last!=null&&last.fresh(now)){main.postDelayed(refresh,Math.max(1000,FRESH-(now-last.at)));return;}
        refresh();
    }
    boolean canRetry(){return !closed && failed;}
    boolean recovering(){return recovering;}

    void retry(){
        if(!canRetry())return;
        main.removeCallbacks(refresh);
        refresh();
    }
    private void refresh(){
        if(closed||selected==null)return;
        Place place=selected;
        recovering=failed;
        failed=false;
        if(recovering)listener.update(last!=null && last.usable(System.currentTimeMillis())?last:null,L10n.text("Refreshing…"));
        io.execute(()->{try{
            String body=get("https://api.open-meteo.com/v1/forecast?latitude="+place.lat+"&longitude="+place.lon+"&current=temperature_2m,weather_code,is_day&daily=temperature_2m_min,temperature_2m_max,weather_code,precipitation_probability_max&forecast_days=3&temperature_unit=celsius&timezone=auto");Snapshot snapshot=parse(body,place.name,System.currentTimeMillis());
            main.post(()->{if(closed)return;recovering=false;last=snapshot;prefs(context).edit().putString("cache",body).putString("cacheKey",place.key()).putLong("cacheAt",snapshot.at).apply();listener.update(snapshot,"");main.postDelayed(refresh,FRESH);});
        }catch(Exception ignored){main.post(()->{if(closed)return;recovering=false;failed=true;listener.update(last!=null&&last.usable(System.currentTimeMillis())?last:null,L10n.text("Weather unavailable"));main.postDelayed(refresh,15*60_000L);});}});
    }
    void close(){closed=true;if(location!=null)location.cancel();main.removeCallbacksAndMessages(null);io.shutdownNow();last=null;selected=null;}
}
