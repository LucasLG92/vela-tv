package tv.vela.launcher;

import android.app.*;import android.content.*;import android.net.Uri;import android.os.*;import android.provider.Settings;import android.view.*;import java.io.*;import java.nio.file.*;import java.security.*;import java.util.*;import org.json.*;

/** Owned emulator only. Signed fixtures are parsed and streamed; installer intents are intercepted. */
public final class LiteUpdateTest extends Instrumentation {
    private Home activity;private String phase="start";private LiteUpdateManager manager;private LiteUpdateManager.Transport originalTransport;
    private final java.util.concurrent.atomic.AtomicBoolean cancelAtVerification=new java.util.concurrent.atomic.AtomicBoolean();
    public static final class Home extends LiteHomeActivity {
        Runnable beforeHandoff;
        @Override boolean canShowInstaller(){
            Runnable action=beforeHandoff;
            beforeHandoff=null;
            if(action!=null)action.run();
            return super.canShowInstaller();
        }
        Intent installer;boolean rejectInstaller;volatile int rejectedLaunches;
        final java.util.concurrent.CountDownLatch rejection=new java.util.concurrent.CountDownLatch(1);
        protected boolean allowAutomaticChecks(){return false;}
        public void startActivityForResult(Intent i,int request){
            if(request==902){
                if(rejectInstaller){
                    rejectedLaunches++;
                    rejection.countDown();
                    throw new ActivityNotFoundException("Fixture installer unavailable");
                }
                installer=i;
            }
            super.startActivityForResult(i,request);
        }
    }
    public Activity newActivity(ClassLoader loader,String name,Intent i)throws InstantiationException,IllegalAccessException,ClassNotFoundException{return name.equals(LiteHomeActivity.class.getName())?new Home():super.newActivity(loader,name,i);}
    void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready {boolean get()throws Exception;}
    void await(Ready r)throws Exception{for(int n=0;n<150;n++){waitForIdleSync();if(r.get())return;Thread.sleep(30);}throw new AssertionError("Timeout: "+phase);}
    void shell(String command)throws Exception{try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand(command);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){while(in.read()!=-1){}}}
    static String hash(File file)throws Exception{MessageDigest h=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[4096];for(int n;(n=in.read(b))!=-1;)h.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte b:h.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static JSONObject release(File file,String tag,String name,String digest)throws Exception{return new JSONObject().put("tag_name",tag).put("draft",false).put("prerelease",true).put("assets",new JSONArray().put(new JSONObject().put("name",name).put("state","uploaded").put("browser_download_url",LiteReleaseFeed.REPO+"/releases/download/"+tag+"/"+name).put("digest","sha256:"+digest).put("size",file.length())));}
    Object field(Object object,String name)throws Exception{for(Class<?> k=object.getClass();k!=null;k=k.getSuperclass())try{java.lang.reflect.Field f=k.getDeclaredField(name);f.setAccessible(true);return f.get(object);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    View control(String label){
        ArrayList<View> views=new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(views,label,View.FIND_VIEWS_WITH_TEXT);
        for(View view:views)if(view instanceof android.widget.TextView&&label.contentEquals(((android.widget.TextView)view).getText())&&view.isShown()&&view.isFocusable())return view;
        throw new AssertionError("Missing remote control: "+label);
    }
    void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    void manualRecovery(Context c,File fixture,JSONObject good,LiteReleaseFeed.Release r)throws Exception{
        phase="manual-recovery-in-settings";
        SharedPreferences prefs=LiteUpdateManager.prefs(c);
        JSONObject stale=release(fixture,"lite-v98.0.0-fixture","Vela-Lite-98.0.0-fixture.apk",r.sha256);
        prefs.edit().putBoolean("automatic",false).putBoolean("download",false).putString("release",stale.toString()).remove("downloaded").commit();
        List<String> requests=new ArrayList<>();
        manager.transport=url->{
            requests.add(url);
            if(url.equals(LiteReleaseFeed.API))return new ByteArrayInputStream(new JSONArray().put(good).toString().getBytes("UTF-8"));
            if(url.equals(r.url))return new FileInputStream(fixture);
            throw new IOException("Old asset removed");
        };
        View[] nav=(View[])field(activity,"navigation");
        ui(()->nav[3].performClick());
        View[] categories=(View[])field(field(activity,"settingsView"),"categories");
        ui(categories[2]::requestFocus);
        String download=LiteTvUi.t("Download update","Descargar actualización");
        View action=control(download);
        ui(action::requestFocus);key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!manager.busy());
        check(requests.size()==1&&requests.get(0).contains("98.0.0")&&!manager.ready(),"Old asset failure did not leave a retryable release");
        View refresh=control(LiteTvUi.t("Check for updates","Buscar actualización"));
        if(action.hasFocus())key(KeyEvent.KEYCODE_DPAD_UP);
        check(refresh.hasFocus(),"Remote focus cannot reach the manual check after a failed download");
        key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!manager.busy());
        check(manager.available().tag.equals(r.tag)&&!manager.ready()&&requests.equals(Arrays.asList(requests.get(0),LiteReleaseFeed.API)),"Manual catalog refresh ignored the new release or auto-downloaded");
        key(KeyEvent.KEYCODE_DPAD_DOWN);check(action.hasFocus(),"Download action unreachable after manual check");
        key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!manager.busy());
        check(manager.ready()&&!manager.requested()&&requests.size()==3&&requests.get(2).equals(r.url),"Explicit retry failed to prepare the replacement");
        java.util.concurrent.CountDownLatch opened=new java.util.concurrent.CountDownLatch(1),resume=new java.util.concurrent.CountDownLatch(1);
        manager.transport=url->{opened.countDown();if(!resume.await(8,java.util.concurrent.TimeUnit.SECONDS))throw new IOException("Fixture timeout");return new ByteArrayInputStream("[]".getBytes("UTF-8"));};
        ui(refresh::requestFocus);key(KeyEvent.KEYCODE_DPAD_CENTER);
        try{
            check(opened.await(3,java.util.concurrent.TimeUnit.SECONDS)&&refresh.hasFocus(),"Check did not keep Cancel focused");
            key(KeyEvent.KEYCODE_DPAD_CENTER);
        }finally{resume.countDown();}
        await(()->!manager.busy());
        check(manager.ready()&&refresh.hasFocus()&&!manager.automatic()&&!manager.autoDownload(),"Cancelled refresh lost focus, cached APK or manual preferences");
        prefs.edit().putBoolean("automatic",true).putBoolean("download",true).commit();
    }
    void recoveryAfterRestartAndClockChange(Context c,File fixture,JSONObject good,LiteReleaseFeed.Release r)throws Exception{
        phase="orphan-part-on-restart";
        SharedPreferences prefs=LiteUpdateManager.prefs(c);
        File partial=new File(LiteUpdateManager.apk(c).getParentFile(),"download.part");
        Files.write(partial.toPath(),new byte[]{1,2,3});
        java.lang.reflect.Constructor<LiteUpdateManager> constructor=LiteUpdateManager.class.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        LiteUpdateManager restarted=constructor.newInstance(c);
        check(!partial.exists()&&restarted.ready(),"Cold startup left an incomplete transfer or removed the verified future APK");
        phase="retry-after-clock-correction";
        long now=System.currentTimeMillis();
        prefs.edit().putLong("checked",now).putLong("attempt",now).putLong("downloadAttempt",now+86400000L).remove("downloaded").commit();
        List<String> requests=new ArrayList<>();
        manager.transport=url->{requests.add(url);return new FileInputStream(fixture);};
        ui(manager::automaticCheck);await(()->!manager.busy());
        check(manager.ready()&&requests.equals(Collections.singletonList(r.url)),"A future download timestamp blocked retry after clock correction");
        phase="corrected-hash-on-auxiliary-feed";
        JSONObject stale=release(fixture,r.tag,"Vela-Lite-"+r.version+".apk",new String(new char[64]).replace((char)0,'0'));
        prefs.edit().putString("release",stale.toString()).remove("downloaded").commit();
        requests.clear();
        manager.transport=url->{
            requests.add(url);
            if(url.equals(LiteReleaseFeed.API))throw new IOException("Rate limited");
            if(url.equals(LiteReleaseFeed.FALLBACK))return new ByteArrayInputStream(new JSONArray().put(good).toString().getBytes("UTF-8"));
            return new FileInputStream(fixture);
        };
        ui(manager::check);await(()->!manager.busy());
        check(manager.ready()&&manager.available().sha256.equals(r.sha256)&&requests.equals(Arrays.asList(LiteReleaseFeed.API,LiteReleaseFeed.FALLBACK,r.url)),"Auxiliary catalog failed to repair an unusable cached digest");
    }
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){Bundle result=new Bundle();ActivityMonitor permission=null,installer=null;Context c=getTargetContext();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");
                InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){
            check(in.read()=='1',"Owned emulator only");
        }
        check(c.getPackageName().equals("tv.vela.launcher.lite"),"Wrong target");LiteUpdateManager.prefs(c).edit().clear().commit();
        manager=LiteUpdateManager.get(new ContextWrapper(c){
            @Override public Context getApplicationContext(){return this;}
            @Override public File getFilesDir(){
                if(Looper.myLooper()!=Looper.getMainLooper()&&cancelAtVerification.getAndSet(false))manager.cancel();
                return super.getFilesDir();
            }
        });
        activity=(Home)startActivitySync(new Intent(c,LiteHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));manager=LiteUpdateManager.get(c);originalTransport=manager.transport;File fixture=new File(c.getExternalFilesDir(null),"update-test/update.apk");check(fixture.isFile(),"Signed update fixture missing");String sha=hash(fixture);JSONObject good=release(fixture,"lite-v99.0.0-fixture","Vela-Lite-99.0.0-fixture.apk",sha);JSONArray feed=new JSONArray().put(release(fixture,"v99.0.0-preview","Vela-99.0.0-preview.apk",sha)).put(good);LiteReleaseFeed.Release r=LiteReleaseFeed.newest(feed,LiteUpdateManager.version(c),true);check(r!=null&&r.version.equals("99.0.0-fixture"),"Full Vela leaked into Lite feed");check(LiteReleaseFeed.newest(new JSONArray().put(good),"999.0.0",true)==null,"Downgrade offered");check(!LiteUpdateManager.allowed("http://github.com/LucasLG92/vela-tv/releases/download/lite-v1/a.apk")&&!LiteUpdateManager.allowed("https://github.com/other/repo/releases/download/lite-v1/a.apk"),"Unsafe update origin allowed");
        phase="automatic-download-and-integrity";check(manager.automatic()&&manager.autoDownload(),"Automatic updates not enabled by default");final int[] calls={0};manager.transport=url->{calls[0]++;return url.equals(LiteReleaseFeed.API)?new ByteArrayInputStream(feed.toString().getBytes("UTF-8")):new FileInputStream(fixture);};ui(manager::check);await(()->!manager.busy()&&manager.ready());check(calls[0]==2,"Unexpected requests or automatic download missing");LiteUpdateManager.verify(c,LiteUpdateManager.apk(c),r);int checked=calls[0];ui(manager::automaticCheck);Thread.sleep(150);check(calls[0]==checked,"Automatic check polled without interval");
        manualRecovery(c,fixture,good,r);
        recoveryAfterRestartAndClockChange(c,fixture,good,r);
        phase="api-limit-fallback";check(LiteUpdateManager.allowed(LiteReleaseFeed.FALLBACK)&&!LiteUpdateManager.allowed(LiteReleaseFeed.FALLBACK+"?other=1")&&!LiteUpdateManager.allowed("https://raw.githubusercontent.com/other/repo/main/lite/updates.json"),"Auxiliary feed origin not exact");final java.util.List<String> requests=new ArrayList<>();manager.transport=url->{requests.add(url);if(url.equals(LiteReleaseFeed.API))throw new IOException("HTTP 403 rate limit");if(url.equals(LiteReleaseFeed.FALLBACK))return new ByteArrayInputStream(new JSONArray().put(good).toString().getBytes("UTF-8"));return new FileInputStream(fixture);};LiteUpdateManager.apk(c).delete();LiteUpdateManager.prefs(c).edit().remove("downloaded").commit();ui(manager::check);await(()->!manager.busy()&&manager.ready());check(requests.equals(Arrays.asList(LiteReleaseFeed.API,LiteReleaseFeed.FALLBACK,r.url)),"Wrong fallback requests: "+requests);LiteUpdateManager.verify(c,LiteUpdateManager.apk(c),r);
        phase="older-fallback";
        JSONObject previousRelease=release(fixture,"lite-v98.0.0-fixture","Vela-Lite-98.0.0-fixture.apk",sha);
        manager.transport=url->{
            if(url.equals(LiteReleaseFeed.API))throw new IOException("API unavailable");
            if(url.equals(LiteReleaseFeed.FALLBACK))return new ByteArrayInputStream(new JSONArray().put(previousRelease).toString().getBytes("UTF-8"));
            throw new IOException("Unexpected download of previous version");
        };
        ui(manager::check);await(()->!manager.busy());
        check(manager.ready()&&manager.available().version.equals(r.version),"Older auxiliary feed displaced the verified APK");
        phase="both-feeds-unavailable";manager.transport=url->{throw new IOException("Offline");};ui(manager::check);await(()->!manager.busy());check(manager.ready()&&manager.available().sha256.equals(sha),"Failed feeds discarded verified download");
        phase="invalid-fallback";manager.transport=url->{if(url.equals(LiteReleaseFeed.API))throw new IOException("API limited");return new ByteArrayInputStream("[]".getBytes("UTF-8"));};ui(manager::check);await(()->!manager.busy());check(manager.ready(),"Empty auxiliary feed discarded cached update");manager.transport=url->url.equals(LiteReleaseFeed.API)?new ByteArrayInputStream(feed.toString().getBytes("UTF-8")):new FileInputStream(fixture);
        phase="replaced-asset";
        JSONObject replaced=release(fixture,r.tag,"Vela-Lite-"+r.version+".apk",new String(new char[64]).replace('\0','0'));
        LiteUpdateManager.prefs(c).edit().putBoolean("download",false).commit();
        manager.transport=url->new ByteArrayInputStream(new JSONArray().put(replaced).toString().getBytes("UTF-8"));
        ui(manager::check);await(()->!manager.busy());
        check(!manager.ready(),"Replaced Lite APK with the same tag and size was still marked ready");
        LiteUpdateManager.prefs(c).edit().putBoolean("download",true).commit();
        manager.transport=url->url.equals(LiteReleaseFeed.API)?new ByteArrayInputStream(feed.toString().getBytes("UTF-8")):new FileInputStream(fixture);
        ui(manager::check);await(()->!manager.busy()&&manager.ready());
        for(String name:new String[]{"wrong-package","wrong-signer"}){File bad=new File(c.getExternalFilesDir(null),"update-test/"+name+".apk");LiteReleaseFeed.Release wrong=new LiteReleaseFeed.Release(r.tag,r.version,r.url,hash(bad),bad.length(),true);boolean rejected=false;try{LiteUpdateManager.verify(c,bad,wrong);}catch(Exception expected){rejected=true;}check(rejected,"Accepted "+name);}
        try(RandomAccessFile file=new RandomAccessFile(LiteUpdateManager.apk(c),"rw")){file.seek(128);int b=file.read();file.seek(128);file.write(b^1);}boolean rejected=false;try{LiteUpdateManager.verify(c,LiteUpdateManager.apk(c),r);}catch(Exception expected){rejected=true;}check(rejected,"Tampered hash accepted");ui(manager::download);await(()->!manager.busy()&&manager.ready());
        phase="permission-return-resumes-installer";shell("appops set tv.vela.launcher.lite REQUEST_INSTALL_PACKAGES deny");IntentFilter pf=new IntentFilter(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);pf.addAction(Settings.ACTION_SECURITY_SETTINGS);pf.addDataScheme("package");permission=addMonitor(pf,new ActivityResult(Activity.RESULT_CANCELED,null),true);IntentFilter af=new IntentFilter(Intent.ACTION_VIEW);af.addDataType("application/vnd.android.package-archive");installer=addMonitor(af,new ActivityResult(Activity.RESULT_CANCELED,null),true);ui(()->manager.requestInstall(activity));check(permission.getHits()==1&&manager.requested(),"Explicit install not retained: hits="+permission.getHits()+", pending="+manager.requested()+", allowed="+activity.getPackageManager().canRequestPackageInstalls());shell("appops set tv.vela.launcher.lite REQUEST_INSTALL_PACKAGES allow");ui(()->{callActivityOnPause(activity);callActivityOnResume(activity);});ActivityMonitor seen=installer;await(()->seen.getHits()==1&&!manager.requested());check(activity.installer!=null&&(activity.installer.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&activity.installer.getClipData()!=null,"Installer URI grant missing");Uri uri=activity.installer.getData();check(uri.toString().equals("content://tv.vela.launcher.lite.updates/update.apk"),"Wrong provider URI");try(ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r")){check(fd.getStatSize()==fixture.length(),"Provider did not expose exact verified APK");}rejected=false;try{c.getContentResolver().openFileDescriptor(Uri.parse("content://tv.vela.launcher.lite.updates/other"),"r");}catch(FileNotFoundException expected){rejected=true;}check(rejected,"Provider exposed an unrelated path");
        phase="cancelled-verified-installer";
        ui(()->{activity.beforeHandoff=()->{manager.cancel();manager.check();};manager.requestInstall(activity);});
        await(()->!manager.busy());
        ui(()->{callActivityOnPause(activity);callActivityOnResume(activity);});
        await(()->!manager.busy());
        check(!manager.requested()&&manager.ready()&&seen.getHits()==1,"Cancelled verified installer reopened or discarded the prepared APK");
        phase="cancelled-during-verification";
        ui(()->{cancelAtVerification.set(true);manager.requestInstall(activity);});
        await(()->!manager.busy());
        check(!cancelAtVerification.get()&&!manager.requested()&&manager.ready()&&seen.getHits()==1,"Cancellation during verification discarded the prepared APK");
        phase="cancelled-feed-eof";
        long previousCheck=LiteUpdateManager.prefs(c).getLong("checked",0);
        manager.transport=url->new ByteArrayInputStream("[]".getBytes("UTF-8")){
            @Override public synchronized int read(byte[] bytes,int offset,int length){
                int n=super.read(bytes,offset,length);
                if(n==-1)manager.cancel();
                return n;
            }
        };
        ui(manager::check);await(()->!manager.busy());
        check(manager.ready()&&LiteUpdateManager.prefs(c).getLong("checked",0)==previousCheck,"Cancellation at feed EOF replaced the verified APK");
        java.util.concurrent.atomic.AtomicInteger interruptedFeeds=new java.util.concurrent.atomic.AtomicInteger();
        manager.transport=url->{
            interruptedFeeds.incrementAndGet();
            return new InputStream(){
                boolean started;
                @Override public int read()throws IOException{
                    if(!started){started=true;return '[';}
                    throw new IOException("Connection closed during response");
                }
            };
        };
        ui(manager::check);await(()->!manager.busy());
        check(interruptedFeeds.get()==2&&manager.ready()&&LiteUpdateManager.prefs(c).getLong("checked",0)==previousCheck,"Interrupted feeds changed the cached APK or successful-check time");
        phase="unavailable-installer-needs-explicit-retry";
        runOnMainSync(()->{activity.rejectInstaller=true;manager.requestInstall(activity);});
        check(activity.rejection.await(5,java.util.concurrent.TimeUnit.SECONDS),"Installer handoff was never attempted");
        check(!manager.requested()&&manager.ready(),"Unavailable installer left an automatic retry pending or discarded the verified download");
        ui(()->{callActivityOnPause(activity);callActivityOnResume(activity);});
        check(activity.rejectedLaunches==1&&seen.getHits()==1,"Activity resume reopened the unavailable installer");
        ui(()->{activity.rejectInstaller=false;manager.requestInstall(activity);});
        await(()->seen.getHits()==2&&!manager.requested());
        phase="invalid-prepared-installer";
        try(RandomAccessFile file=new RandomAccessFile(LiteUpdateManager.apk(c),"rw")){
            file.seek(128);int value=file.read();file.seek(128);file.write(value^1);
        }
        ui(()->manager.requestInstall(activity));await(()->!manager.busy());
        check(!manager.requested()&&!manager.ready()&&!LiteUpdateManager.apk(c).exists()&&seen.getHits()==2,"Corrupt prepared APK survived installer verification");
        phase="navigation-and-light-appearance";View[] nav=(View[])field(activity,"navigation");ui(nav[2]::requestFocus);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();check(nav[3].hasFocus(),"Apps did not move to Settings");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();check(nav[2].hasFocus(),"Settings did not move back to Apps");
        phase="post-update-cleanup";Files.copy(Paths.get(c.getApplicationInfo().sourceDir),LiteUpdateManager.apk(c).toPath(),StandardCopyOption.REPLACE_EXISTING);LiteUpdateManager.prefs(c).edit().putLong("cleaned",-1).commit();ui(manager::cleanup);check(!LiteUpdateManager.apk(c).exists(),"Installed APK not cleaned automatically");result.putString("result","PASS: isolated Lite release feed, defaults on, one check/download without polling, API 403 auxiliary fallback with exact source and verified download, cached update retained when offline or auxiliary metadata invalid, real signed APK hash/package/signer verification, tamper rejection, cancellation during verification, before installer handoff and at catalog EOF, explicit permission request survives pause/resume and opens intercepted installer exactly once, URI read grant/provider exact path, installed APK cleanup, Apps ↔ Settings remote navigation. No APK fixture installed, no network request.");
    }catch(Throwable e){result.putString("phase",phase);result.putString("error",android.util.Log.getStackTraceString(e));}finally{if(permission!=null)removeMonitor(permission);if(installer!=null)removeMonitor(installer);if(manager!=null&&originalTransport!=null)manager.transport=originalTransport;LiteUpdateManager.prefs(c).edit().clear().commit();LiteUpdateManager.apk(c).delete();if(activity!=null)ui(activity::finish);}finish(result.containsKey("error")?1:-1,result);}
}
