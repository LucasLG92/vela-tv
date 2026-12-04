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

/** Exercise remote shortcut navigation and reset through the native settings panel. */
public final class AndroidRemoteFlowTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;

    private static final String NAME="Mando de prueba";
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
        try{
            java.lang.reflect.Field hub=activity.getClass().getDeclaredField("hub");
            hub.setAccessible(true);
            Object panel=hub.get(activity);
            if(panel==null)return null;
            java.lang.reflect.Field options=VelaHub.class.getDeclaredField("options");
            options.setAccessible(true);
            ((View)options.get(panel)).findViewsWithText(views,title,View.FIND_VIEWS_WITH_TEXT);
        }catch(ReflectiveOperationException error){throw new AssertionError(error);}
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
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"remote-flow-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }

    private void remoteFlow()throws Exception{
        int red=KeyEvent.KEYCODE_PROG_RED,green=KeyEvent.KEYCODE_PROG_GREEN;
        VelaRemote.set(context,red,0,0,"apps");
        VelaRemote.set(context,red,0,1,"profiles");
        VelaRemote.set(context,green,0,0,"inputs");
        runOnMainSync(()->((VelaHub.Owner)activity).tools(VelaHub.REMOTE));
        String reset=L10n.text("Reset shortcuts"),cancel=L10n.text("Cancel");
        String redName=VelaRemote.button(red,0),greenName=VelaRemote.button(green,0);
        String longPress=VelaRemote.gesture(1),shortPress=VelaRemote.gesture(0);
        open(reset);shot("reset");focused(cancel);
        key(KeyEvent.KEYCODE_DPAD_CENTER);focused(reset);
        check(VelaRemote.read(context).size()==3,"Cancel cleared shortcuts");
        open(reset);key(KeyEvent.KEYCODE_BACK);focused(reset);
        open(redName);open(longPress);shot("action");focused(VelaRemote.label(context,"profiles"));
        check(find(VelaRemote.label(context,"profiles")).isSelected(),"Current action was not marked selected");
        key(KeyEvent.KEYCODE_BACK);focused(longPress);
        open(longPress);open(VelaRemote.label(context,"home"));focused(longPress);
        check(VelaRemote.find(VelaRemote.read(context),red,0,1).action.equals("home"),"Long press was not saved");
        open(shortPress);focused(VelaRemote.label(context,"apps"));
        open(L10n.text("Open an app"));key(KeyEvent.KEYCODE_BACK);focused(L10n.text("Open an app"));
        key(KeyEvent.KEYCODE_BACK);focused(shortPress);
        key(KeyEvent.KEYCODE_BACK);focused(redName);
        open(greenName);open(L10n.text("Remove this button"));focused(reset);
        check(VelaRemote.read(context).size()==2,"Removing one button changed another binding");
        open(reset);key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_CENTER);
        focused(L10n.text("Add a button"));check(VelaRemote.read(context).isEmpty(),"Confirmed reset did not clear the shortcuts");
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
            remoteFlow();
            result.putString("result","PASS shortcut focus, cancel and confirm reset, action selection and per-button removal");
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
