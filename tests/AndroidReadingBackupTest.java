package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exercise Reading and Backups through the native settings panel in each edition. */
public final class AndroidReadingBackupTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;
    private static final String NAME="Salón de prueba";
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
        try(FileOutputStream file=new FileOutputStream(new File(context.getExternalFilesDir(null),"reading-backup-"+step+".png"))){
            b.compress(Bitmap.CompressFormat.PNG,100,file);
        }finally{b.recycle();}
    }
    private void readingAndBackups()throws Exception{
        String density=L10n.text("Guide density"),margin=L10n.text("Screen margins"),size=L10n.text("Text size");
        String contrast=L10n.text("Higher text contrast");
        open(density);await(()->find(density).getText().toString().contains(L10n.text("Comfortable")),"Density not refreshed");
        shot("density");focused(density);
        float before=headingSize();
        open(size);await(()->find(size).getText().toString().contains("115"),"Text size not refreshed");
        focused(size);check(headingSize()>before,"The heading kept its original text size");
        int left=categoryLeft();
        open(margin);await(()->find(margin).getText().toString().contains("1,5"),"Margin not refreshed");
        focused(margin);await(()->categoryLeft()>left,"The new margin was not visible in Reading");
        open(contrast);await(()->VelaReading.prefs(context).getBoolean("contrast",false),"Contrast not saved");
        focused(contrast);shot("reading");
        key(KeyEvent.KEYCODE_DPAD_LEFT);key(KeyEvent.KEYCODE_DPAD_UP);
        String save=L10n.text("Save a backup on this TV"),restore=L10n.text("Restore this TV's backup");
        await(()->find(save)!=null,"Backups page missing");
        open(save);await(()->find(restore)!=null,"Missing saved backup");
        String[] localDetails=find(restore).getText().toString().split("\n",2);
        check(localDetails.length==2 && !localDetails[1].isEmpty(),"Missing local backup date");
        shot("backups");
        open(restore);await(()->find(L10n.text("Cancel"))!=null,"Missing preview");shot("preview");
        check(find(String.format(L10n.locale(),L10n.text("Destination profile: %s"),NAME))!=null,"Missing destination profile");
        File localCopy=new File(context.getFilesDir(),"vela-settings-"+VelaWorkspace.active(context)+".json");
        try(FileInputStream in=new FileInputStream(localCopy)){
            long created=VelaWorkspace.read(in).getLong("created");
            String skeleton=android.text.format.DateFormat.is24HourFormat(context)?"yMMMdHm":"yMMMdhm";
            String pattern=android.text.format.DateFormat.getBestDateTimePattern(L10n.locale(),skeleton);
            String date=new java.text.SimpleDateFormat(pattern,L10n.locale()).format(new java.util.Date(created));
            check(find(String.format(L10n.locale(),L10n.text("Saved %s"),date))!=null,"Missing creation date in the preview");
        }
        focused(L10n.text("Cancel"));
        key(KeyEvent.KEYCODE_BACK);focused(restore);
        open(restore);open(L10n.text("Cancel"));focused(restore);
        check(VelaReading.choice(context,"density",2)==1,"Cancelling changed reading preferences");
        VelaReading.prefs(context).edit().putInt("density",2).commit();
        open(restore);open(L10n.text("Restore in this profile"));
        await(()->find(L10n.text("Settings restored. Close this panel to apply them."))!=null,"Restore did not complete");
        focused(restore);
        check(VelaReading.choice(context,"density",2)==1,"Restore did not apply the saved density");
        String undo=L10n.text("Undo last restore or reading change");
        open(undo);await(()->find(L10n.text("Previous settings recovered."))!=null,"Undo did not complete");
        focused(undo);check(VelaReading.choice(context,"density",2)==2,"Undo lost the previous density");
        if(Build.VERSION.SDK_INT>=29)reviewOlderImport(localDetails[1]);
    }
    private int categoryLeft(){
        int[] location=new int[2];
        find(L10n.text("Reading")).getLocationOnScreen(location);return location[0];
    }
    private void reviewOlderImport(String localDate)throws Exception{
        ContentValues meta=new ContentValues();
        meta.put("_display_name","vela-reading-test-"+System.nanoTime()+".json");
        meta.put("mime_type","application/json");
        Uri file=context.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,meta);
        check(file!=null,"Could not create fixture document");
        try{
            JSONObject copy=VelaWorkspace.snapshot(context);copy.remove("created");
            try(OutputStream out=context.getContentResolver().openOutputStream(file,"wt")){VelaWorkspace.write(copy,out);}
            java.lang.reflect.Field field=activity.getClass().getDeclaredField("hub");field.setAccessible(true);
            VelaHub hub=(VelaHub)field.get(activity);
            runOnMainSync(()->hub.result(VelaHub.IMPORT,Activity.RESULT_OK,new Intent().setData(file)));
            focused(L10n.text("Cancel"));check(find(localDate)==null,"An undated file showed the local backup date");
            key(KeyEvent.KEYCODE_BACK);focused(L10n.text("Import from a file"));
        }finally{context.getContentResolver().delete(file,null,null);}
    }
    private float headingSize(){
        TextView title=find(L10n.text("Reading"));
        // The category and page title share a label. Read the larger of the two.
        ArrayList<View> matches=new ArrayList<>();activity.getWindow().getDecorView().findViewsWithText(matches,L10n.text("Reading"),View.FIND_VIEWS_WITH_TEXT);
        float size=title.getTextSize();
        for(View v:matches)if(v instanceof TextView && ((TextView)v).getText().toString().equals(L10n.text("Reading")))
            size=Math.max(size,((TextView)v).getTextSize());
        return size;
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
            profile=VelaWorkspace.create(context,NAME);VelaWorkspace.select(context,profile);
            edition.edit().putString("mode","unified-lite".equals(args.getString("fixture"))?"lite":"full").commit();
            setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit();
            L10n.choose(context,"es");
            activity=startActivitySync(new Intent().setClassName(context,VelaEdition.home(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(activity::hasWindowFocus,"Home failed to open");
            runOnMainSync(()->((VelaHub.Owner)activity).tools(2));
            readingAndBackups();
            result.putString("result","PASS reading options and backup review, cancellation, restore and recovery with a TV remote");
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
