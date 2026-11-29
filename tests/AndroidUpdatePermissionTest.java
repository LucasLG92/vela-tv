package tv.vela.launcher;

import android.app.Instrumentation;
import android.content.*;
import android.os.Bundle;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;
import org.json.*;

/** Seeds/cleans a disposable fixture; the host tests real Settings and process death. */
public final class AndroidUpdatePermissionTest extends Instrumentation {
    private static final String[] UPDATE_KEYS={"automatic","download","previews","release","downloaded","installRequest","installRequestedAt"};
    private static final String[] SETUP_KEYS={"complete","initialized"};
    private String phase;
    public void onCreate(Bundle args){super.onCreate(args);phase=args.getString("phase","");start();}
    private void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}

    private JSONObject snapshot(SharedPreferences prefs,String[] keys)throws JSONException{
        JSONObject saved=new JSONObject();
        for(String key:keys)if(prefs.contains(key))saved.put(key,prefs.getAll().get(key));
        return saved;
    }
    private void restore(SharedPreferences prefs,String[] keys,JSONObject saved)throws JSONException{
        SharedPreferences.Editor edit=prefs.edit();
        for(String key:keys){
            Object value=saved.opt(key);
            if(value==null)edit.remove(key);
            else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
            else if(key.equals("installRequestedAt"))edit.putLong(key,saved.getLong(key));
            else edit.putString(key,saved.getString(key));
        }
        check(edit.commit(),"Cannot restore fixture preferences");
    }
    private void cleanup(Context c,File backup)throws Exception{
        JSONObject saved=new JSONObject(new String(Files.readAllBytes(backup.toPath()),StandardCharsets.UTF_8));
        restore(Updates.prefs(c),UPDATE_KEYS,saved.getJSONObject("updates"));
        restore(Personalization.prefs(c),SETUP_KEYS,saved.getJSONObject("setup"));
        Files.deleteIfExists(Updates.apk(c).toPath());
        Files.delete(backup.toPath());
    }
    private void prepare(Context c,File backup,Bundle result)throws Exception{
        File apk=Updates.apk(c);
        check(!apk.exists(),"Existing update APK; use a clean emulator");
        check(!backup.exists(),"Unfinished permission fixture; run its cleanup first");
        File stage=File.createTempFile("permission-test-",".apk",c.getCacheDir());
        try{
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            try(InputStream source=new DigestInputStream(getContext().getAssets().open("future.apk"),hash)){
                Files.copy(source,stage.toPath(),StandardCopyOption.REPLACE_EXISTING);
            }
            String version;
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(getContext().getAssets().open("version.txt"),StandardCharsets.UTF_8))){
                version=reader.readLine();
            }
            StringBuilder digest=new StringBuilder();
            for(byte b:hash.digest())digest.append(String.format(Locale.ROOT,"%02x",b&255));
            ReleaseFeed.Release release=new ReleaseFeed.Release("v"+version,version,ReleaseFeed.REPO+"/releases/download/v"+version+"/Vela-"+version+".apk",digest.toString(),stage.length(),true);
            Updates.verify(c,stage,release);
            Ui.init(c);
            result.putString("installLabel",Ui.tr("Instalar ","Install ","Instalar ")+version);
            result.putString("updatesLabel",Ui.tr("Atualizações","Updates","Actualizaciones"));
            result.putString("denial",Ui.tr("Permissão não concedida. Você pode tentar instalar novamente.","Permission not granted. You can try installing again.","No se ha concedido el permiso. Puedes volver a intentar la instalación."));
            SharedPreferences updates=Updates.prefs(c),setup=Personalization.prefs(c);
            JSONObject saved=new JSONObject().put("updates",snapshot(updates,UPDATE_KEYS)).put("setup",snapshot(setup,SETUP_KEYS));
            Files.createDirectories(apk.getParentFile().toPath());
            Files.write(backup.toPath(),saved.toString().getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
            try{
                Files.move(stage.toPath(),apk.toPath());
            }catch(Exception failed){
                Files.delete(backup.toPath());
                throw failed;
            }
            try{
                check(setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit(),"Cannot prepare setup");
                check(updates.edit().putBoolean("automatic",false).putBoolean("download",false).putBoolean("previews",true)
                        .remove("installRequest").remove("installRequestedAt").putString("release",release.json().toString())
                        .putString("downloaded",release.tag).commit(),"Cannot save fixture");
            }catch(Exception|AssertionError failed){
                cleanup(c,backup);
                throw failed;
            }
        }finally{Files.deleteIfExists(stage.toPath());}
    }
    public void onStart(){
        Bundle result=new Bundle();Context c=getTargetContext();
        try{
            check(TestEmulator.running(this),"Clean emulator required");
            check(!new PlexClient(c).connected()&&!new JellyfinClient(c).connected(),"Never run with personal accounts");
            File backup=new File(c.getCacheDir(),"permission-test-state.json");
            if(phase.equals("prepare"))prepare(c,backup,result);
            else if(phase.equals("queue"))check(Updates.requestInstallation(c),"Cannot persist explicit request");
            else if(phase.equals("consumed")){
                Intent intent=Updates.installIntent(c);
                android.content.pm.ActivityInfo installer=intent.resolveActivityInfo(c.getPackageManager(),
                        android.content.pm.PackageManager.MATCH_DEFAULT_ONLY|android.content.pm.PackageManager.MATCH_SYSTEM_ONLY);
                check(installer!=null,"Cannot resolve the system installer");
                check(c.checkUriPermission(intent.getData(),-1,installer.applicationInfo.uid,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ==android.content.pm.PackageManager.PERMISSION_DENIED,"Installer retained read access after cancellation");
                SharedPreferences p=Updates.prefs(c);
                check(p.getString("installRequest","").isEmpty()&&!p.contains("installRequestedAt"),"Installer request still pending after returning");
                check(Updates.ready(c,Updates.available(c)),"Verified download missing after cancellation");
            }else if(phase.equals("cleanup"))cleanup(c,backup);
            else throw new AssertionError("Unknown test phase");
            result.putString("pid",String.valueOf(android.os.Process.myPid()));
            result.putString("result","PASS permission fixture "+phase);
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finish(result.containsKey("error")?1:-1,result);
    }
}
