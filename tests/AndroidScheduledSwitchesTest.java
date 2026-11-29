package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Drive the shared Programmes page with real D-pad events and no provider listings. */
public final class AndroidScheduledSwitchesTest extends Instrumentation {
    private Context context;
    private Activity activity;
    private boolean unifiedLite;

    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        unifiedLite="unified-lite".equals(args.getString("fixture"));
        start();
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static TextView label(View view,String value){
        if(view instanceof TextView&&((TextView)view).getText().toString().equals(value)&&view.isShown())return (TextView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=label(group.getChildAt(i),value);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void press(int key){sendKeyDownUpSync(key);waitForIdleSync();}
    private String focused(){
        View focus=activity.getCurrentFocus();
        return focus instanceof TextView?((TextView)focus).getText().toString():"";
    }
    private String row(VelaAutoTune.Plan plan){
        String time=new SimpleDateFormat("EEE d · HH:mm",Ui.locale()).format(new Date(plan.start*1000));
        return plan.title+"\n"+plan.channel+" · "+time+" · "+L10n.text("Cancel switch");
    }
    private void openList(){
        runOnMainSync(()->((VelaHub.Owner)activity).tools(3));
        waitForIdleSync();
        TextView watch=label(activity.getWindow().getDecorView(),L10n.text("Watch later")+"\n"+
                L10n.text(VelaEdition.lite(context)?"Your saved broadcasts":"Your saved films, episodes and broadcasts"));
        check(watch!=null,"Programmes page is missing");
        runOnMainSync(watch::requestFocus);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        check(focused().equals(L10n.text("Scheduled channel switches")),"Scheduled switches are unreachable from Programmes");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        context=getTargetContext();
        String original=VelaWorkspace.active(context),mode=VelaEdition.mode(context),mine=null,other=null;
        try{
            check(TestEmulator.running(this),"Owned emulator required");
            String edition=unifiedLite||!VelaEdition.fullAvailable()?"lite":"full";
            if(VelaEdition.unified(context)&&!mode.equals(edition))VelaEdition.select(context,edition);
            long now=System.currentTimeMillis()/1000;
            other=VelaWorkspace.create(context,"Other switches");
            VelaWorkspace.select(context,other);
            VelaAutoTune.Plan privatePlan=new VelaAutoTune.Plan("antenna","gone","Example TV","Another profile",now+600,now+780);
            VelaAutoTune.toggle(context,privatePlan,now);
            mine=VelaWorkspace.create(context,"My switches");
            VelaWorkspace.select(context,mine);
            VelaWorkspace.prefs(context,VelaEdition.lite(context)?"lite_updates":"updates").edit().putBoolean("automatic",false).commit();
            VelaAutoTune.Plan first=new VelaAutoTune.Plan("antenna","gone","Example TV","Missing listing",now+600,now+1200);
            VelaAutoTune.Plan otherChannel=new VelaAutoTune.Plan("antenna","other","Second TV","Regional news",now+780,now+1200);
            VelaAutoTune.Plan repeat=new VelaAutoTune.Plan("antenna","gone","Example TV","Missing listing",now+3600,now+3780);
            VelaAutoTune.toggle(context,first,now);
            VelaAutoTune.toggle(context,otherChannel,now);
            VelaAutoTune.toggle(context,repeat,now);
            activity=startActivitySync(new Intent().setClassName(context.getPackageName(),VelaEdition.home(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            long until=SystemClock.elapsedRealtime()+10000;
            while(!activity.hasWindowFocus()&&SystemClock.elapsedRealtime()<until)Thread.sleep(50);
            check(activity.hasWindowFocus(),"Home did not gain focus");
            openList();
            View root=activity.getWindow().getDecorView();
            check(row(first).equals(focused()),"First pending switch did not gain focus");
            check(label(root,row(repeat))!=null&&label(root,row(privatePlan))==null,"Repeat or profile isolation is incorrect");
            // Keep the selected programme's end while its start moves past the second channel.
            List<VelaAutoTune.Plan> stored=VelaAutoTune.plans(context);
            JSONObject corrected=stored.get(0).json().put("start",now+960);
            JSONArray updated=new JSONArray().put(corrected).put(stored.get(1).json()).put(stored.get(2).json());
            check(VelaWorkspace.prefs(context,VelaAutoTune.NAMESPACE).edit().putString("plans",updated.toString()).commit(),"Could not store corrected fixture");
            waitForIdleSync();
            VelaAutoTune.Plan moved=VelaAutoTune.plans(context).get(1);
            check(moved.title.equals(first.title)&&moved.start==now+960&&label(root,row(first))==null,"Corrected order did not appear");
            check(row(moved).equals(focused()),"A correction across another channel moved focus off the selected airing");
            press(KeyEvent.KEYCODE_DPAD_CENTER);
            List<VelaAutoTune.Plan> remaining=VelaAutoTune.plans(context);
            check(remaining.size()==2&&remaining.get(0).sameChoice(otherChannel)&&remaining.get(1).sameChoice(repeat),
                    "Cancelling after the reorder removed another channel or the repeat");
            check(row(repeat).equals(focused()),"Focus did not move to the following switch");
            press(KeyEvent.KEYCODE_DPAD_UP);
            check(row(otherChannel).equals(focused()),"The other channel cannot be selected independently");
            press(KeyEvent.KEYCODE_DPAD_CENTER);
            check(row(repeat).equals(focused()),"Focus did not return to the remaining switch");
            press(KeyEvent.KEYCODE_DPAD_CENTER);
            check(VelaAutoTune.plans(context).isEmpty()&&label(root,L10n.text("No pending channel switches."))!=null,"Empty state is missing");
            check(focused().equals(L10n.text("Back")),"Focus escaped the empty list");
            press(KeyEvent.KEYCODE_BACK);
            check(focused().equals(L10n.text("Scheduled channel switches")),"Back did not restore the Programmes entry");
            runOnMainSync(activity::finish);waitForIdleSync();activity=null;
            VelaWorkspace.select(context,other);
            check(VelaAutoTune.plans(context).size()==1&&VelaAutoTune.plans(context).get(0).title.equals(privatePlan.title),"Another profile's plan was changed");
            result.putString("result","PASS Programmes remote navigation, corrected and missing listings, distinct repeat, current-profile cancellation and focus restoration.");
        }catch(Throwable error){
            result.putString("error",android.util.Log.getStackTraceString(error));
        }finally{
            try{
                if(activity!=null)runOnMainSync(activity::finish);
                if(other!=null||mine!=null)VelaWorkspace.select(context,original);
                if(mine!=null)VelaWorkspace.delete(context,mine);
                if(other!=null)VelaWorkspace.delete(context,other);
                if(VelaEdition.unified(context)&&!mode.isEmpty())VelaEdition.select(context,mode);
            }catch(Exception cleanup){result.putString("cleanup",cleanup.toString());}
        }
        finish(result.containsKey("error")?1:-1,result);
    }
}
