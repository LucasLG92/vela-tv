package tv.vela.launcher;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.*;

/** Small profile-owned header modules. No widget provider or independent clock timer. */
final class VelaWidgets {
    static final List<String> TYPES=Collections.unmodifiableList(Arrays.asList("clock","weather","date","programme","shortcut","playing"));
    static final int LIMIT=4;
    static final List<String> DESTINATIONS=Collections.unmodifiableList(Arrays.asList("apps","inputs","tv",VelaConnectionSettings.BLUETOOTH,VelaConnectionSettings.WIFI));
    private static boolean validTarget(String value){
        return VelaPinnedShortcut.TARGET.equals(value)||DESTINATIONS.contains(value)||(value.length()<=259&&value.matches("app:[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+"));
    }
    static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"vela-widgets");}
    static final class State {
        final List<String> items=new ArrayList<>();String shortcut="apps";int format;
        boolean has(String id){return items.contains(id);}
    }
    static State read(Context c){
        State state=new State();String raw=prefs(c).getString("document","");
        if(raw.isEmpty()){if(!VelaEdition.lite(c)||VelaWorkspace.prefs(c,"lite_home").getBoolean("show_clock",true))state.items.add("clock");if(!VelaEdition.lite(c))state.items.add("weather");return state;}
        try{if(raw.length()>2048)throw new JSONException("Widget settings too large");JSONObject j=new JSONObject(raw);JSONArray a=j.optJSONArray("items");for(int i=0;a!=null&&i<Math.min(16,a.length())&&state.items.size()<LIMIT;i++){String id=a.optString(i);if(TYPES.contains(id)&&!state.has(id))state.items.add(id);}state.format=Math.max(0,Math.min(2,j.optInt("format")));String shortcut=j.optString("shortcut");if(validTarget(shortcut))state.shortcut=shortcut;}catch(JSONException|ClassCastException invalid){state.items.clear();state.items.add("clock");}return state;
    }
    static void validate(JSONObject j)throws JSONException{
        if(j.length()>3)throw new JSONException("Unknown widget settings");for(Iterator<String> keys=j.keys();keys.hasNext();)if(!Arrays.asList("items","format","shortcut").contains(keys.next()))throw new JSONException("Unknown widget key");JSONArray a=j.getJSONArray("items");if(a.length()>LIMIT)throw new JSONException("Too many widgets");Set<String> seen=new HashSet<>();for(int i=0;i<a.length();i++)if(!TYPES.contains(a.getString(i))||!seen.add(a.getString(i)))throw new JSONException("Invalid widget");int format=j.optInt("format",0);if(format<0||format>2||!validTarget(j.optString("shortcut","apps")))throw new JSONException("Invalid widget option");
    }
    static void save(Context c,State state){
        write(prefs(c).edit(),state);
    }
    static boolean write(SharedPreferences.Editor editor,State state){
        try{
            JSONObject j=new JSONObject().put("items",new JSONArray(state.items)).put("format",state.format).put("shortcut",state.shortcut);
            return editor.putString("document",j.toString()).commit();
        }catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    static boolean toggle(Context c,String id){if(!TYPES.contains(id))return false;State s=read(c);if(!s.items.remove(id)){if(s.items.size()==LIMIT)return false;s.items.add(id);}save(c,s);return true;}
    static void move(Context c,String id,int delta){State s=read(c);int from=s.items.indexOf(id),to=from+delta;if(from>=0&&to>=0&&to<s.items.size()){Collections.swap(s.items,from,to);save(c,s);}}
    static VelaShows.Airing next(Context c){VelaShows.Airing next=null;long now=System.currentTimeMillis()/1000;for(VelaShows.Airing p:VelaShows.cached(c))if(p.start>=now&&(next==null||p.start<next.start))next=p;return next;}
    static String label(String id){return L10n.text(id.equals("clock")?"Clock":id.equals("weather")?"Weather":id.equals("date")?"Date":id.equals("programme")?"Next programme":id.equals("playing")?"Now playing":"Quick access");}
    static String target(Context context,String id){
        if(VelaConnectionSettings.isTarget(id))return VelaConnectionSettings.label(id);
        if(VelaPinnedShortcut.TARGET.equals(id)){
            VelaPinnedShortcut pin=VelaPinnedShortcut.read(context);
            return pin==null?L10n.text("Pinned shortcut"):pin.display(pin.resolve(context));
        }
        if(id.startsWith("app:")){
            LiteCatalog.App app=LiteCatalog.app(context,id.substring(4));
            return app==null?L10n.text("Choose application"):app.title;
        }
        return L10n.text(id.equals("inputs")?"HDMI inputs":id.equals("tv")?"Live TV":"Apps");
    }
    static String format(int choice){return L10n.text(choice==1?"24-hour":choice==2?"12-hour":"System");}
    static String detail(String id){return L10n.text(id.equals("clock")?"Your television's local time":id.equals("weather")?"Current temperature and your chosen city":id.equals("date")?"The day and date at a glance":id.equals("programme")?"Your next followed programme from the cached guide":id.equals("playing")?"Identify and control media playing in other apps":"Open an app, TV, an HDMI input, Bluetooth or Wi-Fi");}

    static class Strip extends FrameLayout {
        interface Host {void activate(String id);void focused();void navigation();}
        private Host host;private View down;private final LinearLayout line;
        private final Map<String,FrameLayout> cards=new LinkedHashMap<>();
        private final Map<String,TextView> values=new HashMap<>(),details=new HashMap<>();
        private final Map<String,ImageView> icons=new HashMap<>();
        private State state;private TextView clock,temperature,city;private ImageView icon;
        private AmbientWeather weather;private AmbientWeather.Snapshot snapshot;private String symbol="",message="",signature="";
        private AlertDialog forecastDialog;
        private VelaForecastView forecastView;
        private VelaNowPlaying playback;
        private boolean shortcutAppIcon;
        private LauncherApps watchedShortcuts;
        private final LauncherApps.Callback shortcutChanges=new LauncherApps.Callback(){
            public void onShortcutsChanged(String pkg,List<ShortcutInfo> changes,UserHandle user){
                if(android.os.Process.myUserHandle().equals(user))packageChanged(pkg);
            }
            public void onPackageAdded(String pkg,UserHandle user){}
            public void onPackageRemoved(String pkg,UserHandle user){}
            public void onPackageChanged(String pkg,UserHandle user){}
            public void onPackagesAvailable(String[] pkgs,UserHandle user,boolean replacing){}
            public void onPackagesUnavailable(String[] pkgs,UserHandle user,boolean replacing){}
        };
        private void watchShortcuts(boolean enabled){
            if(enabled==(watchedShortcuts!=null))return;
            if(enabled){
                LauncherApps apps=getContext().getSystemService(LauncherApps.class);
                try{apps.registerCallback(shortcutChanges,main);watchedShortcuts=apps;}
                catch(SecurityException unavailable){}
            }else{
                watchedShortcuts.unregisterCallback(shortcutChanges);watchedShortcuts=null;
            }
        }
        private boolean active,ambient;private SharedPreferences selectedPrefs,showsPrefs;
        private final Handler main=new Handler(Looper.getMainLooper());
        private final Runnable redraw=()->{if(active)refresh();};
        private void queueRefresh(){main.removeCallbacks(redraw);main.post(redraw);}
        private final SharedPreferences.OnSharedPreferenceChangeListener selectionChanged=(p,k)->queueRefresh();
        private final SharedPreferences.OnSharedPreferenceChangeListener profileChanged=(p,k)->{if("active".equals(k)){closeForecast();queueRefresh();}};
        private final Runnable weatherRestart=()->{if(active&&state.has("weather")){stopWeather();startWeather();}};
        private final SharedPreferences.OnSharedPreferenceChangeListener weatherChanged=(p,k)->{if("fahrenheit".equals(k)){if(active)updateClock();return;}if(Arrays.asList("mode","city","lat","lon","zone").contains(k)){closeForecast();main.removeCallbacks(weatherRestart);main.postDelayed(weatherRestart,60);}};
        private final SharedPreferences.OnSharedPreferenceChangeListener showsChanged=(p,k)->{
            if(active&&state.has("programme")&&(k==null||"airings".equals(k)||"rules".equals(k)))updateClock();
        };
        Strip(Context c){super(c);setFocusable(false);setClipChildren(false);line=new LinearLayout(c);line.setOrientation(LinearLayout.HORIZONTAL);line.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);addView(line,new LayoutParams(-2,72,Gravity.RIGHT));refresh();}
        private void dividers(){
            // Share the existing gaps. Even the widest four widgets must fit alongside the guide.
            if(ambient&&cards.size()>1){
                GradientDrawable seam=VelaTheme.shape(0x4AF4F6F4,1);
                seam.setSize(2,34);
                line.setDividerDrawable(seam);
                line.setDividerPadding(19);
                line.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            }else{
                line.setShowDividers(LinearLayout.SHOW_DIVIDER_NONE);
                line.setDividerDrawable(null);
            }
        }
        void ambient(boolean enabled){
            if(ambient==enabled)return;
            ambient=enabled;
            dividers();
            for(FrameLayout card:cards.values())card.setBackground(background(card.hasFocus()));
            updateWeather();
        }
        private Drawable background(boolean focused){
            if(ambient&&!focused)return null;
            return plate(focused);
        }
        void host(Host value){host=value;}
        void replaceReturnTarget(View parent,View fallback){
            if(down!=null&&down.getParent()==parent)returnTo(fallback);
        }
        void returnTo(View view){down=view;for(FrameLayout card:cards.values())card.setNextFocusDownId(view.getId());}
        boolean focusFirst(){if(cards.isEmpty())return false;cards.values().iterator().next().requestFocus();return true;}
        private TextView text(int size,int color){TextView v=new TextView(getContext());v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);v.setTypeface(Ui.medium);v.setTextColor(color);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
        private void put(FrameLayout parent,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
        private GradientDrawable plate(boolean focus){GradientDrawable d=new GradientDrawable();d.setColor(focus?VelaTheme.pearl(VelaReading.accent(getContext())):0xEB202123);d.setCornerRadius(VelaTheme.CONTROL_RADIUS);return d;}
        private void icon(ImageView image,String name){try(InputStream in=getContext().getAssets().open("symbols/"+name+".png")){image.setImageDrawable(Drawable.createFromStream(in,null));}catch(java.io.IOException ignored){image.setImageDrawable(null);}}
        private void refresh(){
            if(active)bindProfile();
            State next=read(getContext());String key=VelaWorkspace.active(getContext())+next.items+next.shortcut+next.format;
            if(!key.equals(signature)){
                closePlayback();
                boolean wasFocused=hasFocus();signature=key;state=next;line.removeAllViews();cards.clear();values.clear();details.clear();icons.clear();clock=null;temperature=null;city=null;icon=null;symbol="";
                for(String id:state.items){
                    int width=id.equals("clock")?180:id.equals("weather")?224:id.equals("date")?184:id.equals("programme")?300:id.equals("playing")?260:208;
                    FrameLayout card=new FrameLayout(getContext());card.setId(View.generateViewId());card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);card.setBackground(background(false));
                    LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(width,72);if(!cards.isEmpty())bounds.leftMargin=10;line.addView(card,bounds);cards.put(id,card);
                    boolean weatherCard=id.equals("weather"),withIcon=weatherCard||id.equals("programme")||id.equals("shortcut");int inset=weatherCard?66:withIcon?52:18,detailInset=weatherCard?inset:18;
                    TextView value=text(id.equals("clock")?32:weatherCard?26:20,VelaTheme.WHITE),detail=text(weatherCard?16:15,VelaTheme.SECONDARY);put(card,value,inset,10,width-inset-16,32);put(card,detail,detailInset,44,width-detailInset-(weatherCard?16:18),20);values.put(id,value);details.put(id,detail);
                    if(withIcon){ImageView image=new ImageView(getContext());image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setColorFilter(VelaTheme.WHITE);put(card,image,18,weatherCard?18:16,weatherCard?36:24,weatherCard?36:24);icons.put(id,image);if(id.equals("programme"))icon(image,"bell");}
                    if(id.equals("clock")){clock=value;clock.setTypeface(Ui.displaySemibold);clock.setLetterSpacing(-.015f);clock.setFontFeatureSettings("tnum");clock.setGravity(Gravity.CENTER);clock.setHorizontallyScrolling(false);clock.setAutoSizeTextTypeUniformWithConfiguration(20,Math.round(32*VelaReading.scale(getContext())),1,TypedValue.COMPLEX_UNIT_PX);FrameLayout.LayoutParams clockBounds=(FrameLayout.LayoutParams)clock.getLayoutParams();clockBounds.topMargin=0;clockBounds.height=72;clock.setLayoutParams(clockBounds);detail.setVisibility(GONE);}if(id.equals("weather")){temperature=value;temperature.setTypeface(Ui.displaySemibold);city=detail;icon=icons.get(id);}
                    card.setOnClickListener(v->{
                        if(host==null)return;
                        if(id.equals("playing")&&playback!=null)playback.open();
                        else if(id.equals("weather")&&weather!=null&&weather.place()!=null)openForecast();
                        else if(id.equals("shortcut")&&VelaPinnedShortcut.TARGET.equals(state.shortcut)){
                            VelaPinnedShortcut pin=VelaPinnedShortcut.read(getContext());
                            if(pin==null||!pin.open(getContext())){
                                Toast.makeText(getContext(),L10n.text("Shortcut unavailable"),Toast.LENGTH_SHORT).show();
                                host.activate("widgetTarget");
                            }
                        }else if(id.equals("shortcut")&&VelaConnectionSettings.isTarget(state.shortcut)){
                            VelaConnectionSettings.open(getContext(),state.shortcut);
                        }else if(id.equals("shortcut")&&state.shortcut.startsWith("app:"))openShortcutApp();
                        else host.activate(id.equals("shortcut")?state.shortcut:id);
                    });
                    card.setOnFocusChangeListener((v,f)->{card.setBackground(background(f));value.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);detail.setTextColor(f?VelaTheme.INK:VelaTheme.SECONDARY);if(icons.get(id)!=null&&!(id.equals("shortcut")&&shortcutAppIcon))icons.get(id).setColorFilter(f?VelaTheme.INK:VelaTheme.WHITE);if(f&&host!=null)host.focused();});
                    card.setOnKeyListener((v,k,e)->{if(k==KeyEvent.KEYCODE_DPAD_UP)return true;if(k==KeyEvent.KEYCODE_DPAD_DOWN){if(e.getAction()==KeyEvent.ACTION_DOWN&&(down==null||!down.isShown()||!down.requestFocus())&&host!=null)host.navigation();return true;}if(k==KeyEvent.KEYCODE_DPAD_LEFT&&cards.values().iterator().next()==v&&host!=null){if(e.getAction()==KeyEvent.ACTION_DOWN)host.navigation();return true;}return false;});
                }
                dividers();
                List<FrameLayout> ordered=new ArrayList<>(cards.values());for(int i=0;i<ordered.size();i++){FrameLayout card=ordered.get(i);card.setNextFocusRightId(ordered.get(Math.min(i+1,ordered.size()-1)).getId());if(i>0)card.setNextFocusLeftId(ordered.get(i-1).getId());if(down!=null)card.setNextFocusDownId(down.getId());}
                if(wasFocused&&!focusFirst()&&down!=null)down.requestFocus();
            }
            if(active&&state.has("playing")){
                if(playback==null)playback=new VelaNowPlaying(getContext(),(app,detail)->{
                    values.get("playing").setText(app);
                    details.get("playing").setText(detail);
                    cards.get("playing").setContentDescription(label("playing")+", "+app+", "+detail);
                });
                playback.refresh();
            }
            if(active&&state.has("weather")){if(weather==null)startWeather();}else stopWeather();setVisibility(cards.isEmpty()?GONE:VISIBLE);updateShortcut();updateClock();
        }
        private void updateShortcut(){
            boolean pinned=state.has("shortcut")&&VelaPinnedShortcut.TARGET.equals(state.shortcut);
            watchShortcuts(pinned&&active);
            if(!state.has("shortcut"))return;
            Context context=getContext();
            String action=state.shortcut;
            LiteCatalog.App app=action.startsWith("app:")?LiteCatalog.app(context,action.substring(4)):null;
            VelaPinnedShortcut pin=pinned?VelaPinnedShortcut.read(context):null;
            ShortcutInfo info=pin==null?null:pin.resolve(context);
            String name=pinned?(pin==null?L10n.text("Pinned shortcut"):pin.display(info)):app!=null?app.title:action.startsWith("app:")?L10n.text("Choose application"):target(context,action);
            TextView detail=details.get("shortcut");
            values.get("shortcut").setText(name);
            detail.setText(L10n.text(pinned&&(pin==null||(info!=null?!info.isEnabled():context.getSystemService(LauncherApps.class).hasShortcutHostPermission()))?"Shortcut unavailable":
                    app==null&&action.startsWith("app:")?"App unavailable":"Quick access"));
            FrameLayout card=cards.get("shortcut");
            card.setContentDescription(label("shortcut")+", "+name+", "+detail.getText());
            ImageView image=icons.get("shortcut");
            shortcutAppIcon=false;
            if(app!=null)try{
                image.setImageDrawable(context.getPackageManager().getActivityIcon(app.component));
                image.clearColorFilter();
                shortcutAppIcon=true;
            }catch(android.content.pm.PackageManager.NameNotFoundException removed){}
            if(info!=null)try{
                Drawable drawable=context.getSystemService(LauncherApps.class).getShortcutIconDrawable(info,context.getResources().getDisplayMetrics().densityDpi);
                if(drawable!=null){image.setImageDrawable(drawable);image.clearColorFilter();shortcutAppIcon=true;}
            }catch(RuntimeException unavailable){}
            if(!shortcutAppIcon){
                if(VelaConnectionSettings.isTarget(action))
                    image.setImageResource(VelaConnectionSettings.BLUETOOTH.equals(action)?R.drawable.shortcut_bluetooth:R.drawable.shortcut_wifi);
                else icon(image,action.equals("inputs")?"hdmi":action.equals("tv")?"live_tv":"apps");
                image.setColorFilter(card.hasFocus()?VelaTheme.INK:VelaTheme.WHITE);
            }
        }
        void packageChanged(String pkg){
            if(!active||!state.has("shortcut"))return;
            VelaPinnedShortcut pin=VelaPinnedShortcut.TARGET.equals(state.shortcut)?VelaPinnedShortcut.read(getContext()):null;
            if(state.shortcut.equals("app:"+pkg)||(pin!=null&&pin.pkg.equals(pkg)))updateShortcut();
        }
        private void openShortcutApp(){
            LiteCatalog.App app=LiteCatalog.app(getContext(),state.shortcut.substring(4));
            if(app!=null)try{
                getContext().startActivity(app.intent());
                return;
            }catch(ActivityNotFoundException|SecurityException unavailable){}
            host.activate("chooseApp");
        }
        private void bindProfile(){
            SharedPreferences next=prefs(getContext());
            if(next==selectedPrefs)return;
            unbindProfile();
            selectedPrefs=next;
            showsPrefs=VelaShows.prefs(getContext());
            selectedPrefs.registerOnSharedPreferenceChangeListener(selectionChanged);
            showsPrefs.registerOnSharedPreferenceChangeListener(showsChanged);
        }
        private void unbindProfile(){
            if(selectedPrefs!=null)selectedPrefs.unregisterOnSharedPreferenceChangeListener(selectionChanged);
            if(showsPrefs!=null)showsPrefs.unregisterOnSharedPreferenceChangeListener(showsChanged);
            selectedPrefs=null;showsPrefs=null;
        }
        void start(){
            if(!active){
                active=true;
                VelaWorkspace.registry(getContext()).registerOnSharedPreferenceChangeListener(profileChanged);
                AmbientWeather.prefs(getContext()).registerOnSharedPreferenceChangeListener(weatherChanged);
            }
            refresh();
        }
        private void startWeather(){
            if(weather!=null||!active||!state.has("weather"))return;
            message="";
            weather=new AmbientWeather(getContext(),(value,status)->{
                if(!active||!state.has("weather"))return;
                snapshot=value;message=status;updateClock();
            });
            weather.start();
            if(snapshot==null&&message.isEmpty())updateClock();
        }
        private void stopWeather(){closeForecast();if(weather!=null){weather.close();weather=null;}snapshot=null;symbol="";if(icon!=null)icon.setImageDrawable(null);}
        void updateClock(){
            if(state==null)return;
            Date now=new Date();
            boolean twentyFour=state.format==1||state.format==0&&android.text.format.DateFormat.is24HourFormat(getContext());
            SimpleDateFormat time=new SimpleDateFormat(twentyFour?"HH:mm":"h:mm a",Ui.locale());
            if(clock!=null)clock.setText(time.format(now));
            if(state.has("date")){values.get("date").setText(new SimpleDateFormat("EEEE",Ui.locale()).format(now));details.get("date").setText(new SimpleDateFormat("d MMMM",Ui.locale()).format(now));}
            if(state.has("programme")){
                VelaShows.Airing next=next(getContext());
                values.get("programme").setText(next==null?L10n.text("Upcoming"):next.title);
                details.get("programme").setText(next==null?L10n.text("Follow programmes in the guide"):time.format(new Date(next.start*1000))+" · "+next.channel);
            }
            updateWeather();
            updateForecast();
            for(String id:cards.keySet()){
                String detail=details.get(id).getText().toString();
                if(id.equals("weather") && snapshot!=null && snapshot.usable(now.getTime())){
                    detail=snapshot.city;
                    if(!snapshot.fresh(now.getTime()))detail+=", "+snapshot.savedAge(now.getTime());
                    detail+=", "+AmbientWeather.condition(snapshot.code);
                }
                CharSequence value=values.get(id).getText();
                String name=label(id);
                String reading=name.contentEquals(value)?name:name+", "+value;
                cards.get(id).setContentDescription(detail.isEmpty()?reading:reading+", "+detail);
            }
        }
        private void updateWeather(){
            if(temperature==null)return;long now=System.currentTimeMillis();
            if(snapshot!=null&&snapshot.usable(now)){
                cityPrompt(false);
                temperature.setText(snapshot.degrees(AmbientWeather.fahrenheit(getContext())));
                city.setText(snapshot.fresh(now)?snapshot.city:snapshot.compactAge(now));
                weatherSymbol(AmbientWeather.icon(snapshot.code,snapshot.day));
            }else{
                AmbientWeather.Place place=weather==null?null:weather.place();
                boolean loading=weather!=null && (weather.recovering()||message.isEmpty()
                        ||message.startsWith(L10n.text("Loading weather for ")));
                cityPrompt(ambient&&place==null&&!loading);
                temperature.setText(L10n.text(place!=null && !loading?"No data":"Weather"));
                city.setText(place!=null?place.name:loading?L10n.text("Loading weather…"):L10n.text("Choose your city"));
                weatherSymbol("");
            }
        }
        // Keep the weather action reachable with no empty reading or two-line setup prompt.
        private void cityPrompt(boolean prompt){
            if((temperature.getVisibility()==GONE)==prompt)return;
            temperature.setVisibility(prompt?GONE:VISIBLE);
            LayoutParams params=(LayoutParams)city.getLayoutParams();
            params.topMargin=prompt?0:44;
            params.height=prompt?72:20;
            city.setLayoutParams(params);
            city.setTextSize(TypedValue.COMPLEX_UNIT_PX,prompt?21:16);
        }
        private void weatherSymbol(String name){
            boolean visible=!name.isEmpty();
            if(visible && !name.equals(symbol))icon(icon,name);
            symbol=name;
            icon.setVisibility(visible?VISIBLE:GONE);
            int inset=visible?66:18;
            weatherInset(temperature,inset);
            weatherInset(city,inset);
        }
        private void weatherInset(TextView view,int inset){
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)view.getLayoutParams();
            if(p.leftMargin==inset)return;
            p.width+=p.leftMargin-inset;
            p.leftMargin=inset;
            view.setLayoutParams(p);
        }
        private void openForecast(){
            if(forecastDialog!=null)return;
            Context context=getContext();
            forecastView=new VelaForecastView(context,()->{if(weather!=null)weather.retry();});
            AlertDialog.Builder builder=new AlertDialog.Builder(context).setTitle(L10n.text("Weather forecast"))
                    .setView(forecastView).setPositiveButton(L10n.text("Close"),null)
                    .setNeutralButton(L10n.text("Weather location"),(d,which)->host.activate("weather"));
            boolean editable=!VelaSessions.blocked(context);
            if(editable)builder.setNegativeButton(nextUnitLabel(AmbientWeather.fahrenheit(context)),null);
            AlertDialog dialog=builder.create();
            forecastDialog=dialog;
            dialog.setOnDismissListener(d->{if(forecastDialog==dialog){forecastDialog=null;forecastView=null;}});
            dialog.show();
            Window window=dialog.getWindow();
            if(window!=null){
                int width=Math.round(Math.min(context.getResources().getConfiguration().screenWidthDp-32,820)
                        *context.getResources().getDisplayMetrics().density);
                window.setLayout(width,WindowManager.LayoutParams.WRAP_CONTENT);
            }
            if(editable)dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
                if(!VelaSessions.blocked(context))AmbientWeather.setFahrenheit(context,!AmbientWeather.fahrenheit(context));
            });
            updateForecast();
            boolean noData=snapshot==null || !snapshot.usable(System.currentTimeMillis());
            View initial=noData && weather.canRetry()?forecastView.retryAction():dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            initial.setFocusedByDefault(true);
            initial.requestFocus();
            initial.post(()->{
                if(forecastDialog==dialog && (dialog.getCurrentFocus()==null || dialog.getCurrentFocus()==forecastView))
                    initial.requestFocus();
            });
        }
        private String nextUnitLabel(boolean fahrenheit){
            return String.format(L10n.locale(),L10n.text("Show in %s"),fahrenheit?"°C":"°F");
        }
        private void closeForecast(){
            if(forecastDialog!=null){forecastDialog.dismiss();forecastDialog=null;forecastView=null;}
        }
        private void updateForecast(){
            if(forecastDialog==null||!forecastDialog.isShowing()||weather==null||weather.place()==null)return;
            long now=System.currentTimeMillis();
            boolean fahrenheit=AmbientWeather.fahrenheit(getContext());
            boolean retryHadFocus=forecastView.retryFocused();
            forecastView.showWeather(weather.place().name,snapshot,message.isEmpty()?L10n.text("Weather unavailable"):message,now,fahrenheit,weather.canRetry(),weather.recovering());
            Button unit=forecastDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if(unit!=null){
                unit.setVisibility(!VelaSessions.blocked(getContext()) && snapshot!=null && snapshot.usable(now)?VISIBLE:GONE);
                unit.setText(nextUnitLabel(fahrenheit));
            }
            if(retryHadFocus && !weather.canRetry())forecastDialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
        }
        private void closePlayback(){
            if(playback!=null){playback.close();playback=null;}
        }
        void stop(){
            closePlayback();
            watchShortcuts(false);
            active=false;
            unbindProfile();
            VelaWorkspace.registry(getContext()).unregisterOnSharedPreferenceChangeListener(profileChanged);
            AmbientWeather.prefs(getContext()).unregisterOnSharedPreferenceChangeListener(weatherChanged);
            main.removeCallbacksAndMessages(null);
            stopWeather();
        }
    }
}
