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
import android.view.InputDevice;
import android.view.ViewConfiguration;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exercise list and broadcast return focus in both editions. */
public final class AndroidWatchLaterFlowTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;

    private static final String NAME="Lista de prueba";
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
    private void holdOk() {
        long down = SystemClock.uptimeMillis();
        sendKeySync(new KeyEvent(down,down,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0,0,
                -1,0,0,InputDevice.SOURCE_DPAD));
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+200);
        sendKeySync(new KeyEvent(down,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0,0,
                -1,0,0,InputDevice.SOURCE_DPAD));
        waitForIdleSync();
    }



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
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"watch-later-flow-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }

    private VelaShows.Airing airing(String title,long offset){
        long start=System.currentTimeMillis()/1000+offset;
        return new VelaShows.Airing(title,"Canal de prueba",start,start+1800);
    }
    private void watchLater()throws Exception{
        String first="Documental",middle="Cine",last="Concierto";
        for(VelaShows.Airing programme:new VelaShows.Airing[]{airing(last,3600),airing(middle,1800),airing(first,900)})
            VelaWatchlist.toggle(context,VelaWatchlist.airing(programme));
        runOnMainSync(()->((VelaHub.Owner)activity).tools(3));
        String list=L10n.text("Watch later"),remove=L10n.text("Remove from Watch later");
        open(list);focused(first);open(middle);focused(remove);shot("details");
        key(KeyEvent.KEYCODE_BACK);focused(middle);shot("return");
        open(middle);open(remove);focused(L10n.text("Save for later"));
        key(KeyEvent.KEYCODE_BACK);focused(last);
        check(VelaWatchlist.read(context).size()==2,"Removal from the details did not persist");
        open(last);
        key(KeyEvent.KEYCODE_BACK);focused(last);
        holdOk();
        focused(first);check(VelaWatchlist.read(context).size()==1,"Hold OK removed the wrong entry");
        holdOk();
        focused(L10n.text("Back"));
        check(VelaWatchlist.read(context).isEmpty(),"Last entry still saved");
        key(KeyEvent.KEYCODE_BACK);focused(list);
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
            watchLater();
            result.putString("result","PASS saved broadcast return, removal focus and empty-state navigation");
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
