package tv.vela.launcher;

import android.os.*;
import java.util.*;
import java.util.function.LongSupplier;

/** One delayed callback owned by the current player. Never wakes a sleeping TV or survives playback. */
final class VelaSleepTimer implements AutoCloseable {
    private static final long MAX_DELAY=12*3600_000L;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LongSupplier wallTime;
    private final Runnable finish;
    private long deadline;
    private boolean choosing;
    private String channel="";
    private LiveTvData.Programme current,followed;

    VelaSleepTimer(Runnable action){this(action,System::currentTimeMillis);}
    VelaSleepTimer(Runnable action,LongSupplier wallTime){
        this.wallTime=wallTime;
        finish=()->{deadline=0;followed=null;action.run();};
    }
    void after(long millis){
        if(millis<=0)return;
        choosing=false;
        followed=null;
        arm(Math.min(MAX_DELAY,millis));
    }
    private void arm(long delay){
        main.removeCallbacks(finish);
        deadline=SystemClock.elapsedRealtime()+delay;
        main.postDelayed(finish,delay);
    }
    private long programmeDelay(long endSeconds){
        long now=wallTime.getAsLong();
        if(endSeconds<=now/1000 || endSeconds>(now+MAX_DELAY)/1000)return 0;
        return endSeconds*1000-now;
    }
    private static boolean sameAiring(LiveTvData.Programme a,LiveTvData.Programme b){
        return a==b||a!=null&&b!=null&&a.start==b.start&&Objects.equals(a.title,b.title);
    }
    boolean updateProgramme(String channelId,LiveTvData.Programme on){
        boolean sameChannel=channel.equals(channelId);
        boolean changed=!sameChannel||!sameAiring(current,on)||on!=null&&current.end!=on.end;
        // An empty guide on the same channel can recover. Leaving the airing freezes the chosen deadline.
        if(!sameChannel||(on!=null&&!sameAiring(followed,on)))followed=null;
        if(followed!=null&&on!=null&&followed.end!=on.end){
            long delay=programmeDelay(on.end);
            if(delay>0){arm(delay);followed=on;}
        }
        channel=channelId;
        current=on;
        return changed;
    }
    private void chooseProgramme(String chosenChannel,LiveTvData.Programme chosen){
        if(!channel.equals(chosenChannel)||!sameAiring(chosen,current))return;
        long delay=programmeDelay(current.end);
        if(delay>0){after(delay);followed=current;}
    }
    long remaining(){return Math.max(0,deadline-SystemClock.elapsedRealtime());}
    private VelaPlaybackPanel.Item status(){
        long left=remaining();
        String title=L10n.text("Sleep timer");
        Runnable toggle=()->choosing=!choosing;
        if(left==0)return new VelaPlaybackPanel.Item(title,L10n.text("Off · Vela playback only"),toggle);
        long minutes=(left+59_999)/60_000;
        long refreshAt=SystemClock.uptimeMillis()+left-(minutes-1)*60_000;
        return new VelaPlaybackPanel.Item(title,String.format(Ui.locale(),L10n.text("Stops playback in %d min"),minutes),
                toggle,refreshAt,this::status);
    }
    void items(List<VelaPlaybackPanel.Item> items){
        items.add(status());
        if(!choosing)return;
        for(int n:new int[]{30,60})items.add(new VelaPlaybackPanel.Item(String.format(Ui.locale(),L10n.text("Stop in %d min"),n),"",()->after(n*60_000L)));
        if(current!=null&&programmeDelay(current.end)>0){
            String chosenChannel=channel;
            LiveTvData.Programme chosen=current;
            items.add(new VelaPlaybackPanel.Item(L10n.text("At the end of this programme"),L10n.text("Uses the current guide's end time"),()->chooseProgramme(chosenChannel,chosen)));
        }
        if(remaining()>0)items.add(new VelaPlaybackPanel.Item(L10n.text("Cancel sleep timer"),"",this::close));
    }
    @Override public void close(){main.removeCallbacks(finish);deadline=0;choosing=false;followed=null;}
}
