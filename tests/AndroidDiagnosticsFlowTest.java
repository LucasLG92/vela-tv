package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exercise the two entry points to the device report and the compatibility assistant with a remote. */
public final class AndroidDiagnosticsFlowTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;

    private static final String NAME="Diagnóstico de prueba";
    @Override public void onCreate(Bundle args){super.onCreate(args);this.args=args;start();}
    private void await(BooleanSupplier done,String detail){
        long end=SystemClock.uptimeMillis()+7000;
        boolean[] ready={false};
        do{
            runOnMainSync(()->ready[0]=done.getAsBoolean());
            if(ready[0])return;
            SystemClock.sleep(60);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError(detail);
    }
    private void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    private TextView find(String title){
        ArrayList<View> views=new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(views,title,View.FIND_VIEWS_WITH_TEXT);
        for(View v:views)if(v instanceof TextView && v.isShown() &&
                ((TextView)v).getText().toString().split("\\n",2)[0].equals(title))return (TextView)v;
        return null;
    }
    private void open(String title){
        await(()->find(title)!=null,"Missing "+title);
        runOnMainSync(()->find(title).requestFocus());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }
    private void focused(String title){
        await(()->find(title)!=null && find(title).hasFocus(),"Expected focus on "+title);
    }
    private void shot(String step)throws Exception{
        SystemClock.sleep(350);
        Bitmap b=getUiAutomation().takeScreenshot();
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"diagnostics-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }

    private void openDiagnostics(){
        runOnMainSync(()->((VelaHub.Owner)activity).tools(5));
        await(()->find(L10n.text("Compatibility assistant"))!=null,"Missing diagnostics");
    }
    private void diagnostics()throws Exception{
        String compatibility=L10n.text("Compatibility assistant"),hdmi=L10n.text("HDMI connections");
        String antenna=L10n.text("Antenna and guide"),checks=L10n.text("Run device checks");
        String direct=L10n.text("Show device report"),back=L10n.text("Back");
        open(compatibility);open(hdmi);shot("hdmi");
        if(TvInputs.all(context).isEmpty()){
            check(find(L10n.text("No HDMI inputs reported by this TV."))!=null,"Missing HDMI empty state");
            check(find(L10n.text("Try the Input or Source button on your TV remote."))!=null,"Missing remote fallback");
        }
        key(KeyEvent.KEYCODE_BACK);focused(hdmi);
        open(antenna);key(KeyEvent.KEYCODE_BACK);focused(antenna);
        open(checks);
        String system="▾  "+L10n.text("System and memory");
        focused(system);shot("report");
        TextView group=find(system);
        check(group.getContentDescription().toString().contains(L10n.text("Expanded")),"Missing expanded accessibility label");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        focused("›  "+L10n.text("Home and permissions"));
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        focused("▾  "+L10n.text("Home and permissions"));
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        focused("›  "+L10n.text("Connections and guide"));
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        focused("▾  "+L10n.text("Connections and guide"));
        key(KeyEvent.KEYCODE_BACK);focused(checks);shot("back");
        key(KeyEvent.KEYCODE_BACK);focused(compatibility);
        open(direct);focused(system);
        key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_DOWN);
        focused(back);key(KeyEvent.KEYCODE_DPAD_CENTER);focused(direct);
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    @Override public void onStart(){
        context=getTargetContext();Bundle result=new Bundle();
        String original=VelaWorkspace.active(context),profile=null;
        SharedPreferences edition=VelaEdition.prefs(context),setup=context.getSharedPreferences("personalization",0);
        String oldMode=edition.getString("mode",null);Map<String,?> oldSetup=setup.getAll();
        Ui.init(context);String oldLanguage=L10n.choice();
        try{
            if(!TestEmulator.running(this))throw new AssertionError("Owned emulator required");
            if(VelaSessions.blocked(context))throw new AssertionError("Use an unlocked emulator");
            profile=VelaWorkspace.create(context,NAME);VelaWorkspace.select(context,profile);
            VelaReading.prefs(context).edit().putInt("text",2).commit();
            edition.edit().putString("mode","unified-lite".equals(args.getString("fixture"))?"lite":"full").commit();
            setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit();
            L10n.choose(context,"es");
            activity=startActivitySync(new Intent().setClassName(context,VelaEdition.home(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(activity::hasWindowFocus,"Home failed to open");
            openDiagnostics();
            diagnostics();
            result.putString("result","PASS compatibility and device reports with a TV remote");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            if(activity!=null)runOnMainSync(activity::finish);
            try{
                VelaWorkspace.select(context,original);
                if(profile!=null)VelaWorkspace.delete(context,profile);
            }catch(java.io.IOException failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
            edition.edit().putString("mode",oldMode).commit();
            SharedPreferences.Editor restore=setup.edit();
            for(String key:new String[]{"initialized","complete"}){
                if(oldSetup.containsKey(key))restore.putBoolean(key,(Boolean)oldSetup.get(key));else restore.remove(key);
            }
            restore.commit();L10n.choose(context,oldLanguage);
        }
        finish(result.containsKey("error")?1:-1,result);
    }
}
