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
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exercise profile management and PIN forms through the native panel in each edition. */
public final class AndroidProfileFormsTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;
    private String created;
    private static final String NAME="Perfil de pruebas", NEW_NAME="Habitación";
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
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"profile-forms-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }

    private static EditText field(View v,String hint){
        if(v instanceof EditText && hint.contentEquals(((EditText)v).getHint()))return (EditText)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                EditText child=field(group.getChildAt(i),hint);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private EditText field(String hint){
        EditText view=field(activity.getWindow().getDecorView(),L10n.text(hint));
        if(view==null)throw new AssertionError("Missing field "+hint);
        return view;
    }
    private void fill(String hint,String value){runOnMainSync(()->field(hint).setText(value));}
    private void openProfiles(){
        runOnMainSync(()->((VelaHub.Owner)activity).tools(4));
        await(()->find(L10n.text("Create profile"))!=null,"Profiles did not open");
    }
    private void profileForms()throws Exception{
        String create=L10n.text("Create profile"),remove=L10n.text("Delete this profile");
        String protect=L10n.text("Protect settings with a PIN"),save=L10n.text("Save PIN");
        String cancel=L10n.text("Cancel");
        TextView active=find(NAME+"  ✓");
        check(active!=null && active.isSelected() && (NAME+", "+L10n.text("Active profile")).contentEquals(active.getContentDescription()),"The active profile lacks an accessible label");
        fill("New profile name",NAME);open(create);
        await(()->find(L10n.text("That name is already in use."))!=null,"Duplicate name not reported");
        check(field("New profile name").hasFocus() && NAME.contentEquals(field("New profile name").getText()),"Cannot correct the existing name in place");
        fill("New profile name",NEW_NAME);open(create);
        for(Map.Entry<String,String> entry:VelaWorkspace.profiles(context).entrySet())
            if(NEW_NAME.equals(entry.getValue()))created=entry.getKey();
        check(created!=null,"The profile was not created");
        focused(NEW_NAME);
        check(NAME.equals(VelaWorkspace.profiles(context).get(VelaWorkspace.active(context))),"Creation switched the active profile");
        open(remove);shot("delete");focused(cancel);
        key(KeyEvent.KEYCODE_BACK);focused(remove);
        open(remove);key(KeyEvent.KEYCODE_DPAD_CENTER);focused(remove);
        check(VelaWorkspace.profiles(context).containsValue(NAME),"Cancelling deleted the profile");
        open(protect);fill("PIN · 4 to 8 digits","2468");fill("Repeat PIN","2460");open(save);
        shot("pin");
        check(field("Repeat PIN").hasFocus() && field("Repeat PIN").length()==0 && field("PIN · 4 to 8 digits").length()==4,"Mismatching confirmation lost the first PIN or the focus");
        check(!VelaSessions.configured(context),"Mismatching PIN was saved");
        key(KeyEvent.KEYCODE_BACK);focused(protect);
        open(protect);check(field("PIN · 4 to 8 digits").length()==0,"Back kept the PIN draft");
        fill("PIN · 4 to 8 digits","12");fill("Repeat PIN","12");open(save);
        check(field("PIN · 4 to 8 digits").hasFocus(),"Short PIN failed to focus the first field");
        fill("PIN · 4 to 8 digits","2468");fill("Repeat PIN","2468");open(save);
        String change=L10n.text("Change settings PIN"),unprotect=L10n.text("Remove settings PIN");
        focused(change);check(VelaSessions.configured(context),"Valid PIN did not persist");
        open(unprotect);focused(cancel);key(KeyEvent.KEYCODE_BACK);focused(unprotect);
        check(VelaSessions.configured(context),"Back removed PIN protection");
        open(unprotect);key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_CENTER);focused(protect);
        check(!VelaSessions.configured(context),"Confirmed PIN removal failed");
        open(remove);key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->!VelaWorkspace.profiles(context).containsValue(NAME),"Confirmed profile deletion failed");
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
            if(VelaSessions.configured(context) || VelaWorkspace.profiles(context).containsValue(NEW_NAME))throw new AssertionError("Use an emulator with free fixture names and no PIN");
            profile=VelaWorkspace.create(context,NAME);VelaWorkspace.select(context,profile);
            edition.edit().putString("mode","unified-lite".equals(args.getString("fixture"))?"lite":"full").commit();
            setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit();
            L10n.choose(context,"es");
            activity=startActivitySync(new Intent().setClassName(context,VelaEdition.home(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(activity::hasWindowFocus,"Home failed to open");
            openProfiles();
            profileForms();
            result.putString("result","PASS native profile creation, correction, cancel, deletion and PIN forms with a TV remote");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            if(activity!=null)runOnMainSync(activity::finish);
            try{
                VelaWorkspace.select(context,original);
                if(profile!=null){
                    if(VelaSessions.configured(context))VelaSessions.removePin(context);
                    if(VelaWorkspace.profiles(context).containsKey(profile))VelaWorkspace.delete(context,profile);
                    if(created!=null)VelaWorkspace.delete(context,created);
                }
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
