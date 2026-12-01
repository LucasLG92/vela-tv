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
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Follow a real folder through the shared Home design panel in both editions. */
public final class AndroidFolderNavigationTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;
    private static final String NAME="Salón";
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
    private View find(String title){
        ArrayList<View> views=new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(views,title,View.FIND_VIEWS_WITH_TEXT);
        for(View v:views)if(v instanceof TextView && v.isShown() &&
                ((TextView)v).getText().toString().split("\\n",2)[0].equals(title))return v;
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
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"folders-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }
    @Override public void onStart(){
        context=getTargetContext();Bundle result=new Bundle();
        String original=VelaWorkspace.active(context),profile=null;
        SharedPreferences edition=VelaEdition.prefs(context),setup=context.getSharedPreferences("personalization",0);
        String oldMode=edition.getString("mode",null);Map<String,?> oldSetup=setup.getAll();
        Ui.init(context);String oldLanguage=L10n.choice();
        try{
            if(!TestEmulator.running(this))throw new AssertionError("Owned emulator required");
            profile=VelaWorkspace.create(context,"Folder navigation test");VelaWorkspace.select(context,profile);
            edition.edit().putString("mode","unified-lite".equals(args.getString("fixture"))?"lite":"full").commit();
            setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit();
            L10n.choose(context,"es");
            activity=startActivitySync(new Intent().setClassName(context,VelaEdition.home(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(activity::hasWindowFocus,"Home failed to open");
            runOnMainSync(()->((VelaHub.Owner)activity).tools(6));
            String folder="▦  "+NAME,choose=L10n.text("Choose apps"),remove=L10n.text("Delete folder");
            String create=L10n.text("Create folder");
            await(()->find(create)!=null,"Missing folder editor");
            runOnMainSync(()->{
                for(View view:activity.getWindow().getDecorView().getFocusables(View.FOCUS_FORWARD)){
                    if(view instanceof EditText && view.isShown()){((EditText)view).setText(NAME);return;}
                }
                throw new AssertionError("Missing folder name field");
            });
            open(create);focused(choose);shot("empty");
            open(choose);
            String back=L10n.text("Back to folder");
            await(()->find(back)!=null && find(L10n.text("Choose this folder's apps. Changes are saved when you press OK."))!=null,"No apps picker");
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            String app=((TextView)activity.getCurrentFocus()).getText().toString();
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->find("✓  "+app)!=null,"Missing selection");
            shot("choice");
            focused("✓  "+app);
            await(()->{
                AccessibilityNodeInfo info=activity.getCurrentFocus().createAccessibilityNodeInfo();
                try{return info.isCheckable() && info.isChecked() && app.contentEquals(info.getText());}
                finally{info.recycle();}
            },"Missing native checked state");
            key(KeyEvent.KEYCODE_BACK);focused(choose);
            open(remove);focused(L10n.text("Cancel"));shot("cancel");
            key(KeyEvent.KEYCODE_BACK);focused(remove);
            key(KeyEvent.KEYCODE_BACK);focused(folder);
            open(folder);open(choose);open("✓  "+app);focused(app);
            key(KeyEvent.KEYCODE_BACK);focused(choose);
            await(()->find(L10n.text("This folder is empty. Choose apps to add your first shortcut."))!=null,"Missing empty folder guidance");
            if(VelaLayout.folders(context).getJSONObject(0).getJSONArray("apps").length()!=0)
                throw new AssertionError("Removing the shortcut changed the wrong folder");
            result.putString("result","PASS empty folder, add/remove with persistent focus, physical Back through both levels and safe cancellation");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            if(activity!=null)runOnMainSync(activity::finish);
            try{VelaWorkspace.select(context,original);if(profile!=null)VelaWorkspace.delete(context,profile);}
            catch(java.io.IOException failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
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
