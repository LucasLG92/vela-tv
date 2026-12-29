package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Actual first run and reversible native controllers, including the Android 8 boundary. */
public final class AndroidUnifiedTest extends Instrumentation {
    private Context context;private final Bundle result=new Bundle();private String phase="setup";
    private final List<Activity> opened=new ArrayList<>();
    static final class FixtureInputs implements TvInputs.Source {
        List<TvInputs.Entry> entries=Arrays.asList(
                new TvInputs.Entry("fixture-hdmi-1","fixture-hdmi-1","HDMI 1","Nintendo Switch","switch",TvInputs.CONNECTED,false),
                new TvInputs.Entry("fixture-hdmi-2","fixture-hdmi-2","HDMI 2","Computer","pc",TvInputs.CONNECTED,false));
        Runnable changed;
        int reads;
        public List<TvInputs.Entry> read(){reads++;return entries;}
        public void start(Runnable changed){this.changed=changed;}
        public void stop(){changed=null;}
    }
    public static final class Lite extends LiteHomeActivity {
        protected boolean allowAutomaticChecks(){return false;}
        protected TvInputs.Source createInputsSource(){return new FixtureInputs();}
        volatile int gridRevision;
        volatile CountDownLatch scanStarted,scanRelease;
        protected LiteAntennaData createAntennaData(){
            return new LiteAntennaData(this){
                boolean permitted(){return true;}
                boolean refreshGuide(List<LiveTvData.Channel> all,CancellationSignal cancel){return false;}
                List<LiveTvData.Channel> channels(CancellationSignal cancel)throws InterruptedException{
                    CountDownLatch gate=scanRelease;
                    if(gate!=null){
                        scanStarted.countDown();
                        if(!gate.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Blocked scan");
                        cancel.throwIfCanceled();
                    }
                    List<LiveTvData.Channel> list=new ArrayList<>();
                    for(int i=1;i<=(gate==null?14:15);i++)list.add(new LiveTvData.Channel(i,"fixture",""+i,
                            i==1?"One":i==2?"Two":"Channel "+i,false,true,false));
                    return list;
                }
                Map<String,List<LiveTvData.Programme>> programmes(List<LiveTvData.Channel> page,long from,long to,CancellationSignal cancel){
                    Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
                    for(LiveTvData.Channel ch:page)result.put(ch.id,Collections.singletonList(
                            new LiveTvData.Programme(from,to,ch.name+" live "+gridRevision)));
                    return result;
                }
            };
        }
    }
    public static final class Full extends HomeActivity {
        @Override TvInputs.Source createInputsSource(){return new FixtureInputs();}
    }
    @Override public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{
        Activity a=name.equals(LiteHomeActivity.class.getName())?new Lite():name.equals(HomeActivity.class.getName())?new Full():super.newActivity(loader,name,intent);opened.add(a);return a;
    }
    interface Ready{boolean get()throws Exception;}
    void check(boolean value,String detail){if(!value)throw new AssertionError(detail);}
    void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    void openSearch(Activity home)throws Exception{
        context.startActivity(new Intent(Intent.ACTION_SEARCH).setClass(context,HomeActivity.class)
                .putExtra(SearchManager.QUERY,"HDMI").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(()->home.hasWindowFocus()&&field(home,"hub")!=null);
    }
    void verifyRecoveryEntry(Activity full,Intent icon)throws Exception{
        context.startActivity(new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Activity standalone=foreground(SettingsActivity.class.getName());
        Path crashes=new File(context.getFilesDir(),"home-crashes.txt").toPath();
        byte[] original=Files.exists(crashes)?Files.readAllBytes(crashes):null;
        try{
            String now=Long.toString(System.currentTimeMillis());
            Files.write(crashes,Arrays.asList(now,now,now));
            context.startActivity(icon);
            await(()->standalone.hasWindowFocus()&&standalone.getIntent().hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER));
        }finally{
            if(original==null)Files.deleteIfExists(crashes);else Files.write(crashes,original);
        }
        context.startActivity(icon);
        await(()->standalone.isFinishing()&&full.hasWindowFocus()
                &&((CinemaHomeView)field(full,"home")).navigationDestination()==7);
    }
    void await(Ready ready)throws Exception{
        long end=SystemClock.elapsedRealtime()+18000;
        while(SystemClock.elapsedRealtime()<end){
            FutureTask<Boolean> check=new FutureTask<>(ready::get);
            runOnMainSync(check);
            if(check.get())return;
            Thread.sleep(80);
        }
        throw new AssertionError("Timeout "+phase);
    }
    Object field(Object target,String name)throws Exception{for(Class<?> c=target.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    Activity foreground(String name)throws Exception{final Activity[] found={null};await(()->{for(Activity a:opened)if(a.getClass().getName().equals(name)||a instanceof Full&&name.equals(HomeActivity.class.getName())||a instanceof Lite&&name.equals(LiteHomeActivity.class.getName()))if(a.hasWindowFocus()&&!a.isFinishing()){found[0]=a;return true;}return false;});return found[0];}
    View title(View root,String key){return findText(root,L10n.text(key));}
    View findText(View root,String text){if(root instanceof TextView){String value=((TextView)root).getText().toString();if(value.equals(text)||value.startsWith(text+"\n"))return root;}if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View v=findText(((ViewGroup)root).getChildAt(i),text);if(v!=null)return v;}return null;}
    void card(Activity a,String title)throws Exception{press(a,title);}
    private JSONObject candidate(String version,boolean preview)throws Exception{
        return new LiteReleaseFeed.Release("v"+version,version,
                LiteReleaseFeed.REPO+"/releases/download/v"+version+"/Vela-"+version+".apk",
                String.join("",Collections.nCopies(64,"a")),4096,preview).json();
    }
    private void checkUpdateChannels(Activity lite,View[] categories)throws Exception{
        phase="shared update channel";
        LiteUpdateManager manager=LiteUpdateManager.get(context);
        SharedPreferences full=Updates.prefs(context),small=LiteUpdateManager.prefs(context);
        LiteUpdateManager.Transport original=manager.transport;
        Map<String,?> savedFull=full.getAll(),savedLite=small.getAll();
        try{
            full.edit().clear().putBoolean("automatic",false).commit();
            small.edit().clear().putBoolean("automatic",false).putBoolean("download",false).commit();
            check(!VelaEdition.previews(context,"3.0.1")&&VelaEdition.previews(context,"3.0.1-preview"),
                    "The initial channel must follow the installed version");
            full.edit().putBoolean("previews",false).commit();
            check(!VelaEdition.previews(context,"3.0.1-preview")&&!manager.previews(),"Lost explicit stable choice");
            JSONObject preview=candidate("999.1.0-preview",true),stable=candidate("999.0.0",false);
            byte[] catalog=new JSONArray().put(preview).put(stable).toString().getBytes("UTF-8");
            manager.transport=url->new ByteArrayInputStream(catalog);
            ui(manager::check);await(()->!manager.busy());
            check(manager.available()!=null&&"999.0.0".equals(manager.available().version),"Lite offered a preview on stable");
            ui(categories[2]::requestFocus);
            press(lite,"Include preview releases");
            check(Updates.previews(context)&&manager.previews(),"The Lite selection did not reach Full");
            check(!small.contains("checked"),"Channel change left a stale check timer");
            ui(manager::check);await(()->!manager.busy());
            check(manager.available()!=null&&manager.available().preview,"Preview opt-in ignored");
            press(lite,"Include preview releases");
            check(!Updates.previews(context)&&manager.available()==null,"Opt-out retained a cached preview");
            manager.transport=url->{
                if(LiteReleaseFeed.API.equals(url))throw new IOException("Synthetic API outage");
                return new ByteArrayInputStream(catalog);
            };
            ui(manager::check);await(()->!manager.busy());
            check(manager.available()!=null&&"999.0.0".equals(manager.available().version),"Fallback ignored stable preference");
        }finally{
            manager.transport=original;
            restoreUpdates(full,savedFull);restoreUpdates(small,savedLite);
        }
    }
    private void restoreUpdates(SharedPreferences prefs,Map<String,?> saved){
        SharedPreferences.Editor edit=prefs.edit().clear();
        for(Map.Entry<String,?> pair:saved.entrySet()){
            Object value=pair.getValue();String key=pair.getKey();
            if(value instanceof String)edit.putString(key,(String)value);
            else if(value instanceof Long)edit.putLong(key,(Long)value);
            else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
            else if(value instanceof Integer)edit.putInt(key,(Integer)value);
        }
        edit.commit();
    }
    void press(Activity a,String label){
        View control=title(a.findViewById(android.R.id.content),label);
        check(control!=null,"Missing option "+label);
        while(!control.isClickable()&&control.getParent() instanceof View)control=(View)control.getParent();
        View target=control;check(target.isClickable(),"Inactive option "+label);
        ui(target::requestFocus);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
    }
    void chooseHdmi(Activity activity,TvInputs.Layout target)throws Exception{
        View root=activity.findViewById(android.R.id.content);
        check(title(root,"HDMI layout")==null,"The old Inputs layout button is still visible");
        boolean lite=activity instanceof LiteHomeActivity;
        CinemaHomeView home=lite?null:(CinemaHomeView)field(activity,"home");
        Method show=LiteHomeActivity.class.getDeclaredMethod("show",int.class,boolean.class);show.setAccessible(true);
        if(lite)ui(()->{try{show.invoke(activity,3,false);}catch(Exception e){throw new RuntimeException(e);}});
        else ui(home::settings);
        Object page=lite?field(activity,"settingsView"):field(((HomeScreenHost)field(home,"panels")).screen,"view");
        View[] categories=(View[])field(page,"categories");
        ui(categories[1]::requestFocus);
        for(int key:new int[]{KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_CENTER}){
            sendKeyDownUpSync(key);waitForIdleSync();
        }
        int at=TvInputs.Layout.selected(context).ordinal(),goal=target.ordinal();
        for(int i=0;i<Math.abs(at-goal);i++)sendKeyDownUpSync(goal>at?KeyEvent.KEYCODE_DPAD_DOWN:KeyEvent.KEYCODE_DPAD_UP);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
        check(TvInputs.Layout.selected(context)==target,"Choosing a layout from Appearance did not save");
        check(title(activity.getCurrentFocus(),"HDMI layout")!=null,"Focus did not return to the HDMI setting");
        if(lite)ui(()->{try{show.invoke(activity,0,false);}catch(Exception e){throw new RuntimeException(e);}});
        else ui(()->home.navigateSection(5));
    }
    void verifyDrawerCommand(VelaStartApps strip)throws Exception{
        check(strip!=null,"Missing HDMI Home app strip");
        await(()->strip.isShown()&&strip.getWidth()>0&&strip.getChildCount()>0&&
                ((TextView)strip.getChildAt(0)).getLayout()!=null);
        TextView command=(TextView)strip.getChildAt(0);
        check(command.getText().toString().equals(L10n.text("All apps"))&&command.getLayout().getEllipsisCount(0)==0,
                "Localized app drawer command is clipped");
        check(strip.getChildAt(strip.getChildCount()-1).getRight()<=strip.getWidth(),
                "Last app extends beyond HDMI Home");
    }
    void verifyLiteSidebar(Activity lite)throws Exception{
        VelaHdmiBrowser inputs=(VelaHdmiBrowser)field(lite,"hdmi");
        View[] navigation=(View[])field(lite,"navigation");
        TextView[] labels=(TextView[])field(lite,"navigationLabels");
        View rail=(View)field(lite,"rail");
        await(()->inputs.initial.hasFocus()&&rail.getWidth()==VelaNavigation.RAIL);
        shot("02-lite");verifyDrawerCommand((VelaStartApps)field(lite,"inputAppStrip"));
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->navigation[0].hasFocus()&&rail.getWidth()==VelaNavigation.DRAWER);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->navigation[1].hasFocus()&&labels[1].isShown()&&labels[1].getAlpha()==1f);
        shot("02b-lite-sidebar");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->inputs.initial.hasFocus()&&rail.getWidth()==VelaNavigation.RAIL&&labels[1].getAlpha()==0f);
    }
    void verifyHotplugFocus(Activity lite)throws Exception{
        FixtureInputs source=(FixtureInputs)field(lite,"inputSource");
        List<TvInputs.Entry> original=source.entries;
        VelaHdmiBrowser browser=(VelaHdmiBrowser)field(lite,"hdmi");
        VelaStartApps strip=(VelaStartApps)field(lite,"inputAppStrip");
        List<TvInputs.Entry> repeated=new ArrayList<>();
        for(TvInputs.Entry e:original)
            repeated.add(new TvInputs.Entry(e.key,e.inputId,e.port,e.title,e.model,e.state,e.assigned));
        int initialReads=source.reads;
        ui(()->{source.entries=repeated;source.changed.run();});
        await(()->source.reads>initialReads);
        check(field(lite,"hdmi")==browser&&browser.initial.hasFocus(),
                "Repeated HDMI metadata restarted the preview or lost the selected port");

        // A replacement may have the very same label, port and state but a different CEC route.
        TvInputs.Entry first=original.get(0);
        repeated.set(0,new TvInputs.Entry(first.key,"fixture-new-child",first.port,first.title,
                first.model,first.state,first.assigned));
        View shortcut=strip.getChildAt(0);
        ui(shortcut::requestFocus);
        check(shortcut.hasFocus(),"Cannot focus the app shortcut before hotplug");
        int routeReads=source.reads;
        ui(source.changed);
        await(()->source.reads>routeReads);
        VelaHdmiBrowser replacement=(VelaHdmiBrowser)field(lite,"hdmi");
        check(replacement!=browser&&"fixture-new-child".equals(((TvInputs.Entry)field(replacement,"selected")).inputId),
                "A new HDMI route was ignored because the display name had not changed");
        check(field(lite,"inputAppStrip")==strip&&shortcut.hasFocus(),
                "Changing a port recreated app shortcuts or interrupted the remote");

        View apps=((View[])field(lite,"navigation"))[2];
        ui(apps::requestFocus);
        check(apps.hasFocus(),"Could not focus Apps in the sidebar");
        int before=source.reads;
        ui(()->{source.entries=Collections.emptyList();source.changed.run();});
        await(()->source.reads>before);
        check(field(lite,"hdmi")==null&&apps.hasFocus(),"Unplugging HDMI kept the old preview or pulled focus away from Apps");
        int emptyReads=source.reads;
        ui(()->{source.entries=original;source.changed.run();});
        await(()->source.reads>emptyReads);
        check(field(lite,"hdmi")!=null&&apps.hasFocus(),"Reconnecting HDMI failed to restore the preview or pulled focus away from Apps");
    }
    private void verifyAntennaGrid(Lite activity,Method show)throws Exception{
        SharedPreferences prefs=VelaWorkspace.prefs(context,"lite_tv");
        Map<String,?> saved=prefs.getAll();
        try{
            prefs.edit().putBoolean("channel_view",true).putInt("category",2).commit();
            ui(()->{try{show.invoke(activity,1,false);}catch(Exception e){throw new AssertionError(e);}});
            LiteAntennaGuide guide=(LiteAntennaGuide)field(activity,"guide");
            // Some emulator images have no TV provider. The fixture supplies both lists.
            Field observing=LiteAntennaGuide.class.getDeclaredField("observing");observing.setAccessible(true);
            Runnable rescan=()->{
                try{
                    boolean registered=observing.getBoolean(guide);
                    observing.setBoolean(guide,true);
                    try{guide.reload(true);}finally{observing.setBoolean(guide,registered);}
                }
                catch(Exception e){throw new AssertionError(e);}
            };
            if(!observing.getBoolean(guide))ui(rescan);
            await(()->findText(guide,"One live 0")!=null);
            View first=guide.findViewWithTag("ant-1"),second=guide.findViewWithTag("ant-2");
            TextView detail=(TextView)field(guide,"title");
            ui(first::requestFocus);
            // Simulate the programme observer. A reload would try to register with
            // the missing TV provider again on some emulator images.
            Runnable refresh=(Runnable)field(guide,"epgChanged");
            ui(()->{activity.gridRevision=1;refresh.run();});
            await(()->findText(guide,"Two live 1")!=null);
            check(first.hasFocus()&&"One live 1".contentEquals(detail.getText()),"EPG refresh replaced the active card or left stale details");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
            check(second.hasFocus()&&"Two live 1".contentEquals(detail.getText()),"Moving after an EPG refresh restored the old programme");
            View pager=findText(guide,"1 / 2");
            Runnable minute=(Runnable)field(guide,"minute");
            Handler main=(Handler)field(guide,"main");
            Field from=LiteAntennaGuide.class.getDeclaredField("from");from.setAccessible(true);
            ui(()->{
                check(pager.requestFocus(),"Cannot focus antenna pager");
                activity.gridRevision=2;
                try{from.setLong(guide,from.getLong(guide)-4*3600);}catch(Exception e){throw new AssertionError(e);}
                main.removeCallbacks(minute);minute.run();
            });
            await(()->findText(guide,"Two live 2")!=null);
            check(pager.hasFocus()&&first.isAttachedToWindow(),"Minute tick replaced cards or lost pager focus");
            result.putString("antenna_grid","PASS same cards, fresh details, live window and pager focus");
            ui(()->guide.findViewWithTag("ant-12").requestFocus());
            antennaPage(guide,KeyEvent.KEYCODE_DPAD_RIGHT,13);
            antennaPage(guide,KeyEvent.KEYCODE_CHANNEL_UP,13); // No wrap at the end.
            antennaPage(guide,KeyEvent.KEYCODE_DPAD_LEFT,12);
            antennaPage(guide,KeyEvent.KEYCODE_CHANNEL_UP,13);
            antennaPage(guide,KeyEvent.KEYCODE_PAGE_UP,12);
            antennaPage(guide,KeyEvent.KEYCODE_PAGE_DOWN,13);
            antennaPage(guide,KeyEvent.KEYCODE_CHANNEL_DOWN,12);
            antennaPage(guide,KeyEvent.KEYCODE_PAGE_UP,12);
            result.putString("antenna_paging","PASS horizontal boundaries and CH/Page keys on a partial final page");

            phase="paging while the tuner rescans";
            activity.scanStarted=new CountDownLatch(1);
            activity.scanRelease=new CountDownLatch(1);
            try{
                ui(rescan);
                check(activity.scanStarted.await(5,TimeUnit.SECONDS),"Antenna rescan did not start");
                sendKeyDownUpSync(KeyEvent.KEYCODE_CHANNEL_UP);waitForIdleSync();
                View card=guide.findViewWithTag("ant-13");
                check(card!=null&&card.hasFocus(),"Rescan blocked browsing cached channels");
            }finally{
                activity.scanRelease.countDown();
                activity.scanRelease=null;
            }
            await(()->findText(guide,"Channel 15 live 2")!=null);
            check(guide.findViewWithTag("ant-13").hasFocus(),"Rescan reverted the selected page");
            ui(()->{activity.gridRevision=3;refresh.run();});
            await(()->findText(guide,"Channel 13 live 3")!=null);
            activity.gridRevision=2;
            antennaPage(guide,KeyEvent.KEYCODE_CHANNEL_DOWN,12);
            result.putString("antenna_rescan","PASS browsed while scanning, received new channel and subsequent EPG");

            // The test input cannot produce video, but the channel drawer must work even while tuning.
            ui(()->guide.findViewWithTag("ant-12").performClick());
            LiteAntennaPlayer player=(LiteAntennaPlayer)field(activity,"player");
            antennaPicker(player,KeyEvent.KEYCODE_DPAD_RIGHT,12);
            antennaPicker(player,KeyEvent.KEYCODE_CHANNEL_UP,13);
            antennaPicker(player,KeyEvent.KEYCODE_PAGE_DOWN,13);
            antennaPicker(player,KeyEvent.KEYCODE_DPAD_UP,12);
            antennaPicker(player,KeyEvent.KEYCODE_CHANNEL_DOWN,6);
            antennaPicker(player,KeyEvent.KEYCODE_PAGE_DOWN,7);
            check("ant-12".equals(((LiveTvData.Channel)field(player,"channel")).id),"Paging retuned the antenna");
            result.putString("antenna_picker","PASS CH/Page and arrow keys browse without retuning");
        }finally{
            ui(()->{try{show.invoke(activity,0,false);}catch(Exception e){throw new AssertionError(e);}});
            restoreUpdates(prefs,saved);
        }
    }
    private void antennaPicker(LiteAntennaPlayer player,int key,int expected)throws Exception{
        sendKeyDownUpSync(key);waitForIdleSync();
        View focused=player.findFocus();
        check(focused!=null&&("ant-"+expected).equals(focused.getTag()),"Drawer key "+key+" missed channel "+expected);
    }
    private void antennaPage(LiteAntennaGuide guide,int key,int expected)throws Exception{
        sendKeyDownUpSync(key);waitForIdleSync();
        await(()->findText(guide,"Channel "+expected+" live 2")!=null);
        View card=guide.findViewWithTag("ant-"+expected);
        check(card!=null&&card.hasFocus(),"Antenna key "+key+" lost focus on channel "+expected);
    }
    void verifyPortNumbers(){
        TvInputs.Raw reported=new TvInputs.Raw("b",null,"HDMI 1","",TvInputs.CONNECTED);
        TvInputs.Raw unnamed=new TvInputs.Raw("a",null,"Input","",TvInputs.CONNECTED);
        TvInputs.Raw console=new TvInputs.Raw("child","a","Nintendo Switch","",TvInputs.CONNECTED);
        List<TvInputs.Entry> ports=TvInputs.resolve(context,Arrays.asList(console,unnamed,reported));
        check(ports.size()==2&&ports.get(0).key.equals("b")&&ports.get(0).port.equals("HDMI 1")
                &&ports.get(1).port.equals("HDMI 2")&&ports.get(1).inputId.equals("child"),
                "An unnamed input collided with a reported HDMI number or lost its CEC route");
    }
    void verifyManyPorts(InputsScreen screen)throws Exception{
        FixtureInputs source=(FixtureInputs)field(screen,"source");
        List<TvInputs.Entry> original=source.entries;
        List<TvInputs.Entry> many=new ArrayList<>();
        for(int i=1;i<=33;i++){
            boolean last=i==33;
            many.add(new TvInputs.Entry("port"+i,"port"+i,"HDMI "+i,last?"Computer":"HDMI "+i,
                    last?"pc":"other",last?TvInputs.CONNECTED:TvInputs.DISCONNECTED,false));
        }
        ui(()->{source.entries=many;source.changed.run();});
        await(()->((List<?>)field(screen,"cards")).size()==32);
        check(((TvInputs.Entry)field(screen,"heroEntry")).key.equals("port1"),
                "Home featured a port outside the visible cards");
        ui(()->{source.entries=original;source.changed.run();});
        await(()->((List<?>)field(screen,"cards")).size()==original.size());
    }
    void verifyLiveStyle(Activity activity,VelaHdmiBrowser browser,boolean cinema)throws Exception{
        check(browser!=null&&browser.rows.size()==2,"Missing HDMI layout");
        ui(browser.rows.get(0)::requestFocus);
        sendKeyDownUpSync(cinema?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
        check(browser.rows.get(1).hasFocus(),"Input navigation lost focus");
        await(()->title(activity.findViewById(android.R.id.content),"Preview unavailable")!=null);
        check(field(browser,"video")==null,"Unsupported input held a session");
        sendKeyDownUpSync(cinema?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
        check(browser.rows.get(0).hasFocus(),"Cannot return to first input");
        await(()->title(activity.findViewById(android.R.id.content),"Preview unavailable")!=null);
        shot(cinema?"hdmi-cinema":"hdmi-monitor");
        final Intent[] launched={null};
        ActivityMonitor open=new ActivityMonitor(){
            @Override public ActivityResult onStartActivity(Intent intent){
                launched[0]=intent;return new ActivityResult(Activity.RESULT_CANCELED,null);
            }
        };
        addMonitor(open);
        try{
            check(browser.rows.get(0).hasFocus(),"Focus left selected HDMI after preview failure");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
            await(()->launched[0]!=null);
            check(Intent.ACTION_VIEW.equals(launched[0].getAction())&&android.media.tv.TvContract.buildChannelUriForPassthroughInput("fixture-hdmi-1").equals(launched[0].getData()),"OK opened the wrong HDMI");
        }finally{removeMonitor(open);}
    }
    void shot(String name)throws Exception{Thread.sleep(350);Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"No native screenshot");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"unified-api"+Build.VERSION.SDK_INT+"-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}}
    private String language;
    @Override public void onCreate(Bundle args){
        super.onCreate(args);language=args==null?"en":args.getString("language","en");start();
    }
    @Override public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}
        check(context.getPackageName().equals("tv.vela.launcher"),"Unified package required");
        check(!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"Personal accounts forbidden");
        RefinementHttp.install(url->null);L10n.choose(context,language);Ui.init(context);
        VelaEdition.prefs(context).edit().clear().commit();context.getSharedPreferences("personalization",0).edit().clear().commit();context.getSharedPreferences("updates",0).edit().putBoolean("automatic",false).commit();LiteUpdateManager.prefs(context).edit().putBoolean("automatic",false).commit();
        boolean priorArt=new File(context.getCacheDir(),"plex-art").exists();phase="first-launch";context.startActivity(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Activity chooser=foreground(EditionActivity.class.getName());check(VelaEdition.mode(context).isEmpty(),"Fresh install silently selected a mode");shot("01-choose");
        phase="lite-mode";card(chooser,"Lite");
        View devices=title(chooser.findViewById(android.R.id.content),"HDMI and apps");
        check(devices!=null&&devices.isFocusable()&&VelaEdition.mode(context).isEmpty(),"Preview committed a mode early");
        check(title(chooser.findViewById(android.R.id.content),"Library")==null,"Lite offered a media library");
        ui(devices::requestFocus);shot("01b-layout");
        ui(devices::performClick);check(VelaEdition.mode(context).isEmpty(),"HDMI layout step committed the install early");
        press(chooser,"Back");
        check(title(chooser.findViewById(android.R.id.content),"HDMI and apps").hasFocus(),"Back from HDMI styles selected another Home layout");
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
        check(chooser.getCurrentFocus()!=null && chooser.getCurrentFocus().getContentDescription().toString().startsWith(L10n.text("Lite")+"."),"Back from layouts selected another edition");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();
        press(chooser,"HDMI and apps");
        check(title(chooser.findViewById(android.R.id.content),"Device cards")!=null,"Classic layout missing in setup");
        shot("hdmi-choose");press(chooser,"Preview window");check(VelaLayout.DEVICES.equals(VelaLayout.start(context)),"Layout not persisted");
        Activity lite=foreground(LiteHomeActivity.class.getName());check(VelaEdition.lite(context)&&field(lite,"shell")!=null,"Lite controller did not start");
        check(priorArt||!new File(context.getCacheDir(),"plex-art").exists(),"Lite initialized multimedia artwork");for(Activity a:opened)if(a instanceof HomeActivity)check(field(a,"home")==null,"Lite constructed the Full home controller");
        Method preview=LiteHomeActivity.class.getDeclaredMethod("show",int.class,boolean.class);preview.setAccessible(true);final Activity previewLite=lite;ui(()->{try{preview.invoke(previewLite,0,false);}catch(Exception e){throw new RuntimeException(e);}});
        phase="lite-sidebar";verifyLiteSidebar(lite);
        phase="hdmi-hotplug-focus";verifyHotplugFocus(lite);
        phase="hdmi-port-numbers";verifyPortNumbers();
        phase="hdmi-window";verifyLiveStyle(lite,(VelaHdmiBrowser)field(lite,"hdmi"),false);
        chooseHdmi(lite,TvInputs.Layout.CINEMA);
        phase="hdmi-cinema";verifyLiveStyle(lite,(VelaHdmiBrowser)field(lite,"hdmi"),true);
        check(TvInputs.Layout.selected(context)==TvInputs.Layout.CINEMA,"HDMI layout did not persist");
        phase="lite-antenna-grid";verifyAntennaGrid((Lite)lite,preview);
        VelaWorkspace.prefs(context,"lite_home").edit().putInt("start_section",2).commit();VelaWorkspace.prefs(context,"vela-remote").edit().putInt("voice_key",KeyEvent.KEYCODE_F6).commit();
        // Same DVB alias and correction keys as the old Lite package.
        LiveTvData.Channel channel=new LiveTvData.Channel(37,"fixture-input","7","TDP HD",false,true,false,"network:service");
        check(channel.identity.equals("dvb:"+LiveTvData.hash("t:network:service")),"Antenna identity changed");VelaGuideFix.set(context,"TDP HD","Teledeporte.es",60);check(VelaGuideFix.alias(context,"TDP HD").equals("Teledeporte.es"),"Lite EPG correction lost its key");
        phase="settings-mode-entry";final Activity liteSettings=lite;Method show=LiteHomeActivity.class.getDeclaredMethod("show",int.class,boolean.class);show.setAccessible(true);ui(()->{try{show.invoke(liteSettings,3,false);}catch(Exception e){throw new RuntimeException(e);}});Object settings=field(lite,"settingsView");check(settings!=null,"Lite settings are not embedded");View[] categories=(View[])field(settings,"categories");checkUpdateChannels(liteSettings,categories);
        ui(categories[3]::requestFocus);shot("03-settings");
        View change=title(lite.findViewById(android.R.id.content),"Launcher mode");check(change!=null,"Mode switch is missing from System");ui(()->{View v=change;while(v!=null&&!v.isClickable())v=v.getParent() instanceof View?(View)v.getParent():null;if(v!=null)v.performClick();});chooser=foreground(EditionActivity.class.getName());
        if(VelaEdition.fullAvailable()){
            context.getSharedPreferences("plex",0).edit().putString("accountToken","synthetic-retained-session").commit();
            phase="full-mode";card(chooser,"Full");Activity full=foreground(HomeActivity.class.getName());check(!VelaEdition.lite(context)&&field(full,"home")!=null,"Full controller did not start");
            CinemaHomeView cinema=(CinemaHomeView)field(full,"home");
            await(()->title(full.findViewById(android.R.id.content),"All apps")!=null);
            check(cinema.navigationDestination()==0,"Full HDMI preset did not stay under Home");
            phase="full-hdmi";InputsScreen input=(InputsScreen)((HomeScreenHost)field(cinema,"panels")).screen;
            check(field(input,"hdmi")!=null,"Mode switch lost the selected HDMI layout");
            verifyDrawerCommand((VelaStartApps)field(input,"appsStrip"));
            verifyLiveStyle(full,(VelaHdmiBrowser)field(input,"hdmi"),true);
            chooseHdmi(full,TvInputs.Layout.MONITOR);
            CinemaHomeView windowHome=(CinemaHomeView)field(full,"home");
            InputsScreen window=(InputsScreen)((HomeScreenHost)field(windowHome,"panels")).screen;
            verifyLiveStyle(full,(VelaHdmiBrowser)field(window,"hdmi"),false);
            chooseHdmi(full,TvInputs.Layout.CARDS);
            CinemaHomeView restored=(CinemaHomeView)field(full,"home");
            InputsScreen classic=(InputsScreen)((HomeScreenHost)field(restored,"panels")).screen;
            check(field(classic,"hdmi")==null&&TvInputs.Layout.selected(context)==TvInputs.Layout.CARDS,"Cards kept a preview session");
            phase="many-hdmi-ports";verifyManyPorts(classic);
            shot("04-full");
            VelaLayout.save(context,VelaLayout.preset(VelaLayout.read(context),VelaLayout.TELEVISION),true);
            LiveTvData.guideView(context,false);
            ui(restored::reset);
            View guide=title(full.findViewById(android.R.id.content),"Programme guide");
            check(guide!=null&&restored.navigationDestination()==0,"Television Home has no guide shortcut");
            ui(guide::performClick);
            check(restored.navigationDestination()==6&&(Boolean)field(field(restored,"liveTv"),"guideMode"),"Guide shortcut did not open the guide");
            check(!LiveTvData.guideView(context),"Guide shortcut changed the TV display preference");
            VelaLayout.save(context,VelaLayout.previous(context),true);
            check(context.getSharedPreferences("plex",0).getString("accountToken","").equals("synthetic-retained-session"),"Mode switch deleted an account");
            phase="full-icon-after-search";
            openSearch(full);
            Intent icon=context.getPackageManager().getLeanbackLaunchIntentForPackage(context.getPackageName());
            check(icon!=null,"Vela has no TV launcher icon");
            context.startActivity(icon);
            await(()->full.hasWindowFocus()&&field(full,"hub")==null
                    &&((CinemaHomeView)field(full,"home")).navigationDestination()==7);
            phase="reused-settings-icon";
            verifyRecoveryEntry(full,icon);
            ui(()->VelaEdition.chooser(full));chooser=foreground(EditionActivity.class.getName());card(chooser,"Lite");lite=foreground(LiteHomeActivity.class.getName());
            check(VelaWorkspace.prefs(context,"lite_home").getInt("start_section",-1)==2&&VelaWorkspace.prefs(context,"vela-remote").getInt("voice_key",0)==KeyEvent.KEYCODE_F6,"Mode switch reset profile settings");
            check(context.getSharedPreferences("plex",0).getString("accountToken","").equals("synthetic-retained-session"),"Lite removed a saved Full account");
            context.getSharedPreferences("plex",0).edit().clear().commit();
        }else{
            View label=title(chooser.findViewById(android.R.id.content),"Full");check(label!=null&&!((View)label.getParent()).isEnabled(),"Android 8 offered an unsupported Full controller");card(chooser,"Lite");lite=foreground(LiteHomeActivity.class.getName());
        }
        phase="preset-rollback";
        org.json.JSONObject original=VelaLayout.read(context);
        VelaLayout.save(context,VelaLayout.preset(original,VelaLayout.TELEVISION),true);
        check(LiteHomeActivity.startSection(context,2)==1,"Television preset did not route to TV");
        check(VelaLayout.previous(context).toString().equals(original.toString()),"Previous Home lost");
        VelaLayout.save(context,VelaLayout.previous(context),true);
        check(LiteHomeActivity.startSection(context,2)==0,"Restored HDMI Home did not route to inputs");
        phase="lite-home-after-search";
        final Activity activeLite=lite;
        View[] navigation=(View[])field(activeLite,"navigation");
        ui(navigation[3]::performClick);
        check(field(activeLite,"settingsView")!=null,"Lite Settings did not open");
        openSearch(activeLite);
        context.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        // Android TV can open HOME in a distinct task from the activity that handled SEARCH.
        await(()->{
            for(Activity a:opened){
                if(a instanceof LiteHomeActivity&&a.hasWindowFocus()&&a.getIntent().hasCategory(Intent.CATEGORY_HOME))
                    return field(a,"hub")==null&&((Integer)field(a,"section"))==0;
            }
            return false;
        });
        check(VelaEdition.lite(context),"HOME changed selected mode");
        phase="settings-pin";VelaSessions.setPin(context,"2468");VelaSessions.lock();boolean locked=false;try{VelaEdition.select(context,"lite");}catch(IllegalStateException expected){locked=true;}check(locked,"Mode selection bypassed the settings PIN");VelaSessions.unlock(context,"2468");VelaSessions.prefs(context).edit().clear().commit();
        phase="unified-update-channel";String hash=String.join("",Collections.nCopies(64,"a"));JSONObject a=new JSONObject().put("tag_name","v2.0.1-preview").put("draft",false).put("prerelease",true).put("assets",new JSONArray().put(new JSONObject().put("name","Vela-2.0.1-preview.apk").put("browser_download_url",LiteReleaseFeed.REPO+"/releases/download/v2.0.1-preview/Vela-2.0.1-preview.apk").put("state","uploaded").put("size",2000).put("digest","sha256:"+hash)));
        // The API also returns long release notes, author profiles and checksum files.
        // Confirm that both Android 8 and current TVs keep only the APK metadata.
        JSONObject expanded=new JSONObject(a.toString()).put("body",new String(new char[131072]).replace((char)0,'x'))
                .put("author",new JSONObject().put("extra",new JSONArray().put("ignored")));
        expanded.getJSONArray("assets").put(new JSONObject().put("name","Vela-2.0.1-preview.apk.sha256"));
        byte[] response=new JSONArray().put(expanded).toString().getBytes("UTF-8");
        JSONArray compact=VelaReleaseReader.read(new ByteArrayInputStream(response),response.length,30,()->{});
        check(compact.length()==1&&!compact.getJSONObject(0).has("body")&&!compact.getJSONObject(0).has("author")
                &&compact.getJSONObject(0).getJSONArray("assets").length()==1,"Unneeded release metadata retained");
        result.putString("release_metadata_bytes",response.length+" -> "+compact.toString().getBytes("UTF-8").length);
        try{
            VelaReleaseReader.read(new ByteArrayInputStream(response),response.length-1,30,()->{});
            throw new AssertionError("Oversized metadata accepted");
        }catch(IOException expected){}
        LiteReleaseFeed.Release release=LiteReleaseFeed.newest(compact,"2.0.0-preview",true,true);check(release!=null&&release.json().getJSONArray("assets").getJSONObject(0).getString("name").equals("Vela-2.0.1-preview.apk"),"Unified Lite uses the legacy APK");check(LiteReleaseFeed.newest(new JSONArray().put(a),"0.18.0-preview",true)==null,"Legacy Lite accepted another package's feed");check(LiteUpdateManager.authority(context).equals("tv.vela.launcher.lite-updates"),"Installer provider collides with Full");
        result.putString("result","PASS three HDMI layouts, remote selection, preview failure and native passthrough, per-profile mode persistence, native first-run choices and saved presets, Home-to-guide routing, Lite controller without multimedia artwork, embedded mode settings, Android 8 Full refusal / modern reversible Full-Lite flow, saved profile/account retention, unchanged antenna identities/EPG fixes, search and HOME routing across mode changes, launcher-icon and recovery routing, and shared stable/preview selection with API and fallback. Owned emulator, synthetic data only.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{shot("failure");}catch(Exception ignored){}}
    finally{try{for(Activity a:opened)if(!a.isFinishing())ui(a::finish);VelaSessions.prefs(context).edit().clear().commit();context.getSharedPreferences("plex",0).edit().remove("accountToken").commit();VelaEdition.prefs(context).edit().clear().commit();context.getSharedPreferences("personalization",0).edit().clear().commit();TvInputs.prefs(context).edit().remove("hdmi_layout").commit();VelaLayout.prefs(context).edit().remove("document").remove("previous").commit();}catch(Exception ignored){}}
    finish(result.containsKey("error")?1:-1,result);}
}
