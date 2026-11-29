package tv.vela.launcher;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

public final class AndroidReminderProfileTest extends Instrumentation {
    private static final String REMINDERS="vela-programmes", OTHER="vela-test-other";
    private Context context;
    private NotificationManager manager;

    @Override public void onCreate(Bundle args){super.onCreate(args);start();}

    private void expect(String channel,int count)throws Exception{
        long until=SystemClock.elapsedRealtime()+4000;
        int found;
        do{
            found=0;
            for(StatusBarNotification item:manager.getActiveNotifications())
                if(item.getTag()==null&&channel.equals(item.getNotification().getChannelId()))found++;
            if(found==count)return;
            Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()<until);
        throw new AssertionError(channel+": expected "+count+" active notifications, found "+found);
    }

    private void post(String title,int count){
        VelaShows.toggle(context,title);
        VelaShows.enabled(context,true);
        long now=System.currentTimeMillis()/1000;
        List<VelaShows.Airing> airings=new ArrayList<>();
        for(int i=0;i<count;i++)airings.add(new VelaShows.Airing(title,"TV "+i,now-10,now+300));
        VelaShows.replace(context,airings);
        new VelaReminderReceiver().onReceive(context,new Intent(context.getPackageName()+".PROGRAMME"));
    }

    private void longProgrammeTitles(){
        StringBuilder title=new StringBuilder();
        while(title.length()<170)title.append("Documentary ");
        String first=title+"North",second=title+"South";
        VelaShows.toggle(context,first+" T1 E1");
        if(!VelaShows.follows(context,first+" T1 E3")||VelaShows.follows(context,second))
            throw new AssertionError("Two long guide titles with the same prefix must remain distinct");
        long now=System.currentTimeMillis()/1000;
        VelaShows.replace(context,java.util.Arrays.asList(
                new VelaShows.Airing(first+" T1 E2","North",now+300,now+600),
                new VelaShows.Airing(second,"South",now+300,now+600)));
        if(VelaShows.cached(context).size()!=1)throw new AssertionError("Long followed title missing from the agenda");
        VelaShows.toggle(context,first+" T1 E3");
        if(!VelaShows.rules(context).isEmpty())throw new AssertionError("Long title cannot be unfollowed");
        if(!"A".equals(VelaWorkspace.clean("A🎬B",2))||!"A🎬".equals(VelaWorkspace.clean("A🎬B",3)))
            throw new AssertionError("Programme text cut a supplementary character in half");
    }

    @Override public void onStart(){
        Bundle result=new Bundle();
        context=getTargetContext();manager=context.getSystemService(NotificationManager.class);
        String original=VelaWorkspace.active(context),first=null,second=null;
        try{
            if(!TestEmulator.running(this)||!VelaShows.permitted(context))
                throw new AssertionError("Emulator with programme notifications enabled required");
            first=VelaWorkspace.create(context,"Alerts A "+SystemClock.uptimeMillis());
            second=VelaWorkspace.create(context,"Alerts B "+SystemClock.uptimeMillis());
            VelaWorkspace.select(context,first);
            longProgrammeTitles();
            manager.createNotificationChannel(new NotificationChannel(OTHER,"Other",NotificationManager.IMPORTANCE_LOW));
            manager.notify(1777,new Notification.Builder(context,OTHER).setContentTitle("Other").setSmallIcon(android.R.drawable.ic_dialog_info).build());
            expect(OTHER,1);
            post("First fixture",3);expect(REMINDERS,3);
            VelaShows.schedule(context);VelaWorkspace.select(context,first);expect(REMINDERS,3);
            VelaWorkspace.select(context,second);expect(REMINDERS,0);expect(OTHER,1);
            post("Second fixture",5);expect(REMINDERS,1);
            VelaShows.enabled(context,false);expect(REMINDERS,0);expect(OTHER,1);
            VelaWorkspace.select(context,first);expect(REMINDERS,0);
            if(!VelaShows.follows(context,"First fixture")||VelaShows.follows(context,"Second fixture"))
                throw new AssertionError("Changing profiles changed followed programmes");
            result.putString("result","PASS profile switch and opt-out clear individual and grouped alerts, retain unrelated notifications and preserve programme rules. Long titles match the correct episodes and retain complete Unicode characters.");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            try{
                manager.cancel(1777);manager.deleteNotificationChannel(OTHER);
                VelaWorkspace.select(context,original);
                if(first!=null)VelaWorkspace.delete(context,first);
                if(second!=null)VelaWorkspace.delete(context,second);
                VelaShows.schedule(context);
            }catch(Exception failure){result.putString("cleanup",failure.toString());}
        }
        finish(result.containsKey("error")||result.containsKey("cleanup")?1:-1,result);
    }
}
