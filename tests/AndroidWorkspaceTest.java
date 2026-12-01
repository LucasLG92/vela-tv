package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.database.sqlite.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Same native feature checks in both editions, on an owned emulator with synthetic data only. */
public final class AndroidWorkspaceTest extends Instrumentation {
    private Activity activity;private VelaHub hub;private String phase="setup";private final Bundle result=new Bundle();private Context context;private boolean lite;
    private void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private Object get(Object o,String name)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    private View localRestoreAction()throws Exception{
        for(View control:(List<View>)get(hub,"controls"))
            if(((TextView)control).getText().toString().split("\n",2)[0].equals(L10n.text("Restore this TV's backup")))return control;
        throw new AssertionError("The local backup cannot be restored without leaving the backup screen");
    }

    private void firstLocalBackup(View[] categories)throws Exception{
        String original=VelaWorkspace.active(context);
        String profile=VelaWorkspace.create(context,"Local backup");
        try{
            VelaWorkspace.select(context,profile);
            File localCopy=new File(context.getFilesDir(),"vela-settings-"+profile+".json");
            ui(()->categories[1].performClick());
            ui(()->{View save=((List<View>)quiet(hub,"controls")).get(0);save.requestFocus();save.performClick();});
            await(()->((TextView)get(hub,"status")).getText().toString().equals(L10n.text("Backup saved.")));
            check(((List<View>)get(hub,"controls")).get(0).hasFocus(),"Saving the first backup moved remote focus");
            ui(localRestoreAction()::requestFocus);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->get(hub,"pending")!=null);
            List<View> preview=(List<View>)get(hub,"controls");
            check(preview.get(1).hasFocus(),"Restore confirmation did not focus Cancel");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);
            check(preview.get(0).hasFocus(),"Cannot reach Restore with the remote");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->get(hub,"pending")==null);
            check(hub.hasFocus(),"Cancelling the preview sent focus outside the backup panel");

            ui(localRestoreAction()::requestFocus);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->get(hub,"pending")!=null);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->((TextView)get(hub,"status")).getText().toString().equals(
                    VelaWorkspace.t("Settings restored. Close this panel to apply them.","Ajustes restaurados. Cierra este panel para aplicarlos.")));
            check(hub.hasFocus()&&VelaWorkspace.canUndo(context),"Restore lost remote focus or its recovery copy");
            if(!lite){
                View action=localRestoreAction();
                java.util.concurrent.atomic.AtomicReference<View> outside=new java.util.concurrent.atomic.AtomicReference<>();
                ui(()->{
                    action.requestFocus();action.performClick();
                    check(((VelaHub.Host)quiet(hub,"host")).header(action),"Could not focus the header");
                    outside.set(activity.getCurrentFocus());
                });
                await(()->get(hub,"pending")!=null);
                check(outside.get()!=null&&!hub.hasFocus()&&outside.get()==activity.getCurrentFocus(),
                        "Loading the preview stole focus back from the header");
                ui(()->{View cancel=((List<View>)quiet(hub,"controls")).get(1);cancel.requestFocus();cancel.performClick();});
            }
            try(InputStream in=new FileInputStream(localCopy)){check(!VelaWorkspace.read(in).toString().contains("never-export-sentinel"),"Local backup exported a credential");}context.getSharedPreferences("vela-workspace",0).edit().putString("document-profile-"+VelaHub.IMPORT,"not-the-active-profile").commit();ui(()->hub.result(VelaHub.IMPORT,Activity.RESULT_OK,new Intent().setData(android.net.Uri.parse("content://example.invalid/owned-document"))));check(((TextView)get(hub,"status")).getText().toString().equals(L10n.text("The profile changed. Choose the file again in this profile."))&&get(hub,"pending")==null,"A stale document result entered a different profile");
        }finally{
            VelaWorkspace.select(context,original);
            VelaWorkspace.delete(context,profile);
        }
    }

    private void overwriteDocument()throws Exception{
        String original=VelaWorkspace.active(context);
        String profile=VelaWorkspace.create(context,"USB backup");
        ContentResolver resolver=context.getContentResolver();
        android.net.Uri document=null;
        try{
            VelaWorkspace.select(context,profile);
            ContentValues values=new ContentValues();
            values.put("_display_name","vela-owned-backup-"+System.nanoTime()+".json");
            values.put("mime_type","application/json");
            document=resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
            check(document!=null,"Could not create the test document");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            VelaWorkspace.write(VelaWorkspace.snapshot(context),bytes);
            for(int i=0;i<2048;i++)bytes.write(' ');
            byte[] existing=bytes.toByteArray();
            try(OutputStream out=resolver.openOutputStream(document,"wt")){out.write(existing);}

            String base="Regional public television and educational programming with original documentary films and local daily news ";
            JSONArray groups=new JSONArray();
            for(int i=0;i<256;i++)groups.put(new JSONObject().put("k",base+i).put("n",base+i));
            List<SharedPreferences> sources=new ArrayList<>();
            for(int i=0;i<10;i++){
                SharedPreferences source=VelaWorkspace.channelPrefs(context,"owned-doc-"+i);
                sources.add(source);
                check(source.edit().putString("groups",groups.toString()).commit(),"Fixture write failed");
            }
            check(VelaWorkspace.snapshot(context).toString().getBytes("UTF-8").length>VelaWorkspace.MAX_BYTES,
                    "Fixture did not exceed the total backup limit");
            Intent selected=new Intent().setData(document);
            ui(()->hub.result(VelaHub.EXPORT,Activity.RESULT_OK,selected));
            await(()->((TextView)get(hub,"status")).getText().toString().equals(
                    VelaWorkspace.t("The operation could not be completed. Your accounts are unchanged.",
                                    "No se pudo completar la operación. Tus cuentas se conservan.")));
            try(InputStream in=resolver.openInputStream(document)){
                bytes.reset();
                byte[] buffer=new byte[4096];
                for(int count;(count=in.read(buffer))!=-1;)bytes.write(buffer,0,count);
                check(Arrays.equals(existing,bytes.toByteArray()),"A failed export truncated the existing backup");
            }
            for(SharedPreferences source:sources)source.edit().clear().commit();
            VelaReading.prefs(context).edit().putInt("text",2).commit();
            ui(()->hub.result(VelaHub.EXPORT,Activity.RESULT_OK,selected));
            await(()->((TextView)get(hub,"status")).getText().toString().equals(
                    VelaWorkspace.t("Backup exported without account credentials.","Copia exportada sin credenciales de cuentas.")));
            try(InputStream in=resolver.openInputStream(document)){
                check(VelaWorkspace.read(in).getJSONObject("settings").getJSONObject("vela-reading").getInt("text")==2,
                        "A smaller valid backup did not replace the previous document");
            }
        }finally{
            if(document!=null)resolver.delete(document,null,null);
            VelaWorkspace.select(context,original);
            VelaWorkspace.delete(context,profile);
        }
    }

    private void antennaAcrossModes()throws Exception{
        String original=VelaWorkspace.active(context);
        String originalMode=VelaEdition.prefs(context).getString("mode",null);
        String profile=VelaWorkspace.create(context,"Antenna restore");
        try{
            VelaWorkspace.select(context,profile);
            VelaEdition.select(context,"lite");
            LiveTvData.Channel dvb=new LiveTvData.Channel(41,"tuner","1","Uno",false,true,false,"TYPE_DVB_T:1:2:3");
            LiveTvData.Channel unique=new LiveTvData.Channel(42,"tuner","2","Dos",false,true,false);
            LiveTvData.Channel local=new LiveTvData.Channel(43,"tuner","3","Regional",false,true,false);
            LiveTvData.Channel namesake=new LiveTvData.Channel(44,"tuner","4","Regional",false,true,false);
            List<LiveTvData.Channel> lineup=Arrays.asList(dvb,unique,local,namesake);
            List<String> keys=Arrays.asList(LiteChannelPersonal.key(unique,lineup),LiteChannelPersonal.key(local,lineup),LiteChannelPersonal.key(dvb,lineup));
            TvPersonalization personal=new TvPersonalization(context,"antenna");
            personal.order(keys);
            for(LiveTvData.Channel channel:Arrays.asList(dvb,unique,local))
                personal.hide(LiteChannelPersonal.key(channel,lineup),channel.name,true);

            VelaEdition.select(context,"full");
            personal.hide("ant-800000001","Old Full row",true);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            VelaWorkspace.write(VelaWorkspace.snapshot(context),bytes);
            JSONObject backup=VelaWorkspace.read(new ByteArrayInputStream(bytes.toByteArray()));
            VelaWorkspace.channelPrefs(context,"antenna").edit().clear().commit();
            personal.hide("ant-800000002","Current Full row",true);
            VelaWorkspace.apply(context,backup,true);
            check(personal.order().equals(keys),"Full restore discarded Lite antenna order");
            check(personal.hiddenKeys().containsAll(keys),"Full restore discarded Lite hidden channels");
            check(personal.hidden("ant-800000002")&&!personal.hidden("ant-800000001"),
                    "An unresolved Full row displaced the destination's antenna settings");

            VelaEdition.select(context,"lite");
            LiveTvData.Channel renamed=new LiveTvData.Channel(51,"tuner","8","Nuevo Uno",false,true,false,"TYPE_DVB_T:1:2:3");
            LiveTvData.Channel renumbered=new LiveTvData.Channel(52,"tuner","9","Dos",false,true,false);
            LiveTvData.Channel moved=new LiveTvData.Channel(53,"tuner","10","Regional",false,true,false);
            List<LiveTvData.Channel> rescanned=Arrays.asList(renamed,renumbered,moved,namesake);
            check(LiteChannelPersonal.visible(context,rescanned).equals(Arrays.asList(moved,namesake)),
                    "Retuning lost a hidden DVB or unique-name channel, or guessed an ambiguous station");
            List<LiveTvData.Channel> sorted=new ArrayList<>(rescanned);
            LiteChannelPersonal.sort(context,sorted,rescanned);
            check(sorted.equals(Arrays.asList(renumbered,renamed,moved,namesake)),"Lite order did not survive retuning");
        }finally{
            VelaWorkspace.select(context,original);
            VelaWorkspace.delete(context,profile);
            VelaEdition.select(context,"lite".equals(originalMode)?"lite":"full");
            if(originalMode==null)VelaEdition.prefs(context).edit().remove("mode").commit();
        }
    }
    private void duplicateSourceStations()throws Exception{
        String service=LiveTvData.hash("station-two");
        JSONObject exported=new JSONObject()
                .put("ant-1",new JSONObject().put("name","canal demo").put("radio",false))
                .put("ant-2",new JSONObject().put("name","canal  demo").put("service",service).put("radio",false));
        Map<String,JSONObject> destination=Collections.singletonMap("ant-9",
                new JSONObject().put("name","canal demo").put("service",service).put("radio",false));
        Map<String,String> matches=VelaAntennaBackup.match(exported,destination);
        check("ant-9".equals(matches.get("ant-2"))&&!matches.containsKey("ant-1"),
                "Two old stations resolved to the only remaining namesake after a rescan");
        Map<String,JSONObject> source=new HashMap<>();
        source.put("ant-1",exported.getJSONObject("ant-1"));
        source.put("ant-2",exported.getJSONObject("ant-2"));
        JSONObject partial=VelaAntennaBackup.descriptors(source,Collections.singleton("ant-1"));
        check(!VelaAntennaBackup.match(partial,destination).containsKey("ant-1"),
                "An unselected namesake was ignored when exporting a favourite");
        exported.getJSONObject("ant-2").put("name","original name");
        check(!VelaAntennaBackup.match(exported,destination).containsKey("ant-1"),
                "Name matching claimed a destination already identified by DVB");
    }
    private void restoreWithPendingReminder()throws Exception{
        String previous=VelaWorkspace.active(context);
        String profile=VelaWorkspace.create(context,"Programme restore");
        try{
            VelaWorkspace.select(context,profile);
            String title="Synthetic broadcast";
            long start=System.currentTimeMillis()/1000+900;
            VelaShows.toggle(context,title);
            VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing(title,"Station",start,start+1800)));
            VelaShows.prefs(context).edit().putLong("scan",17).putLong("shown",start-3600).commit();
            JSONObject original=VelaWorkspace.snapshot(context);
            JSONObject foreign=new JSONObject(original.toString()).put("edition",VelaEdition.lite(context)?"full":"lite");
            foreign.getJSONObject("settings").put("vela-reading",new JSONObject().put("text",2))
                    .remove("vela-programmes");
            VelaWorkspace.apply(context,foreign,true);
            check(VelaReading.choice(context,"text",2)==2,"The shared reading setting did not restore");
            check(VelaShows.cached(context).size()==1&&VelaShows.prefs(context).getLong("scan",0)==17
                    &&VelaShows.prefs(context).getLong("shown",0)==start-3600,
                    "Cross-edition restore erased a local reminder schedule");
            VelaWorkspace.undo(context);
            check(VelaReading.choice(context,"text",2)==0&&VelaShows.cached(context).size()==1,
                    "Undo of a reading change erased the upcoming broadcast");

            VelaSync.pair(context,"synthetic-peer",foreign);
            check(VelaReading.choice(context,"text",2)==2&&VelaShows.cached(context).size()==1,
                    "Pairing with the other edition erased the local reminder schedule");
            VelaSync.forget(context);

            String channels="tv-personal-"+LiveTvData.hash("owned-stations");
            JSONObject changedVisibility=new JSONObject(original.toString());
            changedVisibility.getJSONObject("settings").put(channels,new JSONObject().put("hidden",
                    new JSONArray().put(new JSONObject().put("k","local").put("n","Station")).toString()));
            VelaWorkspace.apply(context,changedVisibility,true);
            check(!VelaShows.prefs(context).contains("airings")&&!VelaShows.prefs(context).contains("scan"),
                    "A channel visibility change retained stale airings");
            VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing(title,"Station",start,start+1800)));
            changedVisibility.getJSONObject("settings").remove("vela-programmes");
            VelaWorkspace.apply(context,changedVisibility,true);
            check(!VelaShows.prefs(context).contains("airings")&&!VelaShows.prefs(context).contains("scan")
                    &&!VelaShows.prefs(context).contains("shown"),"Changed followed programmes retained a stale reminder schedule");
        }finally{
            VelaWorkspace.select(context,previous);
            VelaWorkspace.delete(context,profile);
        }
    }
    private void tonightWindow(String instant,String expectedStart,String expectedEnd){
        Calendar local=Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid"));
        local.setTimeInMillis(java.time.Instant.parse(instant).toEpochMilli());
        long[] window=VelaDiscovery.bounds(1,local);
        check(window[0]==java.time.Instant.parse(expectedStart).getEpochSecond()
                &&window[1]==java.time.Instant.parse(expectedEnd).getEpochSecond(),"Wrong overnight guide at "+instant);
    }
    private void simultaneousAlerts(NotificationManager manager,long start) throws Exception {
        List<VelaShows.Airing> airings=new ArrayList<>();
        for(int i=1;i<=5;i++)airings.add(new VelaShows.Airing("Pending alert","Station "+i,start,start+1800));
        VelaShows.replace(context,airings);
        try{
            new VelaReminderReceiver().onReceive(context,new Intent(context.getPackageName()+".PROGRAMME"));
            await(()->{
                for(android.service.notification.StatusBarNotification item:manager.getActiveNotifications()){
                    Notification notice=item.getNotification();
                    if(!"vela-programmes".equals(notice.getChannelId())||notice.number!=airings.size())continue;
                    CharSequence[] lines=notice.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
                    if(lines!=null&&lines.length==5&&lines[4].toString().contains("Station 5"))return true;
                }
                return false;
            });
            check(VelaShows.prefs(context).getLong("shown",0)==start,"Combined reminder did not record its broadcasts");
        }finally{
            for(int id=703;id<=706;id++)manager.cancel(id);
        }
    }
    private void blockedAlertRemainsPending() throws Exception {
        Context blocked=new ContextWrapper(context){
            @Override public int checkSelfPermission(String permission){
                if(permission.equals("android.permission.POST_NOTIFICATIONS"))return android.content.pm.PackageManager.PERMISSION_DENIED;
                return super.checkSelfPermission(permission);
            }
            @Override public Object getSystemService(String name){
                if(Build.VERSION.SDK_INT<33&&Context.NOTIFICATION_SERVICE.equals(name))return null;
                return super.getSystemService(name);
            }
        };
        long now=System.currentTimeMillis()/1000;
        VelaShows.toggle(blocked,"Pending alert");
        VelaShows.replace(blocked,Collections.singletonList(new VelaShows.Airing("Pending alert","Demo",now+60,now+1800)));
        VelaShows.enabled(blocked,true);
        try{
            new VelaReminderReceiver().onReceive(blocked,new Intent(blocked.getPackageName()+".PROGRAMME"));
            check(VelaShows.prefs(blocked).getLong("shown",0)==0,"Blocked reminder was recorded as already shown");
            if(VelaShows.permitted(context)){
                new VelaReminderReceiver().onReceive(context,new Intent(context.getPackageName()+".PROGRAMME"));
                check(VelaShows.prefs(context).getLong("shown",0)==now+60,"Allowed reminder did not reach Android");
                NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
                manager.cancel(704);
                phase="simultaneous-reminders";
                simultaneousAlerts(manager,now+90);
            }
        }finally{
            VelaShows.enabled(blocked,false);
            VelaShows.toggle(blocked,"Pending alert");
        }
    }
    private void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    interface Ready{boolean ready()throws Exception;}
    private void await(Ready r)throws Exception{long end=SystemClock.elapsedRealtime()+12000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(r.ready())return;Thread.sleep(30);}throw new AssertionError("Timeout: "+phase);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){super.onStart();context=getTargetContext();lite=context.getPackageName().endsWith(".lite");Locale.setDefault(new Locale("es","ES"));try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        VelaWorkspace.registry(context).edit().clear().commit();for(String n:new String[]{"vela-reading","vela-remote","vela-programmes","visuals","sidebar_apps","lite_home","lite_tv","live-tv"})context.getSharedPreferences(n,0).edit().clear().commit();
        phase="safe-backup";VelaWorkspace.prefs(context,"visuals").edit().putInt("appearance_color",2).putBoolean("light",true).commit();VelaWorkspace.prefs(context,"sidebar_apps").edit().putString("slots","[\"com.example.demo\"]").commit();VelaWorkspace.prefs(context,"live-tv").edit().putStringSet("favorites-"+LiveTvData.hash("owned-source"),new HashSet<>(Arrays.asList("one","two"))).commit();new TvPersonalization(context,"owned-source").hide("hidden","Canal de demostración",true);
        for(String n:new String[]{"plex","jellyfin","xtream","xmltv","updates"})context.getSharedPreferences(n,0).edit().putString("private-test","never-export-sentinel").commit();context.getSharedPreferences("live-tv",0).edit().putString("m3u-private","never-export-sentinel").commit();
        JSONObject backup=VelaWorkspace.snapshot(context);String encoded=backup.toString();check(!encoded.contains("never-export-sentinel")&&!encoded.contains("m3u-private")&&!encoded.contains("private-test"),"Account or update data escaped the allowlist");check(encoded.contains("appearance_color")&&encoded.contains("favorites-")&&encoded.contains("hidden"),"Portable choices missing");ByteArrayOutputStream bytes=new ByteArrayOutputStream();VelaWorkspace.write(backup,bytes);JSONObject roundtrip=VelaWorkspace.read(new ByteArrayInputStream(bytes.toByteArray()));
        phase="restore-undo";VelaWorkspace.prefs(context,"visuals").edit().putInt("appearance_color",4).commit();VelaWorkspace.prefs(context,"vela-reading").edit().putInt("text",2).commit();VelaWorkspace.apply(context,roundtrip,true);check(VelaWorkspace.prefs(context,"visuals").getInt("appearance_color",-1)==2&&!VelaWorkspace.prefs(context,"vela-reading").contains("text"),"Snapshot restore left later settings behind");check(context.getSharedPreferences("live-tv",0).getString("m3u-private","").equals("never-export-sentinel"),"Restore changed credentials");VelaWorkspace.undo(context);check(VelaWorkspace.prefs(context,"visuals").getInt("appearance_color",-1)==4&&VelaReading.choice(context,"text",2)==2,"Undo lost previous state");
        phase="invalid-backups";String before=VelaWorkspace.snapshot(context).toString();for(JSONObject invalid:Arrays.asList(new JSONObject(encoded).put("version",99),new JSONObject(encoded).put("settings",new JSONObject().put("plex",new JSONObject().put("token","bad"))),new JSONObject(encoded).put("settings",new JSONObject().put("visuals",new JSONObject().put("light","wrong-type"))),new JSONObject(encoded).put("settings",new JSONObject().put("vela-reading",new JSONObject().put("margin",99))),new JSONObject(encoded).put("settings",new JSONObject().put("vela-remote",new JSONObject().put("search_key",KeyEvent.KEYCODE_DPAD_UP))))){boolean refused=false;try{VelaWorkspace.apply(context,invalid,true);}catch(IOException expected){refused=true;}check(refused,"Malformed or reserved settings accepted");}check(VelaWorkspace.prefs(context,"visuals").getInt("appearance_color",-1)==4,"Invalid import mutated preferences");boolean oversized=false;try{VelaWorkspace.read(new ByteArrayInputStream(new byte[VelaWorkspace.MAX_BYTES+1]));}catch(IOException expected){oversized=true;}check(oversized,"Oversized backup accepted");
        phase="nested-document-rejection";StringBuilder nested=new StringBuilder();for(int i=0;i<30;i++)nested.append('[');nested.append('0');for(int i=0;i<30;i++)nested.append(']');boolean deepRefused=false;try{VelaWorkspace.read(new ByteArrayInputStream(("{\"settings\":"+nested+"}").getBytes("UTF-8")));}catch(IOException expected){deepRefused=true;}check(deepRefused,"Deeply nested document reached the JSON parser");boolean trailingRefused=false;try{VelaWorkspace.read(new ByteArrayInputStream((encoded+" trailing-data").getBytes("UTF-8")));}catch(IOException expected){trailingRefused=true;}check(trailingRefused,"Trailing document content accepted");
        phase="profiles";String child=VelaWorkspace.create(context,"Familia · Demostración");VelaWorkspace.select(context,child);check(!VelaWorkspace.prefs(context,"visuals").contains("appearance_color")&&new TvPersonalization(context,"owned-source").hidden().isEmpty(),"New profile inherited another person's choices");VelaWorkspace.prefs(context,"visuals").edit().putInt("appearance_color",1).commit();new TvPersonalization(context,"owned-source").hide("own","Solo este perfil",true);VelaWorkspace.select(context,VelaWorkspace.DEFAULT);check(VelaWorkspace.prefs(context,"visuals").getInt("appearance_color",-1)==4&&!new TvPersonalization(context,"owned-source").hidden("own"),"Profile choices leaked");VelaWorkspace.select(context,child);check(new TvPersonalization(context,"owned-source").hidden("own"),"Profile choices not persisted");VelaWorkspace.delete(context,child);check(VelaWorkspace.active(context).equals(VelaWorkspace.DEFAULT)&&!VelaWorkspace.profiles(context).containsKey(child),"Deleting active profile did not recover Principal");
        phase="cross-edition";JSONObject cross=new JSONObject().put("format","vela-settings").put("version",1).put("edition",lite?"full":"lite").put("settings",new JSONObject().put("vela-reading",new JSONObject().put("text",1)).put("visuals",new JSONObject().put("appearance_color",0)));VelaWorkspace.apply(context,cross,true);check(VelaReading.choice(context,"text",2)==1&&VelaWorkspace.prefs(context,"visuals").getInt("appearance_color",-1)==4,"Cross-edition restore applied unsupported choices");
        phase="antenna-duplicate-source-names";duplicateSourceStations();
        phase="restore-with-pending-reminder";restoreWithPendingReminder();
        phase="programme-index";File index=new File(context.getCacheDir(),"owned-workspace-epg.db");index.delete();try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(index,null)){db.execSQL("CREATE TABLE aliases(alias TEXT,channel TEXT)");db.execSQL("CREATE TABLE programmes(channel TEXT,start INTEGER,end INTEGER,title TEXT)");db.execSQL("INSERT INTO aliases VALUES ('name:demo','one'),('name:foreign','foreign')");long now=System.currentTimeMillis()/1000;for(int i=0;i<42;i++)db.execSQL("INSERT INTO programmes VALUES ('one',?,?,?)",new Object[]{now+600+i*1800,now+1200+i*1800,"El café T1 E"+i});db.execSQL("INSERT INTO programmes VALUES ('foreign',?,?,?)",new Object[]{now+900,now+1800,"El café · ajeno"});Map<String,String> names=new HashMap<>();names.put("name:demo","Canal · Demostración");List<VelaShows.Airing> first=VelaGuideSearch.read(db,names,"alias","cafe",0,new CancellationSignal()),second=VelaGuideSearch.read(db,names,"alias","cafe",1,new CancellationSignal());check(first.size()==24&&second.size()==18&&second.get(0).start>first.get(23).start,"Schedule search is not paginated or accent-insensitive");for(VelaShows.Airing p:first)check(p.channel.equals("Canal · Demostración"),"A channel outside the local tuner leaked into search");CancellationSignal canceled=new CancellationSignal();canceled.cancel();boolean stopped=false;try{VelaGuideSearch.read(db,names,"alias","café",0,canceled);}catch(OperationCanceledException expected){stopped=true;}check(stopped,"Cancelled search kept reading");}index.delete();
        phase="tonight across midnight";
        tonightWindow("2025-01-07T01:15:00Z","2025-01-07T01:15:00Z","2025-01-07T03:00:00Z");
        tonightWindow("2025-01-07T03:00:00Z","2025-01-07T17:00:00Z","2025-01-08T03:00:00Z");
        tonightWindow("2025-01-07T20:15:00Z","2025-01-07T20:15:00Z","2025-01-08T03:00:00Z");
        // The spring and autumn overnight windows have different lengths.
        tonightWindow("2025-03-29T17:00:00Z","2025-03-29T17:00:00Z","2025-03-30T02:00:00Z");
        tonightWindow("2025-10-25T16:00:00Z","2025-10-25T16:00:00Z","2025-10-26T03:00:00Z");
        phase="following-subtitled-episodes";
        String firstEpisode="Órbita T1 E1: Despegue";
        String nextEpisode="Órbita S02E03 — Regreso";
        VelaShows.toggle(context,firstEpisode);
        check(VelaShows.follows(context,firstEpisode)&&VelaShows.follows(context,nextEpisode),"Following an episode with a subtitle lost the series");
        check(!VelaShows.follows(context,"Órbita S2E3X")&&!VelaShows.follows(context,"Órbita extendida"),"A different show was treated as the followed series");
        long starts=System.currentTimeMillis()/1000+900;
        VelaShows.Airing subtitled=new VelaShows.Airing(nextEpisode,"Canal orbital",starts,starts+600);
        VelaShows.remember(context,Collections.singletonList(subtitled));
        check(VelaShows.cached(context).stream().anyMatch(p->nextEpisode.equals(p.title)),"A followed subtitled episode did not reach the upcoming broadcasts");
        VelaShows.toggle(context,nextEpisode);
        check(!VelaShows.follows(context,firstEpisode)&&!VelaShows.rules(context).contains("Órbita"),"Stopping from another episode left a duplicate follow rule");
        phase="recurring-shows";VelaShows.toggle(context,"El café T1 E1");check(VelaShows.follows(context,"El café T1 E9"),"Episode title did not match a recurring programme");long now=System.currentTimeMillis()/1000;VelaShows.remember(context,Arrays.asList(new VelaShows.Airing("El café T1 E9","Canal · Demostración",now+3600,now+5400),new VelaShows.Airing("Otro programa","Otro canal",now+60,now+600)));check(VelaShows.cached(context).size()==1&&!VelaShows.enabled(context),"Unfollowed programme accepted or notifications enabled without consent");VelaShows.toggle(context,"El café T1 E2");check(VelaShows.rules(context).isEmpty()&&VelaShows.cached(context).isEmpty(),"Unfollow left another episode subscribed");
        phase="blocked programme alerts";
        blockedAlertRemainsPending();
        if(!lite&&VelaEdition.fullAvailable()){phase="antenna-round-trip-across-modes";antennaAcrossModes();}
        phase="antenna-portability";String service=LiveTvData.hash("owned-dvb-service");JSONObject exported=new JSONObject().put("ant-1",new JSONObject().put("service",service).put("name","canal demo").put("radio",false)).put("ant-2",new JSONObject().put("service","").put("name","ambiguous").put("radio",false));Map<String,JSONObject> stations=new HashMap<>();stations.put("ant-90",new JSONObject().put("service",service).put("name","renamed demo").put("radio",false));stations.put("ant-91",new JSONObject().put("service","").put("name","ambiguous").put("radio",false));stations.put("ant-92",new JSONObject().put("service","").put("name","ambiguous").put("radio",false));Map<String,String> matches=VelaAntennaBackup.match(exported,stations);check(matches.get("ant-1").equals("ant-90")&&!matches.containsKey("ant-2"),"Antenna restore guessed a row ID or an ambiguous station name");
        phase="antenna-name-after-rescan";
        JSONObject oldNames=new JSONObject()
                .put("ant-3",new JSONObject().put("name","canal  demo").put("radio",false))
                .put("ant-4",new JSONObject().put("name","").put("radio",false));
        Map<String,JSONObject> rescanned=new HashMap<>();
        rescanned.put("ant-93",new JSONObject().put("name","canal demo").put("radio",false));
        rescanned.put("ant-94",new JSONObject().put("name","").put("radio",false));
        rescanned.put("ant-95",new JSONObject().put("name","canal demo").put("radio",true));
        Map<String,String> recovered=VelaAntennaBackup.match(oldNames,rescanned);
        check("ant-93".equals(recovered.get("ant-3")),"A spacing change lost a unique antenna station after a rescan");
        check(!recovered.containsKey("ant-4"),"An empty name identified an unrelated station");
        rescanned.put("ant-96",new JSONObject().put("name","canal\u00a0demo").put("radio",false));
        check(!VelaAntennaBackup.match(oldNames,rescanned).containsKey("ant-3"),"Equivalent whitespace hid an ambiguous station name");
        phase="reading-density";for(int n=0;n<3;n++){VelaReading.prefs(context).edit().putInt("text",n).putInt("density",0).commit();check(VelaReading.rows(context)==6-n,"Large text did not reduce guide rows");}VelaReading.prefs(context).edit().clear().commit();
        phase="shortcuts";VelaRemote.assign(context,"search_key",KeyEvent.KEYCODE_PROG_RED);VelaRemote.assign(context,"profiles_key",KeyEvent.KEYCODE_PROG_RED);check(!VelaRemote.prefs(context).contains("search_key")&&VelaRemote.destination(context,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_PROG_RED))==4,"Shortcut collision was not resolved");check(!VelaRemote.allowed(KeyEvent.KEYCODE_HOME)&&!VelaRemote.allowed(KeyEvent.KEYCODE_VOLUME_UP)&&!VelaRemote.allowed(KeyEvent.KEYCODE_DPAD_CENTER),"Reserved system/navigation key can be remapped");VelaRemote.prefs(context).edit().clear().commit();
        for(String n:new String[]{"plex","jellyfin","xtream","xmltv","updates"})context.getSharedPreferences(n,0).edit().remove("private-test").commit();context.getSharedPreferences("personalization",0).edit().putBoolean("initialized",true).putBoolean("complete",true).commit();context.getSharedPreferences(lite?"lite_updates":"updates",0).edit().putBoolean("automatic",false).commit();
        VelaWorkspace.prefs(context,"visuals").edit().putInt("appearance_color",0).commit();
        phase="native-activity";String name=lite?"tv.vela.launcher.LiteHomeActivity":"tv.vela.launcher.HomeActivity";activity=startActivitySync(new Intent().setClassName(context.getPackageName(),name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("velaTools",2));await(()->get(activity,"hub")!=null);hub=(VelaHub)get(activity,"hub");
        phase="native-theme-and-focus";View[] categories=(View[])get(hub,"categories");check(categories.length==10&&categories[2].hasFocus(),"Tools did not enter the selected category");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();check(((List<View>)get(hub,"controls")).get(0).hasFocus(),"Right did not enter tool options");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();View focus=activity.getCurrentFocus();boolean inside=false;for(View v=focus;v!=null;){if(v==hub){inside=true;break;}android.view.ViewParent parent=v.getParent();v=parent instanceof View?(View)parent:null;}check(inside,"Remote focus escaped behind the tools panel");ui(()->((List<View>)quiet(hub,"controls")).get(0).requestFocus());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();check(categories[2].hasFocus(),"Left did not return to tool categories");
        phase="native-file-flows";firstLocalBackup(categories);
        if(Build.VERSION.SDK_INT>=29){phase="overwrite-validated-document";overwriteDocument();}
        phase="native-captures";for(int tab:new int[]{2,1,4,5,3,0}){final int at=tab;ui(()->categories[at].performClick());capture("workspace-"+tab+"-demo.png");}check(hub.getContext()==activity,"Tools opened in a separate activity");
        phase="native-large-text";VelaReading.prefs(context).edit().putInt("text",2).putInt("margin",3).commit();ui(()->((VelaHub.Owner)activity).tools(2));hub=(VelaHub)get(activity,"hub");View[] largeCategories=(View[])get(hub,"categories");capture("workspace-large-demo.png");for(View category:largeCategories){TextView view=(TextView)category;if(view.getLayout()!=null)check(view.getLayout().getHeight()<=view.getHeight()-view.getPaddingTop()-view.getPaddingBottom()+3,"Large category text is clipped");}LinearLayout options=(LinearLayout)get(hub,"options");for(int i=0;i<options.getChildCount();i++)if(options.getChildAt(i) instanceof TextView){TextView view=(TextView)options.getChildAt(i);if(view.getLayout()!=null)check(view.getLayout().getHeight()<=view.getHeight()-view.getPaddingTop()-view.getPaddingBottom()+3,"Large text is clipped");}
        phase="native-search-and-cancellation";ui(()->largeCategories[0].performClick());EditText field=(EditText)get(hub,"input");ui(()->{field.setText("YouTube");field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);});await(()->!(Boolean)get(get(hub,"searchView"),"loading"));capture("workspace-search-demo.png");
        phase="release";ui(hub::close);check(((ExecutorService)get(hub,"worker")).isShutdown(),"Closed tools retained a worker");hub=null;VelaShows.cancel(context);
        result.putString("result","PASS "+context.getPackageName()+": credential-free export/import, strict schema/size/reserved-key rejection, first local backup immediately restorable, complete restore and undo, per-profile persistence/deletion, cross-edition compatibility, local-channel-only EPG search with accents/pagination/cancellation, recurring title matching, notification opt-in, guide density, shortcut collision, themed integrated Activity/D-pad focus, large-text reflow, native demo captures and worker release. Emulator only.");
    }catch(Throwable failure){result.putString("phase",phase);result.putString("error",android.util.Log.getStackTraceString(failure));}finally{if(activity!=null)ui(()->{if(hub!=null)hub.close();activity.finish();});VelaShows.cancel(context);VelaWorkspace.registry(context).edit().clear().commit();for(String n:new String[]{"vela-reading","vela-remote","vela-programmes","visuals","sidebar_apps","lite_home","lite_tv","live-tv"})context.getSharedPreferences(n,0).edit().clear().commit();}finish(result.containsKey("error")?1:-1,result);}
    private Object quiet(Object o,String n){try{return get(o,n);}catch(Exception e){throw new IllegalStateException(e);}}
    private void capture(String name)throws Exception{Thread.sleep(180);waitForIdleSync();Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"Native screenshot missing");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),name))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
}
