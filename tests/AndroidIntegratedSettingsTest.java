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
import org.json.JSONObject;

/** Real Home navigation, isolated demo accounts, native remote input and no system configuration writes. */
public final class AndroidIntegratedSettingsTest extends Instrumentation {
    private HomeActivity activity;
    private volatile HomeActivity created;
    private String phase="setup";
    private int separateScreens,captures;
    public static final class Home extends HomeActivity {@Override PlexClient createPlexClient(){return new DemoPlex(this);}}
    static final class DemoPlex extends PlexClient {
        DemoPlex(Context c){super(c);}
        @Override JSONObject createPin()throws Exception{return new JSONObject().put("id",1).put("code","DEMO").put("expiresIn",900);}
        @Override boolean checkPin(long id,String code){return false;}
    }
    @Override public Activity newActivity(ClassLoader cl,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{
        if(name.equals(HomeActivity.class.getName())){created=new Home();return created;}
        if(name.equals(SettingsActivity.class.getName())||name.equals(UpdatesActivity.class.getName())||name.equals(PlexLinkActivity.class.getName())||name.equals(JellyfinLinkActivity.class.getName())||name.equals(XtreamLinkActivity.class.getName())||name.equals(SetupActivity.class.getName())||name.equals(LiveTvActivity.class.getName()))separateScreens++;
        return super.newActivity(cl,name,intent);
    }
    Object field(Object target,String name)throws Exception{for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    interface Ready{boolean ready()throws Exception;}
    void await(Ready ready,String why)throws Exception{long end=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(ready.ready())return;Thread.sleep(100);}throw new AssertionError(why);}
    void click(View view){ui(view::requestFocus);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();}
    void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    HomeScreenHost panels(Object home)throws Exception{return (HomeScreenHost)field(home,"panels");}
    List<View> rows(HomeScreenHost host)throws Exception{return (List<View>)field(field(host.screen,"view"),"rows");}
    View labeled(List<? extends View> candidates,String title){
        for(View view:candidates){
            String label=view.getContentDescription()==null?"":view.getContentDescription().toString();
            if(view.isShown()&&(label.equals(title)||label.startsWith(title+", ")
                    ||view instanceof TextView&&title.contentEquals(((TextView)view).getText())))return view;
        }
        throw new AssertionError("Visible control missing: "+title);
    }
    void option(HomeScreenHost host,String title)throws Exception{click(labeled(rows(host),title));}
    void verifyAccountLinks(HomeScreenHost host)throws Exception{
        String[] links={Ui.tr("Biblioteca do início","Home library","Biblioteca de Inicio"),
                Ui.tr("TV em direto","Live TV","TV en directo"),
                Ui.tr("Outros aplicativos","Other apps","Otras aplicaciones"),"YouTube","Plex"};
        int[] pages={21,22,11,3,15};
        Object view=field(host.screen,"view");
        for(int i=0;i<links.length;i++){
            option(host,links[i]);
            check((Integer)field(view,"page")==pages[i],"Account link opened the wrong page: "+links[i]);
            key(KeyEvent.KEYCODE_BACK);
            check((Integer)field(view,"page")==14&&labeled(rows(host),links[i]).hasFocus(),
                    "Back did not restore the account link: "+links[i]);
        }
        option(host,Ui.tr("TV em direto","Live TV","TV en directo"));
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_BACK);
        View[] rail=(View[])field(view,"categories");
        check(rail[0].hasFocus(),"Selecting TV from its own category reused a stale Accounts link");
    }
    void verifyResume(HomeScreenHost host)throws Exception{
        category(host,Ui.tr("Televisão","Television","Televisión"));
        View buffer=labeled(rows(host),L10n.text("Buffering profile"));
        ui(()->{buffer.requestFocus();host.pause();host.resume();});
        check(buffer.hasFocus()&&buffer.isAttachedToWindow(),"Unchanged TV options lost focus or were rebuilt");
        boolean guide=LiveTvData.guideView(activity);
        try{
            ui(()->{host.pause();LiveTvData.guideView(activity,!guide);host.resume();});
            View refreshed=labeled(rows(host),L10n.text("Buffering profile"));
            check(refreshed!=buffer&&refreshed.hasFocus(),"Changed TV options did not restore the selected control");
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            View rail=activity.getCurrentFocus();
            ui(()->{host.pause();LiveTvData.guideView(activity,guide);host.resume();});
            check(rail!=null&&rail.hasFocus(),"Refreshing the panel stole category focus");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check(labeled(rows(host),L10n.text("Buffering profile")).hasFocus(),"Category forgot its option");
        }finally{LiveTvData.guideView(activity,guide);}
    }
    void category(HomeScreenHost host,String title)throws Exception{
        View[] rail=(View[])field(field(host.screen,"view"),"categories");
        View target=labeled(Arrays.asList(rail),title);
        ui(target::requestFocus);key(KeyEvent.KEYCODE_DPAD_RIGHT);
    }
    void captureSettings(Object view,int page,String name)throws Exception{ui(()->{try{Method render=view.getClass().getDeclaredMethod("render",int.class);render.setAccessible(true);render.invoke(view,page);View[] rail=(View[])field(view,"categories");Method category=view.getClass().getDeclaredMethod("categoryFor",int.class);category.setAccessible(true);rail[(Integer)category.invoke(view,page)].requestFocus();}catch(Exception e){throw new RuntimeException(e);}});capture(name);}
    void capture(String name)throws Exception{Thread.sleep(350);Bitmap shot=getUiAutomation().takeScreenshot();check(shot!=null&&shot.getWidth()==3840&&shot.getHeight()==2160,"Native 4K capture required");try(OutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),"integrated-"+name+".png"))){shot.compress(Bitmap.CompressFormat.PNG,100,out);}finally{shot.recycle();}captures++;}
    void restore(SharedPreferences prefs,Map<String,?> saved){SharedPreferences.Editor e=prefs.edit().clear();for(Map.Entry<String,?> entry:saved.entrySet()){Object v=entry.getValue();String k=entry.getKey();if(v instanceof String)e.putString(k,(String)v);else if(v instanceof Integer)e.putInt(k,(Integer)v);else if(v instanceof Long)e.putLong(k,(Long)v);else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);else if(v instanceof Float)e.putFloat(k,(Float)v);else if(v instanceof Set)e.putStringSet(k,new HashSet<>((Set<String>)v));}e.commit();}
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){Bundle result=new Bundle();Context c=getTargetContext();Map<SharedPreferences,Map<String,?>> saved=new LinkedHashMap<>();List<ActivityMonitor> monitors=new ArrayList<>();try{
        check(TestEmulator.running(this),"Owned clean emulator required");check(!new PlexClient(c).connected()&&!new JellyfinClient(c).connected()&&!new XtreamClient(c).connected(),"Personal accounts must not be used");
        for(SharedPreferences p:new SharedPreferences[]{VelaEdition.prefs(c),Personalization.prefs(c),SidebarApps.prefs(c),Visuals.prefs(c),AmbientPrefs.get(c),AmbientWeather.prefs(c),VelaWidgets.prefs(c),Updates.prefs(c),LiveTvData.prefs(c)})saved.put(p,new HashMap<>(p.getAll()));
        if(!VelaWidgets.read(c).has("clock"))VelaWidgets.prefs(c).edit()
                .putString("document",new JSONObject().put("items",new org.json.JSONArray().put("clock")).toString()).commit();
        VelaEdition.prefs(c).edit().putString("mode","full").commit();
        Personalization.prepare(c);
        Personalization.complete(c);Updates.prefs(c).edit().putBoolean("automatic",false).putBoolean("download",false).commit();AmbientWeather.select(c,new AmbientWeather.Place("Reikiavik · Demo","",64.15,-21.94,"Atlantic/Reykjavik"));
        List<String> apps=new ArrayList<>();apps.add(SidebarApps.YOUTUBE);for(String p:SidebarApps.slots(c))if(!p.equals(SidebarApps.YOUTUBE)&&SidebarApps.launchable(c,p)&&apps.size()<3)apps.add(p);SidebarApps.prefs(c).edit().putString("slots",new org.json.JSONArray(apps).toString()).commit();
        activity=(HomeActivity)startActivitySync(new Intent(c,HomeActivity.class).putExtra("velaEntry","settings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));await(activity::hasWindowFocus,"Home window missing");CinemaHomeView home=(CinemaHomeView)field(activity,"home");Object sidebar=field(home,"sidebar"),header=field(home,"headerStatus");List<View> side=(List<View>)field(home,"sideButtons");
        phase="pinned-apps";List<View> pinned=(List<View>)field(home,"appButtons");
        for(int i=0;i<apps.size();i++){Intent intent=HomeApps.launchIntent(c.getPackageManager(),apps.get(i));check(intent!=null&&intent.getComponent()!=null,"Fixture application missing");ActivityMonitor monitor=addMonitor(intent.getComponent().getClassName(),new ActivityResult(Activity.RESULT_CANCELED,null),true);monitors.add(monitor);click(pinned.get(i));check(monitor.getHits()==1,"OK did not directly launch the pinned application");removeMonitor(monitor);}
        ui(()->pinned.get(0).requestFocus());key(KeyEvent.KEYCODE_DPAD_RIGHT);check((Integer)field(home,"filter")==3&&panels(home)==null,"Right did not keep YouTube content inside Home");check(activity.hasWindowFocus(),"YouTube preview opened another application");
        phase="settings";click(labeled(side,L10n.text("Settings")));HomeScreenHost host=panels(home);check(host!=null&&host.screen instanceof SettingsScreen,"Settings did not mount in Home");check(field(home,"sidebar")==sidebar&&field(home,"headerStatus")==header&&field(home,"heroBitmap")==null,"Settings replaced shared chrome or retained hidden artwork");check(activity.getCurrentFocus()!=null&&activity.getCurrentFocus().isShown(),"Settings content has no visible focus");capture("01-ajustes");
        phase="settings-resume";verifyResume(host);
        phase="settings-shortcuts";
        ui(()->pinned.get(0).requestFocus());
        long pressed=SystemClock.uptimeMillis();
        sendKeySync(new KeyEvent(pressed,pressed,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
        await(()->field(home,"menuPackage")!=null,"Held OK did not open app actions inside Settings");
        sendKeySync(new KeyEvent(pressed,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
        waitForIdleSync();check(field(home,"menuPackage")!=null,"Long OK did not open app actions inside Settings");key(KeyEvent.KEYCODE_BACK);check(field(home,"menuPackage")==null&&host.screen instanceof SettingsScreen,"Shortcut Back changed the settings page");ui(()->labeled(side,L10n.text("Settings")).requestFocus());key(KeyEvent.KEYCODE_DPAD_RIGHT);
        phase="inline-preview";AmbientPrefs.get(c).edit().putString("style","plex").commit();category(host,Ui.tr("Protetor de tela","Screensaver","Salvapantallas"));SettingsScreen previewScreen=(SettingsScreen)host.screen;option(host,L10n.text("Preview"));check(field(previewScreen,"preview")!=null&&host.fullscreen()&&((View)sidebar).getVisibility()==View.GONE&&((View)header).getVisibility()==View.GONE&&!(Boolean)field(header,"active"),"Screensaver preview state: preview="+(field(previewScreen,"preview")!=null)+", fullscreen="+host.fullscreen()+", sidebar="+((View)sidebar).getVisibility()+", widgets="+((View)header).getVisibility());key(KeyEvent.KEYCODE_BACK);check(field(previewScreen,"preview")==null&&!host.fullscreen()&&((View)sidebar).isShown()&&((View)header).isShown()&&(Boolean)field(header,"active"),"Preview did not restore shared navigation and active widgets");key(KeyEvent.KEYCODE_BACK);
        SettingsScreen initial=(SettingsScreen)host.screen;category(host,Ui.tr("Aspecto","Appearance","Aspecto"));Object settingsView=field(host.screen,"view");check((Integer)field(settingsView,"page")==17,"Appearance details missing: "+field(settingsView,"page"));capture("02-apariencia");
        option(host,Ui.tr("Cor de destaque","Accent color","Color de acento"));option(host,Appearance.colorName(2));check(Appearance.colorIndex(c)==2,"Accent did not persist");ui(()->Appearance.set(c,"color",0));key(KeyEvent.KEYCODE_BACK);check((Integer)field(settingsView,"page")==17,"Back did not return to Appearance");
        phase="rail-navigation";View[] rail=(View[])field(settingsView,"categories");ui(rail[0]::requestFocus);for(int i=1;i<rail.length;i++){key(KeyEvent.KEYCODE_DPAD_DOWN);check(rail[i].hasFocus(),"Category focus escaped at "+i);}key(KeyEvent.KEYCODE_DPAD_DOWN);check(rail[rail.length-1].hasFocus(),"Category overflow at bottom");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(!rail[rail.length-1].hasFocus(),"Right failed to enter options");key(KeyEvent.KEYCODE_DPAD_LEFT);check(rail[rail.length-1].hasFocus(),"Left bypassed the category rail");
        phase="updates";category(host,Ui.tr("Atualizações","Updates","Actualizaciones"));settingsView=field(host.screen,"view");check((Integer)field(settingsView,"page")==23&&host.showingUpdates(),"Updates not mounted inside Settings");VelaScreen updates=(VelaScreen)field(settingsView,"updates");check(updates instanceof UpdatesScreen&&((Boolean)field(updates,"detailOnly")),"Updates used standalone layout");capture("03-actualizaciones");category(host,Ui.tr("Televisão","Television","Televisión"));check(!(Boolean)field(updates,"active"),"Updates remained active after category exit");
        phase="accounts";category(host,Ui.tr("Contas","Accounts","Cuentas"));settingsView=field(host.screen,"view");check((Integer)field(settingsView,"page")==14,"Account settings missing");capture("04-cuentas");verifyAccountLinks(host);category(host,Ui.tr("Contas","Accounts","Cuentas"));option(host,"Plex");option(host,Ui.tr("Conectar Plex","Connect Plex","Conectar Plex"));check(host.screen instanceof PlexLinkScreen,"Plex linking opened a separate activity");PlexLinkScreen linked=(PlexLinkScreen)host.screen;await(()->((TextView)field(linked,"code")).getText().toString().equals("DEMO"),"Demo Plex code not rendered");capture("05-plex");VelaScreen plex=host.screen;key(KeyEvent.KEYCODE_BACK);check(((ScheduledThreadPoolExecutor)field(plex,"io")).isShutdown(),"Plex polling worker retained");
        phase="secure-accounts";key(KeyEvent.KEYCODE_BACK);settingsView=field(host.screen,"view");option(host,"Jellyfin");check(host.screen instanceof JellyfinLinkScreen,"Jellyfin linking opened outside Home: "+host.screen.getClass().getSimpleName()+"; page="+(host.screen instanceof SettingsScreen?field(field(host.screen,"view"),"page"):"n/a")+"; focus="+activity.getCurrentFocus());check((activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0,"Jellyfin form is not protected");VelaScreen jelly=host.screen;key(KeyEvent.KEYCODE_BACK);check(((ExecutorService)field(jelly,"io")).isShutdown(),"Jellyfin worker retained");check((activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0,"Secure flag leaked to ordinary settings");
        phase="tv-sources";click(labeled(side,L10n.text("Settings")));host=panels(home);category(host,Ui.tr("Televisão","Television","Televisión"));option(host,Ui.tr("Listas e ajustes","Playlists and settings","Listas y ajustes"));check(host.screen instanceof TvSettingsScreen,"Source settings opened a channel browser activity");capture("06-fuentes-tv");
        List<View> sourceRows=host.screen.content.getFocusables(View.FOCUS_FORWARD);click(labeled(sourceRows,Ui.tr("Configurar lista M3U","Configure M3U playlist","Configurar lista M3U")));check((activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0,"M3U fields are not protected");EditText url=(EditText)field(host.screen,"address");ui(()->url.setText("https://example.invalid/demo.m3u?token=disposable-test"));Bundle snapshot=host.save();check(snapshot.getBundle("current").getBundle("state").isEmpty()&&!snapshot.toString().contains("disposable-test"),"Private input entered saved navigation state");key(KeyEvent.KEYCODE_BACK);check(url.getText().length()==0&&(activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0,"M3U cancellation retained input or protected the public page");sourceRows=host.screen.content.getFocusables(View.FOCUS_FORWARD);
        click(labeled(sourceRows,Ui.tr("Guia de programação","Programme guide","Guía de programación")));
        EditText xmltv=(EditText)field(host.screen,"epg");
        check(xmltv!=null&&xmltv.isShown()&&(activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0,
                "XMLTV guide form was not shown securely in Home");
        ui(()->xmltv.setText("https://example.invalid/guide.xml?token=disposable-test"));
        key(KeyEvent.KEYCODE_BACK);check(xmltv.getText().length()==0,"Cancelled XMLTV address retained");
        sourceRows=host.screen.content.getFocusables(View.FOCUS_FORWARD);click(labeled(sourceRows,Ui.tr("Conta Xtream","Xtream account","Cuenta Xtream")));check(host.screen instanceof XtreamLinkScreen,"Xtream opened outside Home");VelaScreen xtream=host.screen;key(KeyEvent.KEYCODE_BACK);check(((ExecutorService)field(xtream,"io")).isShutdown(),"Xtream worker retained");
        phase="apps-and-inputs";click(labeled(side,L10n.text("All Apps")));host=panels(home);check(host.screen instanceof AppsScreen,"Apps did not use the shared Home section");HomeScreenHost appHost=host;await(()->field(appHost.screen,"grid")!=null&&((GridView)field(appHost.screen,"grid")).getChildCount()>0,"Application icons missing");capture("07-apps");InstalledAppsGrid grid=(InstalledAppsGrid)field(host.screen,"grid");click(labeled(side,L10n.text("HDMI inputs")));host=panels(home);check(host.screen instanceof InputsScreen&&(Boolean)field(grid,"released"),"Input navigation retained the apps grid");capture("08-entradas");
        phase="back-and-return";key(KeyEvent.KEYCODE_BACK);check(labeled(side,L10n.text("HDMI inputs")).hasFocus(),"Back did not focus input navigation");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(!labeled(side,L10n.text("HDMI inputs")).hasFocus(),"Right did not return to input content");click(labeled(side,L10n.text("Home")));check(panels(home)==null&&field(home,"sidebar")==sidebar&&field(home,"headerStatus")==header,"Return Home retained settings or replaced chrome");check(separateScreens==0,"An internal screen launched a separate activity");
        phase="tv-return";click(labeled(side,L10n.text("Live TV")));HomeLiveTvView oldTv=(HomeLiveTvView)field(home,"liveTv");check(oldTv!=null,"TV did not open");ui(()->activity.startActivity(new Intent(c,XtreamLinkActivity.class)));check(panels(home).screen instanceof XtreamLinkScreen&&((ExecutorService)field(oldTv,"io")).isShutdown(),"Opening configuration from TV retained its worker");key(KeyEvent.KEYCODE_BACK);check(panels(home)==null&&field(home,"liveTv")!=null,"Back from a TV account did not return to TV");click(labeled(side,L10n.text("Home")));
        phase="recreation";click(labeled(side,L10n.text("Settings")));HomeScreenHost before=panels(home);check(before!=null,"Settings panel missing: sameHome="+(field(activity,"home")==home)+" hub="+field(activity,"hub")+" focus="+activity.getCurrentFocus()+" sidebar="+field(home,"sidebarOpen")+" live="+field(home,"livePage"));category(before,Ui.tr("Aspecto","Appearance","Aspecto"));option(before,Ui.tr("Intensidade do fundo","Background intensity","Intensidad del fondo"));VelaScreen oldScreen=before.screen;HomeActivity old=activity;ui(old::recreate);await(()->created!=old&&created.hasWindowFocus(),"Home was not recreated");activity=created;CinemaHomeView recreated=(CinemaHomeView)field(activity,"home");HomeScreenHost restored=panels(recreated);check(restored!=null&&restored.screen instanceof SettingsScreen&&(Integer)field(field(restored.screen,"view"),"page")==20,"Recreation lost the background settings page");check(((ExecutorService)field(field(oldScreen,"view"),"io")).isShutdown(),"Old settings worker survived recreation");
        phase="settings-gallery";ui(()->Updates.prefs(c).edit().putBoolean("automatic",true).putBoolean("download",true).putLong("checked",System.currentTimeMillis()).putLong("attempt",System.currentTimeMillis()).remove("release").remove("downloaded").commit());Object galleryView=field(restored.screen,"view");int[] pages={22,17,18,19,20,2,11,14,6,9,14,23,0,4};String[] names={"10-ajustes","11-apariencia","12-colores","13-carteles","14-fondo","15-rendimiento","16-accesos","17-cuentas","18-salvapantallas-ajustes","19-ubicacion-demo","22-cuentas-sin-vincular","33-actualizaciones","51-sistema","52-informacion"};for(int i=0;i<pages.length;i++)captureSettings(galleryView,pages[i],names[i]);
        phase="home-button";ui(()->activity.onNewIntent(new Intent(c,HomeActivity.class).addCategory(Intent.CATEGORY_HOME)));check(panels(recreated)==null&&(Boolean)field(recreated,"active")&&(Integer)field(recreated,"filter")==0,"Home button did not resume the main page after settings");
        check(captures==22,"Missing native 4K screenshots: "+captures);
        result.putString("result","PASS direct pinned-app OK launches, Right YouTube preview, one Home Activity/shared sidebar/header, integrated Settings/appearance/updates/Plex/Jellyfin/Xtream/M3U/EPG/apps/inputs, private form flags and input clearing, safe state, worker/grid release, Back/navigation, long-OK shortcuts inside Settings, inline preview, return to TV and restored page after real Activity recreation and Home-button return. Category rail navigation and twenty-two native 4K captures; no personal accounts or TV system changes.");
    }catch(Throwable failure){result.putString("phase",phase);result.putString("error",android.util.Log.getStackTraceString(failure));}finally{for(ActivityMonitor monitor:monitors)removeMonitor(monitor);if(activity!=null)ui(activity::finish);for(Map.Entry<SharedPreferences,Map<String,?>> entry:saved.entrySet())restore(entry.getKey(),entry.getValue());}finish(result.containsKey("error")?1:-1,result);}
}
