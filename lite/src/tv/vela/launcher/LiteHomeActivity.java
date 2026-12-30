package tv.vela.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.tv.TvContract;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;

/** A local television launcher: ports, its tuner and installed apps. No media or network runtime. */
public class LiteHomeActivity extends Activity implements VelaHub.Owner {
    static final int CONTENT_TOP=116;
    private boolean channelHeld;private VelaPlaybackPanel channelMenu;private VelaHub hub;private View toolsReturnFocus,contentReturnFocus;private VelaProgrammeRefresh programmes;
    private void scanProgrammes(){
        // Avoid constructing the tuner, tools and scan executor on every minute
        // tick for profiles that have never followed a programme.
        if(!visible||hub!=null||"[]".equals(VelaShows.prefs(this).getString("rules","[]")))return;
        if(programmes==null)programmes=new VelaProgrammeRefresh(this);
        programmes.check(new LiteToolsData(this){
            public void activate(VelaHub.Hit hit){}
            public void closed(boolean changed){}
        });
    }
    private boolean destroying;private VelaRemote.Dispatcher remote;
    private final ViewTreeObserver.OnGlobalLayoutListener reading=this::applyReading;
    private void applyReading(){if(shell!=null)VelaReading.apply(shell);if(player!=null)VelaReading.apply(player);}
    private static final int INPUTS=0,TV=1,APPS=2,SETTINGS=3,PROFILE=4,LICENSES=5,TV_SETTINGS=6,UPDATES=7,APPEARANCE=8;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<View> tiles=new ArrayList<>();
    private final List<ImageView> appImages=new ArrayList<>();
    private final List<Future<?>> jobs=new ArrayList<>();
    private void startMinuteUpdates(){
        // show() or the open hub just refreshed the strip, including its clock.
        main.removeCallbacks(tick);
        main.postDelayed(tick,60_000-System.currentTimeMillis()%60_000);
    }
    // A cold start needs the controls and any pending installer first. Keep
    // alarm, sync and automatic update checks outside the first traversal.
    private final Runnable onHomeReady=this::maintenance;
    private void maintenance(){
        if(!visible)return;
        scanProgrammes();
        VelaShows.schedule(this);
        if(sync==null)startSync();
        if(allowAutomaticChecks())updates.automaticCheck();
    }
    private final Runnable tick=new Runnable(){public void run(){if(!visible)return;main.postDelayed(this,60000-System.currentTimeMillis()%60000);scanProgrammes();if(headerWidgets!=null)headerWidgets.updateClock();}};
    private final Runnable inputsChanged=()->{if(this.visible&&this.hub==null&&this.section==INPUTS)renderInputs(true);};
    private List<TvInputs.Entry> renderedPorts;
    private TvInputs.Layout renderedStyle;
    private boolean renderedAppsHome,renderedAllHidden;
    private BroadcastReceiver packageReceiver;
    private VelaStartApps inputAppStrip;
    private void packagesChanged(String pkg){
        if(headerWidgets!=null)headerWidgets.packageChanged(pkg);
        inputApps=null;
        if(!visible||hub!=null)return;
        if(section==APPS)show(APPS,false);
        else if(section==INPUTS&&inputAppStrip!=null&&inputAppStrip.isAttachedToWindow()){
            inputApps=VelaStartApps.read(this);
            inputAppStrip.update(inputApps);
        }
    }
    private VelaSpotlight inputLight;private FrameLayout windowRoot,shell,scene,content,pager,heroWell;private VelaNavigation.Capsule rail;private View stage,scrim,heroPlaceholder;private ImageView heroImage;private VelaWidgets.Strip headerWidgets;private TextView heading,footer,heroName,heroPort,heroOpen;private TvInputs.Entry featured;
    private LiteAntennaGuide guide;private LiteAntennaPlayer player;private LiteUpdateManager updates;private LiteSettingsView settingsView;private int settingsCategory;private final LiteUpdateManager.Listener updateListener=this::refreshUpdates;
    private final List<View> railRows=new ArrayList<>(5);
    private final View[] navigation=new View[4];private final TextView[] navigationLabels=new TextView[4];private final ImageView[] navigationIcons=new ImageView[4];private boolean sidebarOpen;private FrameLayout profileAction;private TextView railTitle,railProfile;
    private final ViewTreeObserver.OnGlobalFocusChangeListener focusListener=(old,next)->{for(View current=next;current!=null;){if(current==this.content){contentReturnFocus=next;setSidebar(false);break;}current=current.getParent() instanceof View?(View)current.getParent():null;}};
    private TvInputs.Source inputSource;private DeviceIcons devices;private ThreadPoolExecutor worker;
    private List<LiteCatalog.App> apps=Collections.emptyList();private int section=INPUTS,inputPage,appPage,generation;
    private VelaAutoTune.Session autoTune;
    private void resumeAutoTune(){if(autoTune==null)autoTune=new VelaAutoTune.Session(this,new VelaAutoTune.Host(){public String source(){return "antenna";}public boolean allowed(){return visible;}public void tune(VelaAutoTune.Plan plan){try{resumeActivity(plan.activity(VelaWorkspace.active(LiteHomeActivity.this)));}catch(org.json.JSONException unavailable){}}});autoTune.resume();}
    private String selectedPort="";private TvInputs.Entry editing;private boolean visible,consumeOkUp,rebuildingInputs;

    protected TvInputs.Source createInputsSource(){return new TvInputs.SystemSource(this);}
    protected LiteCatalog.Tuner readTuner(){return LiteCatalog.tuner(this);}
    protected boolean allowAutomaticChecks(){return true;}
    protected LiteAntennaData createAntennaData(){return new LiteAntennaData(this);}
    private final VelaVoice.Session voice=new VelaVoice.Session();
    private VelaVoiceSearch voiceSearchUI;
    @Override public boolean requestVoice(){
        if(!visible)return false;
        if(voiceSearchUI==null)voiceSearchUI=new VelaVoiceSearch(this,new VelaVoiceSearch.Host(){
            public void phrase(String text){if(!visible)return;if(hub==null)tools(0);if(hub!=null)hub.voiceQuery(VelaVoice.parse(text));}
            public void keyboard(){
                if(hub==null)tools(0);
                if(hub!=null)hub.searchKeyboard();
            }
        });
        return voiceSearchUI.start();
    }
    private boolean deliverVoice(){if(!visible)return false;VelaVoice.Request request=voice.take(this);if(request==null)return false;if(hub==null)tools(0);if(hub!=null)hub.voiceQuery(request);return true;}
    private boolean receiveSearch(Intent intent){if(!voice.intent(this,intent))return false;intent.setAction(null);intent.removeExtra(android.app.SearchManager.QUERY);deliverVoice();return true;}
    private void voiceSearch(){requestVoice();}
    @Override public boolean onSearchRequested(){voiceSearch();return true;}
    protected List<LiteCatalog.App> readApps(){return LiteCatalog.apps(this);}
    private static String t(String pt,String en,String es){return Ui.tr(pt,en,es);}
    private VelaSync sync;
    private void stopSync(){if(sync!=null){sync.close();sync=null;}}
    private void startSync(){stopSync();if(!visible||hub!=null||VelaSessions.guest(this))return;sync=new VelaSync(this);sync.resume(()->{if(visible&&hub==null)recreate();});}
    @Override public void channelOptions(String name,Runnable favorite,VelaShows.Airing airing){if(channelMenu!=null)channelMenu.close();android.view.View restore=getCurrentFocus();channelHeld=true;channelMenu=VelaChannelMenu.show(this,(android.widget.FrameLayout)findViewById(android.R.id.content),name,favorite,airing,()->toolsGuide(name),()->{channelMenu=null;if(restore!=null&&restore.isAttachedToWindow())restore.requestFocus();});}
    @Override public void programmeDetails(VelaShows.Airing airing){tools(8);if(hub!=null)hub.programme(airing);}
    @Override public void toolsStyles(){tools(6);if(hub!=null)hub.styles();}
    @Override public void toolsLayout(){tools(6);if(hub!=null)hub.editHome();}
    @Override public void toolsGuide(String name){tools(9);if(hub!=null)hub.guideFix(name);}
    private android.content.SharedPreferences preferences(){return VelaWorkspace.prefs(this,"lite_home");}
    @Override public void startActivity(Intent intent){super.startActivity(intent);VelaRecentActivity.launched(this,intent);}
    static int startSection(Context context,int fallback){
        String preset=VelaLayout.start(context);
        if(VelaLayout.TELEVISION.equals(preset))return TV;
        if(VelaLayout.DEVICES.equals(preset))return INPUTS;
        return Math.max(0,Math.min(2,fallback));
    }
    private int startSection(){return startSection(this,preferences().getInt("start_section",INPUTS));}
    private String toolsStart;
    private List<LiteCatalog.App> inputApps;
    private View inputApps(int y){
        if(inputApps==null)inputApps=VelaStartApps.read(this);
        if(inputAppStrip==null)inputAppStrip=new VelaStartApps(this,inputApps,()->show(APPS,false));
        put(content,inputAppStrip,64,y,1654,70);
        return inputAppStrip;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);if(VelaEdition.route(this,"lite"))return;voice.restore(state);long homeCreated=SystemClock.elapsedRealtimeNanos();Ui.init(this);updates=LiteUpdateManager.get(this);section=startSection();inputSource=createInputsSource();selectedPort=preferences().getString("selected_port","");
        if(state!=null){section=state.getInt("section",INPUTS);inputPage=Math.max(0,state.getInt("input_page"));appPage=Math.max(0,state.getInt("app_page"));settingsCategory=state.getInt("settings_category",0);}
        buildShell();VelaPerformance.firstFrame(shell,homeCreated);int tools=state==null?getIntent().getIntExtra("velaTools",-1):state.getInt("velaTools",-1);getIntent().removeExtra("velaTools");if(tools>=0)tools(tools);
        receiveSearch(getIntent());
    }
    @Override public void onResume(){super.onResume();VelaPerformance.foreground(this);if(isFinishing()||shell==null||VelaEdition.route(this,"lite"))return;visible=true;if(voiceSearchUI!=null)voiceSearchUI.resume();hideSystemBars();packageReceiver=LiteCatalog.watchPackages(this,this::packagesChanged);
        if(hub==null)show(section==PROFILE?INPUTS:section,false);
        else{stage.setVisibility(View.VISIBLE);if(headerWidgets!=null)headerWidgets.start();}
        startMinuteUpdates();
        shell.post(onHomeReady);
        updates.observe(updateListener);if(hub==null&&updates.requested()&&getPackageManager().canRequestPackageInstalls()){show(UPDATES,false);updates.resumeInstall(this);}
        if(!deliverVoice()&&hub!=null)hub.resumeSearch();resumeAutoTune();
    }
    @Override public void onPause(){if(shell==null){super.onPause();return;}visible=false;shell.removeCallbacks(onHomeReady);if(voiceSearchUI!=null)voiceSearchUI.pause();if(autoTune!=null)autoTune.pause();if(remote!=null)remote.cancel();if(headerWidgets!=null)headerWidgets.stop();stopSync();if(programmes!=null)programmes.pause();if(hub!=null)hub.pause();updates.forget(updateListener);main.removeCallbacksAndMessages(null);inputSource.stop();resetContent();if(packageReceiver!=null){unregisterReceiver(packageReceiver);packageReceiver=null;}if(channelMenu!=null)channelMenu.close();super.onPause();}
    @Override public void onDestroy(){if(shell==null){super.onDestroy();return;}destroying=true;if(voiceSearchUI!=null)voiceSearchUI.cancel();if(headerWidgets!=null)headerWidgets.stop();if(programmes!=null)programmes.close();if(hub!=null)hub.close();if(shell!=null&&shell.getViewTreeObserver().isAlive())shell.getViewTreeObserver().removeOnGlobalLayoutListener(reading);main.removeCallbacksAndMessages(null);closeTelevision();inputSource.stop();releaseImages();if(shell!=null&&shell.getViewTreeObserver().isAlive()){shell.getViewTreeObserver().removeOnGlobalFocusChangeListener(focusListener);shell.getViewTreeObserver().removeOnGlobalLayoutListener(reading);}super.onDestroy();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);VelaPerformance.trim(level);if(guide!=null)guide.trimMemory();if(player!=null)player.trimMemory();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);voice.save(out);out.putInt("section",section==PROFILE?INPUTS:section);out.putInt("input_page",inputPage);out.putInt("app_page",appPage);out.putInt("settings_category",settingsCategory);if(hub!=null)out.putInt("velaTools",hub.page());}
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(voiceSearchUI!=null)voiceSearchUI.cancel();
        setIntent(intent);
        if(VelaEdition.route(this,"lite"))return;
        if(receiveSearch(intent))return;
        if(intent.hasExtra("velaTools")){int page=intent.getIntExtra("velaTools",0);intent.removeExtra("velaTools");tools(page);return;}
        boolean home=intent.hasCategory(Intent.CATEGORY_HOME);
        if(home&&(!visible||hub!=null))section=startSection();
        if(hub!=null)hub.close();
        else if(home&&visible)show(startSection(),false);
    }
    @Override public void onConfigurationChanged(Configuration configuration){super.onConfigurationChanged(configuration);if(voiceSearchUI!=null)voiceSearchUI.cancel();if(hub!=null){recreate();return;}buildShell();if(visible){show(section==PROFILE?INPUTS:section,false);startMinuteUpdates();}}
    private void hideSystemBars(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);}
    private void releaseImages(){main.removeCallbacks(inputsChanged);renderedPorts=null;closePreview();generation++;for(Future<?> job:jobs)job.cancel(true);jobs.clear();if(worker!=null){worker.shutdownNow();worker=null;}for(ImageView image:appImages)image.setImageDrawable(null);appImages.clear();if(devices!=null){devices.close();devices=null;}apps=Collections.emptyList();}
    private void discardViews(){
        // The widget row outlives each page. Its Down target must never pin
        // an old channel grid, HDMI strip or application page after removal.
        headerWidgets.returnTo(railTarget(section));
        content.removeAllViews();
        pager.removeAllViews();
        tiles.clear();
        contentReturnFocus=null;
        heroName=heroPort=heroOpen=null;
        heroWell=null;heroPlaceholder=null;heroImage=null;inputLight=null;featured=null;
    }
    private void resetContent(){
        VelaFocus.settle(content);
        inputApps=null;inputAppStrip=null;settingsView=null;
        closeTelevision();
        releaseImages();
        discardViews();
        footer.setText("");
    }
    private void closeTelevision(){if(guide!=null){guide.close();guide=null;}if(player!=null){player.close();if(windowRoot!=null)windowRoot.removeView(player);player=null;}if(stage!=null)stage.setVisibility(hub==null?View.VISIBLE:View.INVISIBLE);}
    private TextView text(String value,int size,int color){TextView view=new TextView(this);view.setText(value);view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size);view.setTextColor(color);view.setTypeface(Ui.medium);view.setIncludeFontPadding(false);view.setGravity(Gravity.CENTER_VERTICAL);view.setSingleLine();view.setEllipsize(android.text.TextUtils.TruncateAt.END);return view;}
    private void put(FrameLayout parent,View view,int x,int y,int width,int height){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,height);p.leftMargin=x;p.topMargin=y;parent.addView(view,p);}
    private GradientDrawable plate(int color,int radius){GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(radius);return drawable;}
    private TextView button(String label,Runnable run){TextView view=text(label,25,VelaTheme.WHITE);view.setGravity(Gravity.CENTER);view.setFocusable(true);view.setFocusableInTouchMode(true);view.setDefaultFocusHighlightEnabled(false);view.setBackground(VelaTheme.pill(false,VelaReading.accent(this)));view.setOnFocusChangeListener((v,focus)->{view.setBackground(VelaTheme.pill(focus,VelaReading.accent(this)));view.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);});view.setOnClickListener(v->run.run());return view;}
    private void buildShell(){
        if(content!=null)VelaFocus.settle(content);
        if(headerWidgets!=null)headerWidgets.stop();
        if(shell!=null&&shell.getViewTreeObserver().isAlive()){shell.getViewTreeObserver().removeOnGlobalFocusChangeListener(focusListener);shell.getViewTreeObserver().removeOnGlobalLayoutListener(reading);}
        closeTelevision();windowRoot=new FrameLayout(this);windowRoot.setBackgroundColor(VelaTheme.BACKGROUND);Stage scaled=new Stage();stage=scaled;shell=new FrameLayout(this);scaled.addView(shell);windowRoot.addView(scaled,new FrameLayout.LayoutParams(-1,-1));setContentView(windowRoot);
        rail=new VelaNavigation.Capsule(this);put(shell,rail,VelaNavigation.LEFT,0,VelaNavigation.RAIL,0);sidebarOpen=false;
        rail.onSearch(()->{
            if(!visible||hub!=null||player!=null||channelMenu!=null||!sidebarOpen||consumeOkUp)return;
            tools(0);
            if(hub!=null)hub.focusNavigation();
        });
        String profileName=VelaWorkspace.profiles(this).get(VelaWorkspace.active(this));
        profileAction=new FrameLayout(this);profileAction.setFocusable(true);profileAction.setFocusableInTouchMode(true);profileAction.setDefaultFocusHighlightEnabled(false);profileAction.setId(View.generateViewId());profileAction.setContentDescription(L10n.text("Profiles · ")+profileName);put(rail,profileAction,VelaNavigation.INSET,VelaNavigation.ACCOUNT_TOP,VelaNavigation.ROW,VelaNavigation.ACCOUNT_HEIGHT);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.nav_profile);mark.setColorFilter(VelaTheme.WHITE);put(profileAction,mark,14,18,32,32);railTitle=text(L10n.text("Profiles"),21,VelaTheme.WHITE);railTitle.setTypeface(Ui.displaySemibold);railTitle.setAlpha(0f);railTitle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);put(profileAction,railTitle,69,3,VelaNavigation.LABEL,32);railProfile=text(profileName,16,VelaTheme.SECONDARY);railProfile.setAlpha(0f);railProfile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);put(profileAction,railProfile,69,37,VelaNavigation.LABEL,26);profileAction.setOnClickListener(v->tools(4));profileAction.setOnFocusChangeListener((v,f)->{if(f)setSidebar(true);styleProfile();});profileAction.setOnKeyListener((v,k,e)->{if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;if(k==KeyEvent.KEYCODE_DPAD_DOWN){stepNavigation(v,1);return true;}if(k==KeyEvent.KEYCODE_DPAD_RIGHT){returnContent();return true;}return false;});
        String[] labels={VelaLayout.title(this,"inputs"),VelaLayout.title(this,"tv"),VelaLayout.title(this,"apps"),t("Ajustes","Settings","Ajustes")};
        List<String> order=new ArrayList<>();
        for(String key:VelaLayout.order(this))
            if(Arrays.asList("inputs","tv","apps").contains(key)&&VelaLayout.visible(this,key))order.add(key);
        int navFooter=VelaNavigation.liteFooterTop(order.size());
        rail.fit(navFooter,1,false);
        int[] symbols={R.drawable.nav_hdmi,R.drawable.nav_tv,R.drawable.nav_apps,R.drawable.nav_settings};
        for(int i=0;i<4;i++){final int destination=i;FrameLayout nav=new FrameLayout(this);nav.setId(View.generateViewId());nav.setFocusable(true);nav.setFocusableInTouchMode(true);nav.setDefaultFocusHighlightEnabled(false);nav.setContentDescription(labels[i]);ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImageResource(symbols[i]);put(nav,image,15,12,29,29);navigationIcons[i]=image;TextView label=text(labels[i],23,VelaTheme.WHITE);label.setAlpha(0);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);put(nav,label,69,0,VelaNavigation.OPEN_ROW-71,54);navigationLabels[i]=label;String rowKey=i==0?"inputs":i==1?"tv":"apps";put(rail,nav,VelaNavigation.INSET,i==3?navFooter:VelaNavigation.FIRST+Math.max(0,order.indexOf(rowKey))*VelaNavigation.STEP,VelaNavigation.ROW,54);if(i<3&&!order.contains(rowKey))nav.setVisibility(View.GONE);navigation[i]=nav;nav.setOnFocusChangeListener((v,f)->{if(f)setSidebar(true);styleNavigation();});nav.setOnClickListener(v->{
            if(section==destination&&hub==null&&destination<SETTINGS&&(guide!=null||!tiles.isEmpty()))returnContent();
            else show(destination,false);
        });
            if(i<SETTINGS)nav.setOnLongClickListener(v->{consumeOkUp=true;toolsLayout();return true;});
            nav.setOnKeyListener((v,k,e)->{
                if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;
                if(k==KeyEvent.KEYCODE_DPAD_RIGHT){returnContent();return true;}
                if(k==KeyEvent.KEYCODE_DPAD_DOWN||k==KeyEvent.KEYCODE_DPAD_UP){
                    stepNavigation(v,k==KeyEvent.KEYCODE_DPAD_DOWN?1:-1);return true;
                }
                return false;
            });
        }
        // Use the rendered order for both the remote and Android focus search.
        railRows.clear();
        railRows.add(profileAction);
        for(String key:order)railRows.add(navigation[key.equals("inputs")?INPUTS:key.equals("tv")?TV:APPS]);
        railRows.add(navigation[SETTINGS]);
        for(int i=0;i<railRows.size();i++){
            View row=railRows.get(i);
            row.setNextFocusUpId(railRows.get(Math.max(0,i-1)).getId());
            row.setNextFocusDownId(railRows.get(Math.min(railRows.size()-1,i+1)).getId());
        }
        scene=new FrameLayout(this);scene.setClipChildren(false);put(shell,scene,0,0,1920,1080);
        heading=text("",41,VelaTheme.WHITE);heading.setTypeface(Ui.displaySemibold);heading.setLetterSpacing(-.018f);put(scene,heading,190,50,552,60);heading.setSingleLine();heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headerWidgets=new VelaWidgets.Strip(this);headerWidgets.ambient(true);headerWidgets.host(new VelaWidgets.Strip.Host(){public void activate(String id){if(id.equals("apps"))show(APPS,false);else if(id.equals("inputs"))show(INPUTS,false);else if(id.equals("tv"))show(TV,false);else if(id.equals("widgetTarget"))tools(VelaHub.WIDGET_TARGET);else if(id.equals("chooseApp"))tools(VelaHub.WIDGET_APPS);else if(id.equals("programme"))widgetProgramme();else tools(id.equals("weather")?VelaHub.WEATHER:VelaHub.WIDGETS);}public void focused(){setSidebar(false);}public void navigation(){railTarget(section).requestFocus();}});put(scene,headerWidgets,800,42,1040,72);
        content=new FrameLayout(this);content.setClipChildren(false);content.setClipToPadding(false);put(scene,content,112,CONTENT_TOP,1790,940);
        pager=new FrameLayout(this);put(scene,pager,1448,978,392,62);
        footer=text("",20,VelaTheme.MUTED);put(scene,footer,188,988,1100,42);
        scrim=new View(this);scrim.setBackground(VelaNavigation.shade());scrim.setAlpha(0);put(shell,scrim,0,0,1920,1080);rail.bringToFront();shell.getViewTreeObserver().addOnGlobalFocusChangeListener(focusListener);shell.getViewTreeObserver().addOnGlobalLayoutListener(reading);
    }
    private View railTarget(int destination){
        // A widget, shortcut or remote binding can open a section hidden in the rail.
        View target=navigation[Math.min(destination,SETTINGS)];
        return target.getVisibility()==View.VISIBLE?target:railRows.get(1);
    }
    private void stepNavigation(View current,int direction){
        int next=railRows.indexOf(current)+direction;
        railRows.get(Math.max(0,Math.min(railRows.size()-1,next))).requestFocus();
    }
    private Drawable symbol(String name){try(InputStream stream=getAssets().open("symbols/"+name+".png")){Bitmap bitmap=BitmapFactory.decodeStream(stream);return bitmap==null?null:new BitmapDrawable(getResources(),bitmap);}catch(IOException unavailable){return null;}}
    private void setSidebar(boolean open){if(rail==null||sidebarOpen==open)return;sidebarOpen=open;if(open)VelaFocus.settle(content);if(open&&hub!=null){scrim.bringToFront();rail.bringToFront();}rail.expand(open);for(int i=0;i<4;i++){VelaNavigation.width(navigation[i],open);VelaNavigation.reveal(navigationLabels[i],open);}VelaNavigation.width(profileAction,open);VelaNavigation.reveal(railTitle,open);VelaNavigation.reveal(railProfile,open);VelaNavigation.reveal(scrim,open);VelaNavigation.reveal(heading,!open);styleNavigation();}
    private void returnContent(){setSidebar(false);if(hub!=null){hub.focusNavigation();return;}if(contentReturnFocus!=null&&contentReturnFocus.isAttachedToWindow()&&contentReturnFocus.isShown()&&contentReturnFocus.requestFocus())return;contentReturnFocus=null;if(guide!=null){guide.focusContent();return;}focusFirst();}
    private void styleProfile(){if(profileAction==null)return;boolean focus=profileAction.hasFocus();VelaNavigation.style(profileAction,focus,false,sidebarOpen);((ImageView)profileAction.getChildAt(0)).setColorFilter(VelaNavigation.foreground(focus,false));railTitle.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);railProfile.setTextColor(focus?0xFF626773:VelaTheme.SECONDARY);}
    private void styleNavigation(){for(int i=0;i<4;i++){View nav=navigation[i];if(nav!=null){boolean focus=nav.hasFocus(),active=hub!=null?i==(hub.page()==8?TV:SETTINGS):section==i||section>=LICENSES&&i==SETTINGS;VelaNavigation.style(nav,focus,active,sidebarOpen);int color=active&&!focus?VelaTheme.cue(Appearance.accent(this)):VelaNavigation.foreground(focus,active);navigationIcons[i].setColorFilter(color);navigationLabels[i].setTextColor(color);}}styleProfile();}
    private void show(int destination,boolean keepNavigation){
        if(visible&&headerWidgets!=null)headerWidgets.start();
        if(hub!=null){hub.close();if(destroying)return;}
        if(destination>=SETTINGS&&VelaSessions.blocked(this)){tools(4);return;}
        int previous=section;
        boolean switching=visible&&!keepNavigation&&content.getChildCount()>0;
        section=destination;inputSource.stop();resetContent();setSidebar(false);styleNavigation();FrameLayout.LayoutParams footerBounds=(FrameLayout.LayoutParams)footer.getLayoutParams();footerBounds.leftMargin=188;footerBounds.topMargin=988;footerBounds.width=1100;footer.setLayoutParams(footerBounds);
        if(destination==INPUTS){heading.setText(VelaLayout.title(this,"inputs"));inputSource.start(()->{main.removeCallbacks(inputsChanged);main.postDelayed(inputsChanged,150);});renderInputs();}
        else if(destination==TV)renderTelevision();else if(destination==APPS)loadApps();else if(destination==SETTINGS||destination==LICENSES||destination==TV_SETTINGS||destination==UPDATES||destination==APPEARANCE)renderSettings(destination);
        // Compare resolved sections, not Settings subpages. Animate once on
        // selection, never on a later apps scan or after a return to the rail.
        if(switching&&!sidebarOpen&&previous!=section)VelaFocus.enter(content,previous==PROFILE&&section==INPUTS);
        if(keepNavigation&&destination<4)railTarget(destination).requestFocus();
    }
    private void focusFirst(){if(!tiles.isEmpty()){headerWidgets.returnTo(tiles.get(0));tiles.get(0).requestFocus();}else railTarget(section).requestFocus();}
    private boolean focusHeader(View from){if(headerWidgets==null)return false;headerWidgets.returnTo(from);return headerWidgets.focusFirst();}
    private boolean widgetsUp(View v,int key,KeyEvent event){if(key!=KeyEvent.KEYCODE_DPAD_UP||headerWidgets==null)return false;if(event.getAction()==KeyEvent.ACTION_DOWN){headerWidgets.returnTo(v);return headerWidgets.focusFirst();}return headerWidgets.hasFocus();}
    private void edgeNavigation(View view,int index,int columns){view.setOnKeyListener((v,key,event)->{if(index<columns&&v.getNextFocusUpId()==View.NO_ID&&widgetsUp(v,key,event))return true;if(event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_LEFT&&index%columns==0){railTarget(section).requestFocus();return true;}return false;});}
    private void renderInputs(){renderInputs(false);}
    private static boolean samePorts(List<TvInputs.Entry> previous,List<TvInputs.Entry> current){
        if(previous==null||previous.size()!=current.size())return false;
        for(int i=0;i<current.size();i++){
            TvInputs.Entry a=previous.get(i),b=current.get(i);
            if(a.state!=b.state||a.assigned!=b.assigned||!Objects.equals(a.key,b.key)
                    ||!Objects.equals(a.inputId,b.inputId)||!Objects.equals(a.title,b.title)
                    ||!Objects.equals(a.port,b.port)||!Objects.equals(a.model,b.model))return false;
        }
        return true;
    }
    private void feature(TvInputs.Entry entry){
        featured=entry;heroName.setText(entry.title);heroPort.setText(entry.port+"  ·  "+TvInputs.status(entry.state));heroOpen.setText(L10n.text("Open")+"  →");
        if(devices!=null){inputLight.tint(devices.lightColor(entry.model));devices.load(entry.model,heroImage,true);heroPlaceholder.setVisibility(heroImage.getDrawable()==null?View.VISIBLE:View.GONE);}
    }
    private void renderInputs(boolean preserveNavigation){renderInputs(preserveNavigation,inputSource.read());}
    private void renderInputs(boolean preserveNavigation,List<TvInputs.Entry> all){
        List<TvInputs.Entry> entries=TvInputs.visible(this,all);
        boolean appsHome=VelaLayout.DEVICES.equals(VelaLayout.start(this));
        boolean allHidden=entries.isEmpty()&&!all.isEmpty();
        TvInputs.Layout style=TvInputs.Layout.selected(this);
        // Android can notify for unrelated tuner updates or repeat the same CEC state.
        // Leave the active preview, its tuning timer and the user's focus untouched.
        if(preserveNavigation&&style==renderedStyle&&appsHome==renderedAppsHome
                &&allHidden==renderedAllHidden&&samePorts(renderedPorts,entries))return;
        renderedPorts=entries;
        renderedStyle=style;
        renderedAppsHome=appsHome;
        renderedAllHidden=allHidden;
        View shortcut=appsHome&&inputAppStrip!=null?inputAppStrip.findFocus():null;
        boolean keepOutsideFocus=preserveNavigation&&getCurrentFocus()!=null&&!content.hasFocus();
        closePreview();rebuildingInputs=true;
        if(devices!=null)devices.clearViews();
        else if(!entries.isEmpty())devices=new DeviceIcons(this);
        discardViews();
        populateInputs(entries,style,allHidden,appsHome,keepOutsideFocus||shortcut!=null);
        if(shortcut!=null)shortcut.requestFocus();
    }
    private void populateInputs(List<TvInputs.Entry> entries,TvInputs.Layout style,boolean allHidden,
                                boolean appsHome,boolean keepOutsideFocus){
        final String restorePort=selectedPort;
        if(!entries.isEmpty()&&style!=TvInputs.Layout.CARDS){liveInputs(entries,style,keepOutsideFocus,appsHome);return;}
        if(entries.isEmpty()){
            if(allHidden){
                put(content,text(L10n.text("All HDMI inputs are hidden"),36,VelaTheme.WHITE),64,110,1560,70);
                put(content,text(L10n.text("Choose which ports to show for this profile."),25,VelaTheme.SECONDARY),64,205,1560,60);
                TextView manage=button(L10n.text("Manage HDMI inputs"),()->VelaHdmiPorts.manage(this,inputSource.read(),this::renderInputs));
                put(content,manage,64,320,570,76);tiles.add(manage);
            }else{
                put(content,text(L10n.text("No HDMI inputs reported by this TV."),36,VelaTheme.WHITE),64,110,1560,70);
                put(content,text(L10n.text("Try the Input or Source button on your TV remote."),25,VelaTheme.SECONDARY),64,205,1560,60);
                Intent inputs=new Intent("android.settings.TV_INPUT_SETTINGS");
                boolean picker=inputs.resolveActivity(getPackageManager())!=null;
                TextView retry=button(L10n.text("Scan again"),()->{
                    // Preserve the measured focus targets for the next remote event.
                    // Rebuilding an unchanged empty screen can send Right to the clock.
                    List<TvInputs.Entry> scanned=inputSource.read();
                    if(!scanned.isEmpty())renderInputs(false,scanned);
                    else footer.setText("HDMI   ·   "+android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date())+"   ·   "+L10n.text("No HDMI inputs reported by this TV."));
                });
                TextView settings=button(picker?L10n.text("Inputs"):t("Ajustes da televisão","TV settings","Ajustes de la televisión"),
                        ()->openSettings(picker?inputs.getAction():Settings.ACTION_SETTINGS));
                TextView apps=button(L10n.text("Apps"),()->show(APPS,false));
                TextView[] actions={retry,settings,apps};
                for(int i=0;i<actions.length;i++){
                    put(content,actions[i],64+472*i,320,448,76);
                    tiles.add(actions[i]);edgeNavigation(actions[i],i,actions.length);
                }
            }
            View appsStrip=appsHome?inputApps(450):null;
            addDrives(appsHome?552:423);
            rebuildingInputs=false;
            if(!keepOutsideFocus){
                if(appsStrip!=null&&!allHidden)appsStrip.requestFocus();else focusFirst();
            }
            return;
        }
        inputLight=new VelaSpotlight(this);inputLight.center(.732f,.388f);inputLight.tint(0xff838383);put(content,inputLight,0,0,1790,490);heroName=text("",82,VelaTheme.WHITE);heroName.setSingleLine();heroName.setAutoSizeTextTypeUniformWithConfiguration(42,82,2,android.util.TypedValue.COMPLEX_UNIT_PX);heroName.setTypeface(Ui.displaySemibold);heroName.setLetterSpacing(-.024f);put(content,heroName,82,85,940,116);heroPort=text("",24,VelaTheme.SECONDARY);put(content,heroPort,86,40,900,43);
        heroOpen=button("",()->{if(featured!=null)launchInput(featured);});heroOpen.setBackground(plate(VelaTheme.CARD,30));heroOpen.setTextColor(VelaTheme.WHITE);heroOpen.setOnFocusChangeListener((v,f)->{heroOpen.setBackground(plate(f?VelaTheme.pearl(VelaReading.accent(this)):VelaTheme.CARD,30));heroOpen.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);VelaFocus.card(heroOpen,f);});put(content,heroOpen,86,238,270,60);heroOpen.setOnKeyListener(this::widgetsUp);heroOpen.setOnLongClickListener(v->{consumeOkUp=true;if(featured!=null)chooseProfile(featured);return true;});
        heroWell=new FrameLayout(this);put(content,heroWell,1050,10,520,360);heroPlaceholder=new Glyph(0);put(heroWell,heroPlaceholder,70,16,380,328);heroImage=new ImageView(this);heroImage.setScaleType(ImageView.ScaleType.FIT_CENTER);put(heroWell,heroImage,70,16,380,328);
        put(content,text(t("Suas conexões","Your connections","Tus conexiones"),31,VelaTheme.WHITE),82,386,1000,54);
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);scroll.setClipChildren(false);scroll.setClipToPadding(false);scroll.setHorizontalFadingEdgeEnabled(true);scroll.setFadingEdgeLength(48);LinearLayout strip=new LinearLayout(this);strip.setOrientation(LinearLayout.HORIZONTAL);strip.setClipChildren(false);strip.setClipToPadding(false);strip.setPadding(24,20,24,20);scroll.addView(strip);put(content,scroll,58,448,1686,334);
        View restored=null,connected=null;TvInputs.Entry initial=entries.get(0);
        float cardSize=new float[]{.84f,1f,1.04f}[VelaLayout.size(this,"inputs",1)];
        for(int i=0;i<Math.min(32,entries.size());i++){
            TvInputs.Entry entry=entries.get(i);FrameLayout card=new FrameLayout(this);card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);card.setClipChildren(false);card.setScaleX(cardSize);card.setScaleY(cardSize);LinearLayout.LayoutParams position=new LinearLayout.LayoutParams(232,294);position.rightMargin=28;strip.addView(card,position);tiles.add(card);FrameLayout well=new FrameLayout(this);put(card,well,8,0,216,216);well.setBackground(devices.surface(entry.model,false,37));ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);devices.load(entry.model,icon);
            if(icon.getDrawable()==null){Glyph generic=new Glyph(0);generic.setAlpha(entry.state==TvInputs.CONNECTED?1f:.42f);put(well,generic,43,43,130,130);}else{icon.setAlpha(entry.state==TvInputs.CONNECTED?1f:.42f);put(well,icon,43,43,130,130);}TextView port=text(entry.port,15,VelaTheme.WHITE);VelaTheme.inputPort(port);put(well,port,16,12,100,25);
            TextView name=text(entry.title,21,VelaTheme.SECONDARY);put(card,name,4,230,224,30);put(card,text(TvInputs.status(entry.state),18,VelaTheme.SECONDARY),4,264,224,29);card.setContentDescription(entry.title+", "+entry.port+", "+TvInputs.status(entry.state));
            card.setOnFocusChangeListener((v,f)->{if(devices!=null)well.setBackground(devices.surface(entry.model,f,37));name.setTextColor(f?VelaTheme.WHITE:VelaTheme.SECONDARY);VelaFocus.card(well,f);if(f&&section==INPUTS&&!rebuildingInputs){
                if(!entry.key.equals(selectedPort)){selectedPort=entry.key;preferences().edit().putString("selected_port",selectedPort).apply();}
                if(featured!=entry)feature(entry);
            }});
            card.setOnClickListener(v->launchInput(entry));card.setOnLongClickListener(v->{consumeOkUp=true;chooseProfile(entry);return true;});if(i==0)edgeNavigation(card,0,1);if(entry.key.equals(restorePort)){restored=card;initial=entry;}if(connected==null&&entry.state==TvInputs.CONNECTED){connected=card;if(restored==null)initial=entry;}
        }
        feature(initial);
        if(appsHome){inputApps(790);}else{
            TextView settings=button(t("Ajustes da televisão","TV settings","Ajustes de la televisión"),()->openSettings(Settings.ACTION_SETTINGS));put(content,settings,64,806,420,58);
        }
        FrameLayout.LayoutParams hint=(FrameLayout.LayoutParams)footer.getLayoutParams();hint.leftMargin=652;hint.topMargin=926;hint.width=1180;footer.setLayoutParams(hint);footer.setText(L10n.text("OK · Open     Hold OK · Input options"));
        addDrives(872);rebuildingInputs=false;
        if(keepOutsideFocus)return;
        if(restored!=null)restored.requestFocus();else if(connected!=null)connected.requestFocus();else focusFirst();
    }
    private VelaHdmiBrowser hdmi;
    private void closePreview(){if(hdmi!=null){hdmi.close();hdmi=null;}}
    private void liveInputs(List<TvInputs.Entry> entries,TvInputs.Layout style,boolean keepOutsideFocus,boolean appsHome){
        hdmi=new VelaHdmiBrowser(this,style,entries,selectedPort,devices,scene,new VelaHdmiBrowser.Actions(){
            public void selected(TvInputs.Entry entry){
                if(!entry.key.equals(selectedPort)){
                    selectedPort=entry.key;preferences().edit().putString("selected_port",selectedPort).apply();
                }
            }
            public void open(TvInputs.Entry entry){launchInput(entry);}
            public void identify(TvInputs.Entry entry){consumeOkUp=true;chooseProfile(entry);}
        });
        put(content,hdmi,0,0,1790,940);tiles.addAll(hdmi.rows);
        for(int i=0;i<hdmi.rows.size();i++){
            final int index=i;
            hdmi.rows.get(i).setOnKeyListener((v,key,event)->{
                if(key==KeyEvent.KEYCODE_DPAD_LEFT&&(style==TvInputs.Layout.MONITOR||index==0)){
                    if(event.getAction()==KeyEvent.ACTION_DOWN)railTarget(INPUTS).requestFocus();return true;
                }
                return false;
            });
        }
        if(appsHome)inputApps(790);
        else put(content,button(t("Ajustes da televisão","TV settings","Ajustes de la televisión"),()->openSettings(Settings.ACTION_SETTINGS)),64,806,420,58);
        footer.setText(L10n.text("OK · Open     Hold OK · Input options"));rebuildingInputs=false;
        addDrives(872);if(!keepOutsideFocus)hdmi.initial.requestFocus();
    }
    private void addDrives(int y){put(content,new VelaDrives(this),64,y,760,56);}
    private View recentCard(){org.json.JSONObject item=VelaRecentActivity.available(this);if(item.length()==0)return null;VelaRecentActivity.Card card=new VelaRecentActivity.Card(this,item,()->resumeActivity(item));put(content,card,1260,6,430,78);return card;}
    private void resumeActivity(org.json.JSONObject item){
        String profile=VelaWorkspace.active(this);if(!profile.equals(item.optString("profile")))return;
        Intent intent=VelaRecentActivity.intent(this,item);if(intent!=null){launch(intent);return;}
        if(!item.optString("kind").equals("channel")||!item.optString("scope").equals("antenna"))return;
        final int token=generation;
        LiteAntennaPlayer previousPlayer=player;
        VelaPlaybackPanel previousMenu=channelMenu;
        int toolsPage=hub==null?-1:hub.page();
        ExecutorService resolve=new ThreadPoolExecutor(0,1,3,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1));
        jobs.add(resolve.submit(()->{List<LiveTvData.Channel> all=Collections.emptyList();LiveTvData.Channel found=null;
            try{all=createAntennaData().channels(new CancellationSignal());found=LiteChannelPersonal.resolveActivity(this,item.optString("key"),all);}catch(Exception unavailable){}finally{resolve.shutdown();}
            List<LiveTvData.Channel> catalog=all;LiveTvData.Channel channel=found;main.post(()->{
                if(!visible||generation!=token||!profile.equals(VelaWorkspace.active(this)))return;
                if(player!=previousPlayer||channelMenu!=previousMenu||(hub==null?-1:hub.page())!=toolsPage)return;
                if(channel==null){
                    Toast.makeText(this,L10n.text("This channel is no longer available."),Toast.LENGTH_SHORT).show();
                    return;
                }
                if(channelMenu!=null)channelMenu.close();
                if(hub!=null)hub.close();
                closeTelevision();
                section=TV;
                playAntenna(channel,catalog);
            });
        }));
    }
    private FrameLayout tile(String title,String subtitle,int slot,int columns,Runnable action){
        FrameLayout card=new FrameLayout(this);card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);card.setClipChildren(false);FrameLayout well=new FrameLayout(this);well.setBackground(plate(VelaTheme.CARD,42));put(card,well,24,0,288,288);
        TextView label=text(title,25,VelaTheme.WHITE);label.setGravity(Gravity.CENTER);put(card,label,0,302,336,42);TextView detail=text(subtitle,18,VelaTheme.SECONDARY);detail.setGravity(Gravity.CENTER);put(card,detail,0,349,336,32);
        put(content,card,slot%columns*410,slot/columns*390,336,382);card.setOnClickListener(v->action.run());card.setOnFocusChangeListener((v,f)->{GradientDrawable bg=plate(f?VelaTheme.RAISED:VelaTheme.CARD,42);if(f)bg.setStroke(2,VelaTheme.WHITE);well.setBackground(bg);});tiles.add(card);edgeNavigation(card,slot,columns);return card;
    }
    private void launchInput(TvInputs.Entry entry){launch(new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUriForPassthroughInput(entry.inputId)));}
    private void launch(Intent intent){if(VelaSessions.blocked(this)&&intent.getAction()!=null&&intent.getAction().startsWith("android.settings.")){tools(4);return;}try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException unavailable){Toast.makeText(this,t("A TV não permite abrir esta opção.","This option cannot be opened on this TV.","La TV no permite abrir esta opción."),Toast.LENGTH_SHORT).show();}}
    private void renderTelevision(){
        heading.setText(VelaWorkspace.prefs(this,"lite_tv").getBoolean("channel_view",false)?VelaLayout.title(this,"tv"):L10n.text("Guide"));guide=new LiteAntennaGuide(this,createAntennaData(),scene,new LiteAntennaGuide.Host(){public void navigation(){LiteHomeActivity.this.railTarget(TV).requestFocus();}public void permission(){requestPermissions(new String[]{"android.permission.READ_TV_LISTINGS"},41);}public void nativeTv(){openNativeTv(null);}public void play(LiveTvData.Channel ch,List<LiveTvData.Channel> channels){playAntenna(ch,channels);}public void longPress(){consumeOkUp=true;}public boolean ownsFocus(){return hub==null&&!sidebarOpen&&stage.getVisibility()==View.VISIBLE;}public boolean header(View from){if(focusHeader(from))return true;navigation();return true;}});put(content,guide,0,0,1790,940);if(!sidebarOpen)guide.focusContent();
    }
    private void openNativeTv(LiveTvData.Channel channel){if(channel!=null){launch(new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUri(channel.providerId)));return;}LiteCatalog.Tuner tuner=readTuner();if(tuner!=null)launch(tuner.intent);else openSettings(Settings.ACTION_SETTINGS);}
    private void playAntenna(LiveTvData.Channel channel,List<LiveTvData.Channel> channels){if(headerWidgets!=null)headerWidgets.stop();resetContent();setSidebar(false);stage.setVisibility(View.GONE);player=new LiteAntennaPlayer(this,createAntennaData(),channel,channels,new LiteAntennaPlayer.Host(){public void exit(){show(TV,false);}public void nativeTv(LiveTvData.Channel ch){openNativeTv(ch);}});windowRoot.addView(player,new FrameLayout.LayoutParams(-1,-1));}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(voiceSearchUI!=null&&voiceSearchUI.permission(request))return;if(request==41&&visible&&section==TV){if(guide!=null)guide.reload(true);else show(TV,false);}}
    private void loadApps(){
        heading.setText(VelaLayout.title(this,"apps"));put(content,text(t("Carregando aplicativos…","Loading apps…","Cargando aplicaciones…"),30,VelaTheme.SECONDARY),0,100,1300,70);
        // Only the visible page owns icons. Remove cancelled tasks before the next 12 are queued.
        worker=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(12),
            r->new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);r.run();},"vela-lite-apps"));
        worker.allowCoreThreadTimeOut(true);
        int token=generation;
        jobs.add(worker.submit(()->{List<LiteCatalog.App> found;try{found=readApps();}catch(RuntimeException unavailable){found=Collections.emptyList();}List<LiteCatalog.App> result=found;main.post(()->{if(!visible||section!=APPS||token!=generation)return;apps=new ArrayList<>(result);List<String> order=VelaLayout.apps(this);if(!order.isEmpty())apps.sort(Comparator.comparingInt(app->{int at=order.indexOf(app.component.getPackageName());return at<0?10000:at;}));renderAppsPage();});}));
    }
    private final VelaAppActions.GridCursor appCursor=new VelaAppActions.GridCursor();
    private void renderAppsPage(){renderAppsPage(false);}
    private void renderAppsPage(boolean focusVisibility){
        appCursor.clear();
        renderAppsPage(focusVisibility,0);
    }
    private boolean appKey(int position,int total,int key,KeyEvent event){
        int page=appCursor.pageDirection(key);
        if(page!=0){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
                int target=appCursor.move(position,total,2,page);
                if(target!=position){
                    appPage=target/12;
                    renderAppsPage(false,target%12);
                }
            }
            return true;
        }
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        int slot=position%12;
        if(key==KeyEvent.KEYCODE_DPAD_LEFT&&slot%6==0){
            railTarget(APPS).requestFocus();
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&(slot%6==5||slot==tiles.size()-1))return true;
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)appCursor.clear();
        if((key==KeyEvent.KEYCODE_DPAD_DOWN&&slot<6&&tiles.size()>6)
                ||(key==KeyEvent.KEYCODE_DPAD_UP&&slot>=6)){
            int direction=key==KeyEvent.KEYCODE_DPAD_UP?-1:1;
            tiles.get(appCursor.move(position,total,1,direction)%12).requestFocus();
            return true;
        }
        return false;
    }
    private void renderAppsPage(boolean focusVisibility,int selectedSlot){
        if(!visible||section!=APPS||worker==null)return;
        discardViews();for(ImageView image:appImages)image.setImageDrawable(null);appImages.clear();for(Future<?> job:jobs)job.cancel(true);jobs.clear();worker.purge();generation++;int token=generation;
        Set<String> hidden=VelaLayout.hiddenApps(this);
        List<LiteCatalog.App> visibleApps=new ArrayList<>(apps);
        visibleApps.removeIf(app->hidden.contains(app.key));
        VelaAppActions.toolbarSurface(content);
        TextView visibility=button(L10n.text("Visible apps"),()->{});
        visibility.setId(View.generateViewId());
        visibility.setOnKeyListener(this::widgetsUp);
        visibility.setOnClickListener(v->{
            Map<String,String> names=new LinkedHashMap<>();
            for(LiteCatalog.App app:apps)names.put(app.key,app.title);
            VelaAppActions.visibility(this,v,names,()->renderAppsPage(true));
        });
        VelaAppActions.toolbarAction(visibility,VelaTheme.Mark.VISIBLE);
        put(content,visibility,410,18,273,56);
        TextView folders=button(L10n.text("Organize"),()->tools(6));
        folders.setId(View.generateViewId());
        folders.setOnKeyListener(this::widgetsUp);
        VelaAppActions.toolbarAction(folders,VelaTheme.Mark.ORGANIZE);
        put(content,folders,211,18,194,56);
        View recent=recentCard();
        TextView history=button(L10n.text("Recent apps"),()->{});
        TextView installed=button(L10n.text("Recently installed"),()->{});
        installed.setOnClickListener(v->VelaAppActions.installed(this,v,this::launch));
        installed.setId(View.generateViewId());installed.setOnKeyListener(this::widgetsUp);
        VelaAppActions.toolbarAction(installed,VelaTheme.Mark.DOWNLOAD);
        put(content,installed,944,18,300,56);
        history.setOnClickListener(v->VelaAppActions.recent(this,this::launch,()->{
            if(recent!=null&&VelaRecentActivity.available(this).length()==0){
                recent.setVisibility(View.GONE);
                installed.setNextFocusRightId(View.NO_ID);
                for(View tile:tiles)if(tile.getNextFocusUpId()==recent.getId())tile.setNextFocusUpId(installed.getId());
            }
        }));
        history.setId(View.generateViewId());history.setOnKeyListener(this::widgetsUp);
        VelaAppActions.toolbarAction(history,VelaTheme.Mark.HISTORY);
        put(content,history,688,18,249,56);
        folders.setNextFocusRightId(visibility.getId());visibility.setNextFocusLeftId(folders.getId());
        visibility.setNextFocusRightId(history.getId());history.setNextFocusLeftId(visibility.getId());
        history.setNextFocusRightId(installed.getId());installed.setNextFocusLeftId(history.getId());
        if(recent!=null){
            recent.setOnKeyListener(this::widgetsUp);
            installed.setNextFocusRightId(recent.getId());recent.setNextFocusLeftId(installed.getId());
        }
        TextView total=text(VelaAppActions.countLabel(visibleApps.size()),22,VelaTheme.SECONDARY);
        total.setTypeface(Ui.displaySemibold);
        total.setAutoSizeTextTypeUniformWithConfiguration(16,22,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        total.setGravity(Gravity.CENTER);
        put(content,total,87,15,116,62);

        int pages=Math.max(1,(visibleApps.size()+11)/12);
        appPage=Math.min(appPage,pages-1);
        int start=appPage*12;
        float cardSize=new float[]{.84f,1f,1.04f}[VelaLayout.size(this,"apps",1)];
        for(int i=start;i<Math.min(start+12,visibleApps.size());i++){
            LiteCatalog.App app=visibleApps.get(i);
            int slot=i-start;
            FrameLayout card=new FrameLayout(this);
            card.setId(View.generateViewId());
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setDefaultFocusHighlightEnabled(false);
            card.setScaleX(cardSize);
            card.setScaleY(cardSize);
            card.setContentDescription(app.title);
            put(content,card,38+slot%6*290,151+slot/6*301,264,233);

            FrameLayout well=new FrameLayout(this);
            well.setBackground(plate(VelaTheme.CARD,39));
            well.setClipToOutline(true);
            put(card,well,45,10,174,174);
            ImageView image=new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            put(well,image,0,0,174,174);
            appImages.add(image);
            TextView label=text(app.title,23,VelaTheme.SECONDARY);
            VelaAppActions.formatCaption(label);
            FrameLayout.LayoutParams caption=new FrameLayout.LayoutParams(-2,38,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            caption.topMargin=195;
            card.addView(label,caption);

            card.setOnClickListener(v->launch(app.intent()));
            card.setOnLongClickListener(v->{
                VelaAppActions.details(this,app.component.getPackageName(),this::launch);
                return true;
            });
            card.setOnFocusChangeListener((v,focused)->{
                VelaAppActions.focusApp(well,label,focused,null);
                well.setElevation(focused?10:0);
                if(focused&&slot<6){
                    View above=content.findViewById(v.getNextFocusUpId());
                    if(above!=null)above.setNextFocusDownId(v.getId());
                }
            });
            tiles.add(card);
            int position=start+slot,totalApps=visibleApps.size();
            card.setOnKeyListener((v,key,event)->appKey(position,totalApps,key,event));
            if(slot<6){
                View above=recent!=null&&slot>=4?recent:slot>=3?installed:slot>=2?history:slot==1?visibility:folders;
                card.setNextFocusUpId(above.getId());
            }
            jobs.add(worker.submit(()->{
                Bitmap result;
                try{
                    Drawable icon=getPackageManager().getActivityIcon(app.component);
                    if(Thread.currentThread().isInterrupted())return;
                    result=VelaAppActions.renderIcon(icon,128);
                }catch(PackageManager.NameNotFoundException|RuntimeException unavailable){return;}
                if(result==null)return;
                if(Thread.currentThread().isInterrupted()){result.recycle();return;}
                main.post(()->{
                    if(visible&&section==APPS&&token==generation)image.setImageBitmap(result);
                    else result.recycle();
                });
            }));
        }
        if(!tiles.isEmpty()){folders.setNextFocusDownId(tiles.get(0).getId());visibility.setNextFocusDownId(tiles.get(Math.min(1,tiles.size()-1)).getId());history.setNextFocusDownId(tiles.get(Math.min(2,tiles.size()-1)).getId());installed.setNextFocusDownId(tiles.get(Math.min(3,tiles.size()-1)).getId());if(recent!=null)recent.setNextFocusDownId(tiles.get(0).getId());}else{tiles.add(visibility);}if(visibleApps.isEmpty())put(content,text(L10n.text(apps.isEmpty()?"No apps available.":"Choose Visible apps to show apps here."),32,VelaTheme.SECONDARY),0,110,1500,60);
        if(pages>1){
            paging(appPage,pages,()->{appPage--;renderAppsPage();},()->{appPage++;renderAppsPage();});
            put(content,text("CH +/−",21,VelaTheme.SECONDARY),1200,872,120,42);
        }
        footer.setText(visibleApps.isEmpty()?"":VelaAppActions.appHint());
        // App discovery can finish after Back has already restored the rail.
        if(!sidebarOpen){
            View target=focusVisibility?visibility:tiles.get(Math.min(selectedSlot,tiles.size()-1));
            headerWidgets.returnTo(target);
            target.requestFocus();
        }
    }
    private void paging(int page,int pages,Runnable before,Runnable after){TextView prev=button("‹",before),next=button("›",after);prev.setEnabled(page>0);prev.setFocusable(page>0);prev.setAlpha(page>0?1f:.3f);next.setEnabled(page+1<pages);next.setFocusable(page+1<pages);next.setAlpha(page+1<pages?1f:.3f);put(pager,prev,0,0,82,62);TextView count=text((page+1)+" / "+pages,21,VelaTheme.SECONDARY);count.setGravity(Gravity.CENTER);put(pager,count,90,0,160,62);put(pager,next,268,0,82,62);}
    private void chooseProfile(TvInputs.Entry entry){
        inputSource.stop();main.removeCallbacks(inputsChanged);resetContent();section=PROFILE;editing=entry;heading.setText(entry.port+" · "+L10n.text("Input options"));
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);put(content,scroll,0,0,1600,770);String chosen=TvInputs.preset(this,entry.key);
        VelaHdmiPorts.actions(this,list,entry,()->{selectedPort=entry.key;show(INPUTS,false);});
        for(String profile:TvInputs.PRESETS){TextView item=button(TvInputs.name(profile)+(profile.equals(chosen)?"  ✓":""),()->{TvInputs.assign(this,entry.key,profile);selectedPort=entry.key;show(INPUTS,false);});item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(30,0,30,0);LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,76);params.bottomMargin=12;list.addView(item,params);}list.getChildAt(0).requestFocus();footer.setText(t("O modelo só aparece com conexão ativa. Voltar · Cancelar","A device model is shown only with an active connection. Back · Cancel","El modelo solo aparece con conexión activa. Atrás · Cancelar"));
        if(!sidebarOpen)VelaFocus.enter(content);
    }
    private void renderSettings(int destination){
        if(destination==TV_SETTINGS)settingsCategory=0;else if(destination==APPEARANCE)settingsCategory=1;else if(destination==UPDATES)settingsCategory=2;else if(destination==LICENSES)settingsCategory=4;section=SETTINGS;heading.setText(t("Ajustes","Settings","Ajustes"));styleNavigation();settingsView=new LiteSettingsView(this,updates,settingsCategory,new LiteSettingsView.Host(){public void navigation(){LiteHomeActivity.this.navigation[SETTINGS].requestFocus();}public void category(int page){settingsCategory=page;}public void homeSettings(){openSettings(Settings.ACTION_HOME_SETTINGS);}public void systemSettings(){openSettings(Settings.ACTION_SETTINGS);}public void antenna(){openNativeTv(null);}public void appearance(){headerWidgets.start();stage.invalidate();}public void install(){updates.requestInstall(LiteHomeActivity.this);}});put(content,settingsView,0,0,1790,940);
    }
    boolean canShowInstaller(){return visible&&hub==null&&player==null;}
    private void refreshUpdates(){if(visible&&!updates.busy()&&updates.requested()&&getPackageManager().canRequestPackageInstalls())updates.resumeInstall(this);if(visible&&settingsView!=null)settingsView.refreshUpdates();}
    private void openSettings(String action){Intent intent=new Intent(action);if(intent.resolveActivity(getPackageManager())==null)intent=new Intent(Settings.ACTION_SETTINGS);launch(intent);}
    private void remoteAction(String action){
        if(!action.equals("voice")&&voiceSearchUI!=null)voiceSearchUI.cancel();
        if(VelaConnectionSettings.isTarget(action)){VelaConnectionSettings.open(this,action);return;}
        if(action.equals("voice")){voiceSearch();return;}if(action.equals("search")){tools(0);return;}if(action.equals("profiles")){tools(4);return;}if(action.equals("widgets")){tools(VelaHub.WIDGETS);return;}
        if(action.startsWith("app:")){String pkg=action.substring(4);android.content.pm.PackageManager pm=getPackageManager();Intent intent=pm.getLeanbackLaunchIntentForPackage(pkg);if(intent==null)intent=pm.getLaunchIntentForPackage(pkg);if(intent!=null)try{startActivity(intent);return;}catch(android.content.ActivityNotFoundException|SecurityException unavailable){}android.widget.Toast.makeText(this,L10n.text("App unavailable"),android.widget.Toast.LENGTH_SHORT).show();return;}
        if(action.equals("home"))show(startSection(),false);else if(action.equals("tv"))show(TV,false);else if(action.equals("apps"))show(APPS,false);else if(action.equals("inputs"))show(INPUTS,false);else if(action.equals("settings"))show(SETTINGS,false);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){if(channelMenu!=null){if(channelHeld&&TvRemotePress.select(event.getKeyCode())){if(event.getAction()==KeyEvent.ACTION_UP){channelHeld=false;return true;}if(event.getRepeatCount()>0)return true;channelHeld=false;}return channelMenu.remote(event)||super.dispatchKeyEvent(event);}if(hub!=null&&hub.testingRemote()){if(remote!=null)remote.cancel();return hub.remote(event)||super.dispatchKeyEvent(event);}if(remote==null)remote=new VelaRemote.Dispatcher(this,new VelaRemote.Dispatcher.Host(){public void activate(String action){remoteAction(action);}public void replay(KeyEvent original){dispatchKeyEvent(original);}});if(remote.dispatch(event))return true;if(voiceSearchUI!=null&&voiceSearchUI.remote(event))return true;if(VelaVoice.key(event.getKeyCode())){if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())voiceSearch();return true;}if(hub!=null){if(hub.remote(event))return true;KeyEvent mapped=VelaRemote.gamepad(event);if(mapped!=event&&hub.remote(mapped))return true;return super.dispatchKeyEvent(mapped);}event=VelaRemote.gamepad(event);if(consumeOkUp&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_CENTER||event.getKeyCode()==KeyEvent.KEYCODE_ENTER)){if(event.getAction()==KeyEvent.ACTION_UP)consumeOkUp=false;return true;}if(player!=null&&player.remote(event))return true;if(guide!=null&&guide.remote(event))return true;return super.dispatchKeyEvent(event);}
    @Override public void onBackPressed(){if(voiceSearchUI!=null&&voiceSearchUI.active()){voiceSearchUI.cancel();return;}if(guide!=null&&guide.back())return;if(sidebarOpen){returnContent();return;}if(hub!=null){hub.close();return;}if(player!=null){show(TV,false);return;}if(settingsView!=null&&settingsView.back())return;if(section==PROFILE)show(INPUTS,false);else if(section==LICENSES||section==TV_SETTINGS||section==UPDATES||section==APPEARANCE)show(SETTINGS,false);else if(!railTarget(section).hasFocus())railTarget(section).requestFocus();else if(section!=INPUTS)show(INPUTS,true);}

    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==VelaDrives.PICK_FILE){VelaDrives.fileResult(this,result,data);return;}if(request==UpdateInstaller.REQUEST)UpdateInstaller.release(this,LiteUpdateManager.authority(this));if(request==VelaVoice.REQUEST){voice.result(this,result,data);deliverVoice();return;}if(request==VelaHub.EXPORT||request==VelaHub.IMPORT){if(hub==null)tools(1);hub.result(request,result,data);}}
    @Override public void widgetProgramme(){tools(3);if(hub!=null&&hub.page()==3)hub.upcoming();}
    @Override public void tools(int page){
        if(VelaSessions.blocked(this)&&page!=0&&page!=3&&page!=8)page=4;
        stopSync();
        if(hub!=null){hub.close();if(destroying)return;}if(programmes!=null)programmes.pause();toolsReturnFocus=rail.hasFocus()||headerWidgets.hasFocus()?getCurrentFocus():null;toolsStart=VelaLayout.start(this);inputSource.stop();resetContent();setSidebar(false);content.setVisibility(View.INVISIBLE);pager.setVisibility(View.INVISIBLE);footer.setVisibility(View.INVISIBLE);heading.setText(L10n.text(page==8?"What to watch":"Personalisation"));
        hub=new VelaHub(this,new LiteToolsData(this){
            public void readingChanged(){stage.requestLayout();}
            public void activate(VelaHub.Hit hit){if(hit.value instanceof Intent)launch((Intent)hit.value);else if(hit.value instanceof TvInputs.Entry){TvInputs.Entry e=(TvInputs.Entry)hit.value;launch(new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUriForPassthroughInput(e.inputId)));}else if(hit.value instanceof LiveTvData.Channel){section=TV;LiveTvData.Channel c=(LiveTvData.Channel)hit.value;playAntenna(c,Collections.singletonList(c));}}
            public boolean navigation(){railTarget(hub!=null&&hub.page()==8?TV:SETTINGS).requestFocus();return true;}
            public boolean header(View from){return focusHeader(from);}
            public void title(String label){heading.setText(label);styleNavigation();}
            public void contentFocused(){setSidebar(false);}
            public void closed(boolean changed){hub=null;content.setVisibility(View.VISIBLE);pager.setVisibility(View.VISIBLE);footer.setVisibility(View.VISIBLE);View restore=toolsReturnFocus;toolsReturnFocus=null;if(destroying)return;if(changed){buildShell();if(!Objects.equals(toolsStart,VelaLayout.start(LiteHomeActivity.this)))section=startSection();}if(visible)show(section==PROFILE?INPUTS:section,false);if(!changed&&restore!=null&&restore.isAttachedToWindow()&&restore.isShown()&&restore.requestFocus()&&rail.hasFocus())setSidebar(true);scanProgrammes();startSync();}
        },page,true);put(shell,hub,112,116,1790,940);rail.bringToFront();styleNavigation();
    }
    private final class Stage extends FrameLayout {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Stage(){super(LiteHomeActivity.this);setWillNotDraw(false);setClipChildren(true);}
        protected void onMeasure(int widthSpec,int heightSpec){int width=MeasureSpec.getSize(widthSpec),height=MeasureSpec.getSize(heightSpec);setMeasuredDimension(width,height);if(getChildCount()>0)getChildAt(0).measure(MeasureSpec.makeMeasureSpec(1920,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(1080,MeasureSpec.EXACTLY));}
        protected void onLayout(boolean changed,int l,int t,int r,int b){if(getChildCount()==0)return;View child=getChildAt(0);float safe=1-2*VelaReading.margin(LiteHomeActivity.this);float scale=Math.min(getWidth()*safe/1920f,getHeight()*safe/1080f);child.setPivotX(0);child.setPivotY(0);child.setScaleX(scale);child.setScaleY(scale);int x=(int)((getWidth()-1920*scale)/2),y=(int)((getHeight()-1080*scale)/2);child.layout(x,y,x+1920,y+1080);}
        protected void onSizeChanged(int w,int h,int oldW,int oldH){paint.setShader(new RadialGradient(w*.24f,h*.08f,Math.min(w/1920f,h/1080f)*1650,new int[]{VelaTheme.CANVAS_LIGHT,VelaTheme.CANVAS_MID,VelaTheme.BACKGROUND},new float[]{0,.5f,1},Shader.TileMode.CLAMP));}
        protected void onDraw(Canvas canvas){if(preferences().getBoolean("black_background",VelaStyle.minimal(LiteHomeActivity.this)))canvas.drawColor(Color.BLACK);else canvas.drawRect(0,0,getWidth(),getHeight(),paint);}
    }
    private final class Glyph extends View {
        private final int kind;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF rect=new RectF();
        Glyph(int kind){super(LiteHomeActivity.this);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        protected void onDraw(Canvas c){c.save();c.scale(getWidth()/100f,getHeight()/100f);paint.setColor(VelaTheme.WHITE);paint.setStrokeWidth(2);paint.setStyle(Paint.Style.STROKE);
            if(kind==2){paint.setStyle(Paint.Style.FILL);for(int x=0;x<3;x++)for(int y=0;y<3;y++){rect.set(12+x*29,12+y*29,31+x*29,31+y*29);c.drawRoundRect(rect,5,5,paint);}}
            else if(kind==3){c.drawCircle(50,50,26,paint);c.drawCircle(50,50,9,paint);for(int i=0;i<8;i++){double angle=i*Math.PI/4;c.drawLine(50+(float)Math.cos(angle)*27,50+(float)Math.sin(angle)*27,50+(float)Math.cos(angle)*40,50+(float)Math.sin(angle)*40,paint);}}
            else{rect.set(10,22,90,77);c.drawRoundRect(rect,8,8,paint);c.drawLine(50,78,50,89,paint);c.drawLine(32,90,68,90,paint);if(kind==1){c.drawLine(32,8,50,21,paint);c.drawLine(68,8,50,21,paint);}else{paint.setTypeface(Typeface.create("sans-serif-medium",0));paint.setStyle(Paint.Style.FILL);paint.setTextSize(13);paint.setTextAlign(Paint.Align.CENTER);c.drawText("HDMI",50,56,paint);}}c.restore();
        }
    }
}
