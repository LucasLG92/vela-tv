package tv.vela.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.TextView;
import java.util.Objects;

/**
 * The Vela home screen (Android's "Home" role in Vela mode). It runs in the :home process: if it crashes,
 * the safety net in the main process keeps working. On the 3rd crash within 5 min, the Watchdog gives the home screen
 * back to the TV's original one.
 */
public class HomeActivity extends Activity implements VelaHub.Owner {
    private CinemaHomeView home;
    private android.content.BroadcastReceiver packageReceiver;
    private VelaAutoTune.Session autoTune;
    private void resumeAutoTune(){if(autoTune==null)autoTune=new VelaAutoTune.Session(this,new VelaAutoTune.Host(){public String source(){return LiveTvData.source(HomeActivity.this);}public boolean allowed(){return foreground&&home!=null;}public void tune(VelaAutoTune.Plan plan){if(channelMenu!=null)channelMenu.close();afterTools(view->{try{view.resumeActivity(plan.activity(VelaWorkspace.active(HomeActivity.this)));}catch(org.json.JSONException unavailable){}});}});autoTune.resume();}
    private boolean channelHeld;private VelaPlaybackPanel channelMenu;private VelaHub hub;private String toolsProfile;private int toolsDestination;private Bundle toolsPanels;private android.view.View toolsReturnFocus;private VelaProgrammeRefresh programmes;private final android.os.Handler toolsMain=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable programmeTick=new Runnable(){public void run(){if(!foreground)return;scanProgrammes();toolsMain.postDelayed(this,60000);}};
    private void scanProgrammes(){
        if(hub!=null||"[]".equals(VelaShows.prefs(this).getString("rules","[]")))return;
        if(programmes==null)programmes=new VelaProgrammeRefresh(this);
        programmes.check(new FullToolsData(this){
            public void activate(VelaHub.Hit hit){}
            public void closed(boolean changed){}
        });
    }
    private VelaSync sync;
    private void stopSync(){if(sync!=null){sync.close();sync=null;}}
    private void startSync(){stopSync();if(!foreground||hub!=null||VelaSessions.guest(this))return;sync=new VelaSync(this);sync.resume(()->{if(foreground&&hub==null)recreate();});}
    @Override public void channelOptions(String name,Runnable favorite,VelaShows.Airing airing){if(channelMenu!=null)channelMenu.close();android.view.View restore=getCurrentFocus();channelHeld=true;channelMenu=VelaChannelMenu.show(this,(android.widget.FrameLayout)findViewById(android.R.id.content),name,favorite,airing,()->toolsGuide(name),()->{channelMenu=null;if(restore!=null&&restore.isAttachedToWindow())restore.requestFocus();});}
    @Override public void programmeDetails(VelaShows.Airing airing){tools(8);if(hub!=null)hub.programme(airing);}
    @Override public void toolsStyles(){tools(6);if(hub!=null)hub.styles();}
    @Override public void toolsLayout(){tools(6);if(hub!=null)hub.editHome();}
    @Override public void toolsGuide(String name){tools(9);if(hub!=null)hub.guideFix(name);}
    private boolean destroying;
    private VelaRemote.Dispatcher remote;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener reading=()->{if(home!=null)VelaReading.apply(home);};
    private boolean foreground;
    private final VelaVoice.Session voice=new VelaVoice.Session();
    private VelaVoiceSearch voiceSearchUI;
    @Override public boolean requestVoice(){
        if(!foreground)return false;
        if(voiceSearchUI==null)voiceSearchUI=new VelaVoiceSearch(this,new VelaVoiceSearch.Host(){
            public void phrase(String text){if(!foreground)return;if(hub==null)tools(0);if(hub!=null)hub.voiceQuery(VelaVoice.parse(text));}
            public void keyboard(){
                if(hub==null)tools(0);
                if(hub!=null)hub.searchKeyboard();
            }
        });
        return voiceSearchUI.start();
    }
    private boolean deliverVoice(){if(!foreground||home==null)return false;VelaVoice.Request request=voice.take(this);if(request==null)return false;if(hub==null)tools(0);if(hub!=null)hub.voiceQuery(request);return true;}
    private boolean receiveSearch(Intent intent){if(!voice.intent(this,intent))return false;intent.setAction(null);intent.removeExtra(android.app.SearchManager.QUERY);deliverVoice();return true;}
    private void voiceSearch(){requestVoice();}
    @Override public boolean onSearchRequested(){voiceSearch();return true;}
    boolean foreground(){return foreground;}
    TvInputs.Source createInputsSource(){return new TvInputs.SystemSource(this);}
    PlexClient createPlexClient(){return new PlexClient(this);}
    boolean canShowInstaller(){return foreground&&!VelaSessions.blocked(this)&&hub==null&&home!=null&&home.canShowInstaller();}

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);Watchdog.install(this);if(VelaEdition.route(this,"full"))return;voice.restore(savedInstanceState);long homeCreated=android.os.SystemClock.elapsedRealtimeNanos();
        if (Watchdog.crashedTooOften(this)) {
            // Don't try to draw again: only show a notice while the main process restores the original home screen.
            HomeMode.requestRevertHome(this);
            TextView t = new TextView(this);
            t.setText(Ui.tr("O Início do Vela teve um problema.\nVoltando para o Início original da TV…",
                    "Vela's home screen ran into a problem.\nGoing back to the TV's original home screen…", "El inicio de Vela ha tenido un problema.\nVolviendo al inicio original de la TV…"));
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(Color.rgb(7, 11, 30));
            setContentView(t);
            return;
        }
        Ui.init(this);
        boolean setup=Personalization.needed(this);
        home = new CinemaHomeView(this);
        packageReceiver=LiteCatalog.watchPackages(this,pkg->home.packagesChanged(pkg,foreground&&hub==null));
        setContentView(home);VelaPerformance.firstFrame(home,homeCreated);
        if(savedInstanceState!=null&&savedInstanceState.containsKey("velaScreens"))home.restorePanels(savedInstanceState.getBundle("velaScreens"));else if("settings".equals(getIntent().getStringExtra("velaEntry")))home.settings();else if(setup)home.route(new Intent(this,SetupActivity.class));else startPending=true;
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        getWindow().setBackgroundDrawable(null);
        home.getViewTreeObserver().addOnGlobalLayoutListener(reading);
        int tools=savedInstanceState==null?getIntent().getIntExtra("velaTools",-1):savedInstanceState.getInt("velaTools",-1);getIntent().removeExtra("velaTools");if(tools>=0)tools(tools);
        receiveSearch(getIntent());
    }

    // Let Android draw the interactive launcher before background housekeeping.
    // Auto-tuning and a pending install still resume immediately.
    private final Runnable maintenance=()->{
        if(!foreground)return;
        Updates.automatic(this);
        toolsMain.removeCallbacks(programmeTick);
        programmeTick.run();
        VelaShows.schedule(this);
        if(sync==null)startSync();
    };
    private boolean startPending;
    private String toolsStart;
    @Override protected void onResume() {
        super.onResume();VelaPerformance.foreground(this);if(isFinishing()||home==null||VelaEdition.route(this,"full"))return;
        foreground=true;if(voiceSearchUI!=null)voiceSearchUI.resume();
        if(home!=null&&hub==null){if(!startPending||!home.openStart())home.resume();startPending=false;if(!home.showingUpdates())Updates.resumeInstallation(this);}else if(home!=null)home.resumeTools();
        home.post(maintenance);
        if(!deliverVoice()&&hub!=null)hub.resumeSearch();resumeAutoTune();
    }

    @Override protected void onPause() {
        foreground=false;if(home!=null)home.removeCallbacks(maintenance);if(voiceSearchUI!=null)voiceSearchUI.pause();if(autoTune!=null)autoTune.pause();if(remote!=null)remote.cancel();stopSync();toolsMain.removeCallbacksAndMessages(null);if(programmes!=null)programmes.pause();
        if(hub!=null)hub.pause();
        if (home != null) home.pause();
        if(channelMenu!=null)channelMenu.close();super.onPause();
    }

    @Override protected void onStop() {
        if(home!=null)home.releaseImages();
        super.onStop();
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);VelaPerformance.trim(level);
        if(home!=null)home.trimMemory();
    }
    @Override public void onLowMemory() {
        super.onLowMemory();VelaPerformance.pressure();
        if(home!=null)home.trimMemory();
    }

    /** Home returns to the opening page with the sidebar closed and the main action focused. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);if(voiceSearchUI!=null)voiceSearchUI.cancel();
        setIntent(intent);
        if(VelaEdition.route(this,"full"))return;
        if(receiveSearch(intent))return;
        if(intent.hasExtra("velaTools")){int page=intent.getIntExtra("velaTools",0);intent.removeExtra("velaTools");tools(page);return;}
        if(hub!=null)hub.close();
        if(home!=null){if("settings".equals(intent.getStringExtra("velaEntry")))home.settings();else home.reset(foreground);}
    }

    @Override public void onBackPressed(){if(voiceSearchUI!=null&&voiceSearchUI.active()){voiceSearchUI.cancel();return;}super.onBackPressed();}

    @Override protected void onDestroy() {
        if(packageReceiver!=null){unregisterReceiver(packageReceiver);packageReceiver=null;}
        destroying=true;if(voiceSearchUI!=null)voiceSearchUI.cancel();if(autoTune!=null)autoTune.close();if(programmes!=null)programmes.close();toolsMain.removeCallbacksAndMessages(null);if(hub!=null)hub.close();if(home!=null&&home.getViewTreeObserver().isAlive())home.getViewTreeObserver().removeOnGlobalLayoutListener(reading);
        if (home != null) home.destroy();
        super.onDestroy();
    }

    private void remoteAction(String action){
        if(!action.equals("voice")&&voiceSearchUI!=null)voiceSearchUI.cancel();
        if(VelaConnectionSettings.isTarget(action)){VelaConnectionSettings.open(this,action);return;}
        if(action.equals("voice")){voiceSearch();return;}if(action.equals("search")){tools(0);return;}if(action.equals("profiles")){tools(4);return;}if(action.equals("widgets")){tools(VelaHub.WIDGETS);return;}
        if(action.startsWith("app:")){String pkg=action.substring(4);android.content.pm.PackageManager pm=getPackageManager();Intent intent=pm.getLeanbackLaunchIntentForPackage(pkg);if(intent==null)intent=pm.getLaunchIntentForPackage(pkg);if(intent!=null)try{startActivity(intent);return;}catch(android.content.ActivityNotFoundException|SecurityException unavailable){}android.widget.Toast.makeText(this,L10n.text("App unavailable"),android.widget.Toast.LENGTH_SHORT).show();return;}
        afterTools(view->{if(action.equals("home"))view.reset();else if(action.equals("tv"))view.navigateSection(6);else if(action.equals("apps"))view.navigateSection(4);else if(action.equals("inputs"))view.navigateSection(5);else if(action.equals("settings"))view.settings();});
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {if(channelMenu!=null){if(channelHeld&&TvRemotePress.select(event.getKeyCode())){if(event.getAction()==KeyEvent.ACTION_UP){channelHeld=false;return true;}if(event.getRepeatCount()>0)return true;channelHeld=false;}return channelMenu.remote(event)||super.dispatchKeyEvent(event);}
        if(hub!=null&&hub.testingRemote()){if(remote!=null)remote.cancel();return hub.remote(event)||super.dispatchKeyEvent(event);}if(remote==null)remote=new VelaRemote.Dispatcher(this,new VelaRemote.Dispatcher.Host(){public void activate(String action){remoteAction(action);}public void replay(KeyEvent original){dispatchKeyEvent(original);}});if(remote.dispatch(event))return true;if(voiceSearchUI!=null&&voiceSearchUI.remote(event))return true;if(VelaVoice.key(event.getKeyCode())){if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())voiceSearch();return true;}
        if(hub!=null){if(hub.remote(event))return true;KeyEvent mapped=VelaRemote.gamepad(event);if(mapped!=event&&hub.remote(mapped))return true;return super.dispatchKeyEvent(mapped);}
        event=VelaRemote.gamepad(event);

        if (home != null && home.onKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if(voiceSearchUI!=null&&voiceSearchUI.permission(requestCode))return;
        if(home!=null&&home.permissionResult(requestCode,permissions,results))return;
        if(requestCode==80 && home!=null)home.loadYouTube();
    }

    @Override public void startActivity(Intent intent){
        if(home!=null){
            if(VelaSessions.blocked(this)&&(intent.getComponent()!=null&&intent.getComponent().getPackageName().equals(getPackageName())&&!intent.getComponent().getClassName().equals(HomeActivity.class.getName())||intent.getAction()!=null&&intent.getAction().startsWith("android.settings."))){tools(4);return;}
            if(intent.getComponent()!=null&&intent.getComponent().getClassName().equals(HomeActivity.class.getName())){home.reset();return;}
            if(home.route(intent))return;
        }
        super.startActivity(intent);VelaRecentActivity.launched(this,intent);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==UpdateInstaller.REQUEST)UpdateInstaller.release(this,getPackageName()+".updates");if(request==VelaVoice.REQUEST){voice.result(this,result,data);deliverVoice();return;}if(request==VelaHub.EXPORT||request==VelaHub.IMPORT){if(hub==null)tools(1);hub.result(request,result,data);return;}if(home!=null)home.activityResult(request,result,data);}
    @Override protected void onSaveInstanceState(Bundle state){voice.save(state);if(hub!=null)state.putInt("velaTools",hub.page());if(home!=null){Bundle screens=home.savePanels();if(screens!=null)state.putBundle("velaScreens",screens);}super.onSaveInstanceState(state);}

    void afterTools(java.util.function.Consumer<CinemaHomeView> action){if(hub!=null)hub.close();if(!destroying&&home!=null)action.accept(home);}
    void reopenActivity(org.json.JSONObject item){if(home!=null)home.resumeActivity(item);}
    @Override public void widgetProgramme(){tools(3);if(hub!=null&&hub.page()==3)hub.upcoming();}
    @Override public void tools(int page){
        if(VelaSessions.blocked(this)&&page!=0&&page!=3&&page!=8)page=4;
        stopSync();
        if(hub!=null){hub.close();if(destroying)return;}if(home==null)return;if(programmes!=null)programmes.pause();toolsReturnFocus=getCurrentFocus();toolsProfile=VelaWorkspace.active(this);toolsDestination=home.navigationDestination();toolsStart=VelaLayout.start(this);toolsPanels=home.savePanels();home.pause();home.releaseImages();
        hub=new VelaHub(this,new FullToolsData(this){
            public void readingChanged(){home.applyScreenMargin();}
            public Runnable artwork(VelaHub.Hit hit,android.widget.ImageView target,int width,int height){return home.searchArtwork(hit,target,width,height);}
            public void activate(VelaHub.Hit hit){try{if(hit.value instanceof Intent)startActivity((Intent)hit.value);else if(hit.value instanceof TvInputs.Entry){TvInputs.Entry e=(TvInputs.Entry)hit.value;startActivity(new Intent(Intent.ACTION_VIEW,android.media.tv.TvContract.buildChannelUriForPassthroughInput(e.inputId)));}else if(hit.value instanceof LiveTvData.Channel)home.searchChannel((LiveTvData.Channel)hit.value);else if(hit.value instanceof PlexClient.Film){Intent i=new LibraryClient(HomeActivity.this).open((PlexClient.Film)hit.value);if(i!=null)startActivity(i);}}catch(RuntimeException unavailable){android.widget.Toast.makeText(HomeActivity.this,"No se puede abrir en este dispositivo.",android.widget.Toast.LENGTH_SHORT).show();}}
            public boolean navigation(){home.toolsNavigation();return true;}
            public boolean header(android.view.View from){return home.focusHeader(from);}
            public void title(String label){home.toolsTitle(label);}
            public void contentFocused(){home.toolsContent();}
            public void closed(boolean changed){hub=null;home.unmountTools();android.view.View restore=toolsReturnFocus;toolsReturnFocus=null;if(destroying)return;if(changed){if(home.getViewTreeObserver().isAlive())home.getViewTreeObserver().removeOnGlobalLayoutListener(reading);home.destroy();home=new CinemaHomeView(HomeActivity.this);setContentView(home);home.getViewTreeObserver().addOnGlobalLayoutListener(reading);if(toolsProfile!=null&&toolsProfile.equals(VelaWorkspace.active(HomeActivity.this))&&Objects.equals(toolsStart,VelaLayout.start(HomeActivity.this))){if(toolsPanels!=null)home.restorePanels(toolsPanels);else if(toolsDestination!=0)home.navigateSection(toolsDestination);else startPending=true;}else startPending=true;}home.setVisibility(android.view.View.VISIBLE);if(foreground&&home!=null){if(!startPending||!home.openStart())home.resume();startPending=false;}if(!changed&&restore!=null&&restore.isAttachedToWindow()&&restore.isShown())restore.requestFocus();scanProgrammes();startSync();}
        },page,true);home.mountTools(hub);
    }

}
