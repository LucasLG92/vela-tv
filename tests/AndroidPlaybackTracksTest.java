package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exercises both players' actual Menu/OK/directional/Back handling with a fixture tuner. */
public final class AndroidPlaybackTracksTest extends Instrumentation {
    private static final String PREFIX="Español · Comentarios de ";
    private static final String[] NAMES={"Inglés","Alemán","Francés","Italiano",PREFIX+"producción",PREFIX+"dirección",PREFIX+"fotografía"};
    private Activity activity;
    private LiveTvPlayer full;
    private LiteAntennaPlayer lite;
    private TrackTuner tuner;
    private View player;
    private boolean liteMode,capture;

    private static final class TrackTuner extends TvView {
        final List<TvTrackInfo> tracks=new ArrayList<>();
        String selected="5";
        long target=-1;
        int pauses,resumes;
        @Override public void timeShiftPause(){pauses++;}
        @Override public void timeShiftResume(){resumes++;}
        @Override public void timeShiftSeekTo(long when){target=when;}
        TrackTuner(Context c){
            super(c);
            for(int i=0;i<NAMES.length;i++)tracks.add(new TvTrackInfo.Builder(TvTrackInfo.TYPE_SUBTITLE,Integer.toString(i))
                    .setDescription(NAMES[i]).build());
        }
        @Override public List<TvTrackInfo> getTracks(int type){return type==TvTrackInfo.TYPE_SUBTITLE?tracks:Collections.emptyList();}
        @Override public String getSelectedTrack(int type){return type==TvTrackInfo.TYPE_SUBTITLE?selected:null;}
        @Override public void selectTrack(int type,String id){selected=id;}
        @Override public void setCaptionEnabled(boolean enabled){}
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        liteMode="unified-lite".equals(args.getString("fixture"));
        capture="true".equals(args.getString("capturePanel"));
        start();
    }
    private void mount(){
        LiveTvData.Channel channel=new LiveTvData.Channel(91802,"fixture/input","41","Canal de prueba",false,true,false);
        tuner=new TrackTuner(activity);
        if(liteMode){
            lite=new LiteAntennaPlayer(activity,new LiteAntennaData(activity),channel,Collections.singletonList(channel),
                    new LiteAntennaPlayer.Host(){public void exit(){}public void nativeTv(LiveTvData.Channel ch){}});
            // Supply tracks in place of the system tuner; the rest of the player handles real KeyEvents.
            try{
                Field television=LiteAntennaPlayer.class.getDeclaredField("television");
                television.setAccessible(true);television.set(lite,tuner);
            }catch(ReflectiveOperationException error){throw new AssertionError(error);}
            player=lite;
        }else{
            full=new LiveTvPlayer(activity,new LiveTvPlayer.Actions(){
                public void back(){}public void zap(int direction){}public void channels(int page){}public void choose(LiveTvData.Channel ch){}
            });
            full.select(channel);full.tuner=tuner;player=full;
        }
        activity.setContentView(player);player.requestFocus();
    }
    private Field member(String name)throws ReflectiveOperationException{
        Field field=player.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private boolean media(int code){
        KeyEvent press=new KeyEvent(KeyEvent.ACTION_DOWN,code);
        return liteMode?lite.remote(press):full.key(press);
    }
    @SuppressWarnings("unchecked")
    private void rapidAntennaChanges()throws ReflectiveOperationException{
        LiveTvData.Channel second=new LiveTvData.Channel(91803,"fixture/input","42","Second",false,true,false);
        LiveTvData.Channel third=new LiveTvData.Channel(91804,"fixture/input","43","Third",false,true,false);
        android.os.Handler handler=(android.os.Handler)member("main").get(player);
        Runnable finish=(Runnable)member("finishZap").get(player);
        member("channelPressAt").setLong(player,SystemClock.elapsedRealtime());
        if(liteMode){
            List<LiveTvData.Channel> list=(List<LiveTvData.Channel>)member("channels").get(player);
            list.add(second);list.add(third);
            media(KeyEvent.KEYCODE_CHANNEL_UP);
            media(KeyEvent.KEYCODE_CHANNEL_UP);
            check(member("pendingChannel").get(player)==third,"Lost intermediate antenna steps");
            check(member("channel").get(player)!=second,"Intermediate channel was started");
        }else{
            full.select(second);full.select(third);
            check(full.tuner==null&&full.selected==third,"Intermediate tuner started or wrong channel selected");
        }
        if(android.os.Build.VERSION.SDK_INT>=29)check(handler.hasCallbacks(finish),"Final tune not scheduled");
        handler.removeCallbacks(finish);
        if(!liteMode){
            View notice=(View)member("message").get(player);
            notice.setVisibility(View.VISIBLE);
            Object logos=member("artwork").get(player);
            Field bindings=logos.getClass().getDeclaredField("bindings");bindings.setAccessible(true);
            Field plan=member("signals");
            // Metadata only: these synthetic selections never open the network or a decoder.
            for(int i=0;i<8;i++){
                member("channelPressAt").setLong(player,SystemClock.elapsedRealtime());
                full.select(new LiveTvData.Channel("skip"+i,"Channel "+i,"Test","",Collections.emptyList()));
                check(plan.get(player)==null,"Intermediate channel built a signal plan");
                check(((java.util.Map<?,?>)bindings.get(logos)).isEmpty(),"Intermediate channel started a logo lookup");
                check(notice.getVisibility()!=View.VISIBLE,"Old signal warning covered a new channel");
            }
            handler.removeCallbacks(finish);finish.run();
            check(full.selected.id.equals("skip7")&&plan.get(player)!=null,"Final channel preparation missing");
            check(((java.util.Map<?,?>)bindings.get(logos)).containsKey(member("channelLogo").get(player)),
                    "Final channel logo not requested");
        }
    }
    @SuppressWarnings("unchecked")
    private void logoMemory()throws ReflectiveOperationException{
        media(KeyEvent.KEYCODE_DPAD_RIGHT);
        Object logos=member(liteMode?"logos":"artwork").get(player);
        Field f=logos.getClass().getDeclaredField("cache");f.setAccessible(true);
        android.util.LruCache<String,android.graphics.Bitmap> cache=(android.util.LruCache<String,android.graphics.Bitmap>)f.get(logos);
        int unit=liteMode?1024:1;
        check(cache.maxSize()==(liteMode?512:768)*unit,"List cache unavailable");
        for(int i=0;i<12;i++)cache.put("fixture"+i,android.graphics.Bitmap.createBitmap(128,128,android.graphics.Bitmap.Config.ARGB_8888));
        int open=cache.size()/unit;
        if(liteMode)lite.remote(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));
        else media(KeyEvent.KEYCODE_BACK);
        check(open>=512&&cache.maxSize()==96*unit&&cache.size()<=96*unit,"Closed list retained logos");
        if(liteMode)lite.trimMemory();else full.trimMemory();
        check(cache.size()==0,"Unused logos survived memory pressure");
    }
    private void guideTiming(){
        LiveTvData.Programme now=new LiveTvData.Programme(300,326,"First");
        LiveTvData.Programme next=new LiveTvData.Programme(326,380,"Second");
        check(VelaPlayerUi.boundaryDelay(310_450,now,next)==15550,"Programme title would change late");
        check(VelaPlayerUi.boundaryDelay(310_450,null,next)==15550,"Gap to upcoming title lost");
        check(VelaPlayerUi.boundaryDelay(326_000,next,null)==34000,"Minute tick drift after boundary");
        check(LiteAntennaPlayer.reusable(299999,now,next,325)
                &&!LiteAntennaPlayer.reusable(300000,now,next,325)
                &&!LiteAntennaPlayer.reusable(0,now,next,326)
                &&!LiteAntennaPlayer.reusable(0,now,null,325),"Stale or incomplete antenna pair reused");
    }
    private void tunerRecovery(){
        guideTiming();
        // Inject a timeout without asking the host device to open a real broadcast.
        try{
            if(!liteMode)full.active=true;
            Field blocked=member(liteMode?"blocked":"tunerBlocked");
            Field failed=member(liteMode?"failed":"weakSignal");
            Field retried=member(liteMode?"retried":"tunerRetried");
            Runnable timeout=(Runnable)member("timeout").get(player);
            Runnable retry=(Runnable)member(liteMode?"retryTuner":"retry").get(player);
            android.os.Handler handler=(android.os.Handler)member("main").get(player);
            handler.removeCallbacks(timeout);handler.removeCallbacks(retry);
            retried.setBoolean(player,false);failed.setBoolean(player,false);
            TvView.TvInputCallback callback=liteMode?(TvView.TvInputCallback)member("tunerEvents").get(player):full.tunerEvents(tuner);
            View message=(View)member("message").get(player);
            Runnable warning=(Runnable)member("reception").get(player);
            callback.onVideoAvailable("test");
            callback.onTimeShiftStatusChanged("test",android.media.tv.TvInputManager.TIME_SHIFT_STATUS_AVAILABLE);
            check(media(KeyEvent.KEYCODE_MEDIA_PAUSE)&&media(KeyEvent.KEYCODE_MEDIA_PAUSE)&&tuner.pauses==1,"Pause toggled playback");
            check(media(KeyEvent.KEYCODE_MEDIA_PLAY)&&media(KeyEvent.KEYCODE_MEDIA_PLAY)&&tuner.resumes==1,"Play toggled playback");
            check(media(KeyEvent.KEYCODE_MEDIA_REWIND)&&tuner.target==-1,"Rewound to the epoch before receiving tuner positions");
            member(liteMode?"shiftStart":"timeShiftStart").setLong(player,100000);
            member(liteMode?"shiftCurrent":"timeShiftCurrent").setLong(player,112000);
            check(media(KeyEvent.KEYCODE_MEDIA_REWIND)&&tuner.target==100000,"Rewind before tuner buffer start");
            member(liteMode?"shiftCurrent":"timeShiftCurrent").setLong(player,150000);
            check(media(KeyEvent.KEYCODE_MEDIA_REWIND)&&tuner.target==120000,"Incorrect rewind interval");
            long now=System.currentTimeMillis();
            check(media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)&&tuner.target>=now&&tuner.resumes==2,"Live edge did not resume");
            callback.onTimeShiftStatusChanged("test",android.media.tv.TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED);
            check(!media(KeyEvent.KEYCODE_MEDIA_PAUSE)&&tuner.pauses==1,"Unavailable pause still sent to tuner");
            callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL);
            callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL);
            check(message.getVisibility()!=View.VISIBLE,"Brief signal drop flashed a warning");
            if(android.os.Build.VERSION.SDK_INT>=29)check(handler.hasCallbacks(warning)&&!handler.hasCallbacks(timeout),"Wrong weak-signal deadline");
            callback.onVideoAvailable("test");
            if(android.os.Build.VERSION.SDK_INT>=29)check(!handler.hasCallbacks(warning),"Late warning after recovery");
            callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL);
            handler.removeCallbacks(warning);
            warning.run();
            check(message.getVisibility()==View.VISIBLE,"Sustained signal loss needs a warning");
            callback.onVideoAvailable("test");
            check(message.getVisibility()!=View.VISIBLE,"Signal warning remained after reception returned");
            if(liteMode){
                callback.onVideoAvailable("test");
                callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL);
                check(failed.getBoolean(player),"Weak reception needs a warning");
                callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING);
                check(!failed.getBoolean(player),"Tuner could not recover after the weak signal cleared");
                if(android.os.Build.VERSION.SDK_INT>=29)check(handler.hasCallbacks(timeout),"Weak-to-tuning transition lost watchdog");
                callback.onContentBlocked("test",null);
                callback.onVideoUnavailable("test",android.media.tv.TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY);
                check(blocked.getBoolean(player)&&!member("ready").getBoolean(player),"Radio hid a parental block");
                if(android.os.Build.VERSION.SDK_INT>=29)check(!handler.hasCallbacks(timeout),"Parental block left timeout running");
                callback.onContentAllowed("test");
                if(android.os.Build.VERSION.SDK_INT>=29)check(handler.hasCallbacks(timeout),"Unblocking lost timeout");
                callback.onConnectionFailed("test");
                callback.onDisconnected("test");
                check(!failed.getBoolean(player),"Duplicate callback exhausted pending retune");
                callback.onVideoAvailable("test");
                if(android.os.Build.VERSION.SDK_INT>=29)check(!handler.hasCallbacks(retry)&&!handler.hasCallbacks(timeout),"Recovered tuner still scheduled to restart");
                ((Runnable)member("stableTuner").get(player)).run();
                check(!retried.getBoolean(player),"Stable tuner could not recover from a later outage");
            }
            blocked.setBoolean(player,true);
            timeout.run();
            check(!retried.getBoolean(player),"Parental block retried");
            blocked.setBoolean(player,false);failed.setBoolean(player,true);
            timeout.run();
            check(!retried.getBoolean(player),"Weak reception retried");
            failed.setBoolean(player,false);
            timeout.run();
            check(retried.getBoolean(player),"Tuner timeout not retried");
            if(android.os.Build.VERSION.SDK_INT>=29)check(handler.hasCallbacks(retry),"Retune not scheduled");
            handler.removeCallbacks(retry);
            if(!liteMode){
                full.tuner=tuner;
                full.rendered=true;
                ((Runnable)member("stableTuner").get(player)).run();
                check(!retried.getBoolean(player),"Stable Full tuner did not renew retry");
                retried.setBoolean(player,true);
                full.rendered=false;
            }
            timeout.run();
            if(android.os.Build.VERSION.SDK_INT>=29)check(!handler.hasCallbacks(retry),"Unbounded tuner retry");
            logoMemory();
            rapidAntennaChanges();
        }catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    private void key(int code){
        runOnMainSync(()->{
            long time=SystemClock.uptimeMillis();
            for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}){
                KeyEvent event=new KeyEvent(time,SystemClock.uptimeMillis(),action,code,0);
                if(!(liteMode?lite.remote(event):full.key(event)))player.dispatchKeyEvent(event);
            }
        });
        waitForIdleSync();
    }
    private String focused(){
        View focus=player.findFocus();
        return focus==null||focus.getContentDescription()==null?"":focus.getContentDescription().toString();
    }
    private void shot(String step)throws Exception{
        if(!capture)return;
        waitForIdleSync();SystemClock.sleep(150);
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(
                "screencap -p /data/local/tmp/vela-tracks-"+step+".png"))){while(in.read()!=-1){}}
    }
    private void measureText(ViewGroup tile,Bundle result){
        TextView name=(TextView)tile.getChildAt(0),tick=(TextView)tile.getChildAt(1);
        Rect label=new Rect(),mark=new Rect();
        name.getHitRect(label);tick.getHitRect(mark);
        int clipped=0;
        for(int i=0;i<name.getLayout().getLineCount();i++)clipped+=name.getLayout().getEllipsisCount(i);
        result.putInt("overlap_px",Math.max(0,Math.min(label.right,mark.right)-Math.max(label.left,mark.left)));
        result.putInt("hidden_characters",clipped);
    }
    @Override public void onStart(){
        Context c=getTargetContext();Bundle result=new Bundle();
        String previous=VelaWorkspace.active(c),profile=null,oldMode=VelaEdition.prefs(c).getString("mode",null);
        Ui.init(c);String oldLanguage=L10n.choice();
        try{
            check(TestEmulator.running(this),"Owned emulator required");setInTouchMode(false);
            profile=VelaWorkspace.create(c,"Playback tracks fixture");VelaWorkspace.select(c,profile);
            VelaEdition.prefs(c).edit().putString("mode",liteMode?"lite":"full").commit();
            VelaReading.prefs(c).edit().putInt("text",2).commit();L10n.choose(c,"es");
            activity=startActivitySync(new Intent(c,liteMode?LiteHomeActivity.class:SettingsActivity.class).putExtra("fromSetup",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            runOnMainSync(this::mount);waitForIdleSync();
            key(KeyEvent.KEYCODE_MENU);
            check(focused().startsWith(L10n.text("Subtitles")), "Unavailable audio took initial focus");
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            String origin=focused();check(origin.startsWith(L10n.text("Subtitles")), "Missing subtitles button: "+origin);
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            check(focused().equals(NAMES[5])&&player.findFocus().isSelected(),"Did not enter on the active track: "+focused());
            View selected=player.findFocus();
            VelaPlaybackTray tray=(VelaPlaybackTray)member("controls").get(player);
            runOnMainSync(()->{for(int j=0;j<20;j++)tray.tracksChanged();});
            waitForIdleSync();
            check(player.findFocus()==selected&&selected.isSelected(),"An identical tuner update replaced the active choice");
            result.putString("track_refresh","PASS retained selected view during repeated track updates");
            shot("selected");
            runOnMainSync(()->measureText((ViewGroup)player.findFocus(),result));
            key(KeyEvent.KEYCODE_DPAD_RIGHT);check(focused().equals(NAMES[6]),"Last track unreachable");shot("last");
            ArrayList<View> positions=new ArrayList<>();
            player.findViewsWithText(positions,"8 / 8",View.FIND_VIEWS_WITH_TEXT);
            check(!positions.isEmpty(),"The position indicator did not follow focus to the last track");
            for(int i=NAMES.length-2;i>=0;i--){
                key(KeyEvent.KEYCODE_DPAD_LEFT);check(focused().equals(NAMES[i]),"Unreachable track "+i+": "+focused());
            }
            key(KeyEvent.KEYCODE_DPAD_LEFT);check(focused().equals(L10n.text("Off")),"Off unreachable");
            key(KeyEvent.KEYCODE_BACK);check(origin.equals(focused()),"Back did not restore subtitles button");
            key(KeyEvent.KEYCODE_DPAD_CENTER);key(KeyEvent.KEYCODE_DPAD_LEFT);key(KeyEvent.KEYCODE_DPAD_CENTER);
            check("4".equals(tuner.selected)&&focused().startsWith(L10n.text("Subtitles")),"Wrong track or focus after selection");
            key(KeyEvent.KEYCODE_BACK);check(player.hasFocus()&&focused().isEmpty(),"Back did not return to the player");
            check(result.getInt("overlap_px")==0,"Long selected title overlaps the checkmark");
            check(result.getInt("hidden_characters")==0,"The track's distinguishing suffix is hidden");
            runOnMainSync(this::tunerRecovery);
            result.putString("result","PASS bounded logo memory, programme boundaries, guide reuse, rapid channel changes, transport buttons, bounded rewind and live return, one bounded tuner retry, no retry when blocked or without signal, active track beyond first page, last option, all eight choices, selection, return to group and player, long title and checkmark");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            if(activity!=null)runOnMainSync(()->{if(lite!=null)lite.close();if(full!=null)full.pause();activity.finish();});
            try{VelaWorkspace.select(c,previous);if(profile!=null)VelaWorkspace.delete(c,profile);}
            catch(Exception failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
            VelaEdition.prefs(c).edit().putString("mode",oldMode).commit();L10n.choose(c,oldLanguage);
        }
        finish(result.containsKey("error")?1:-1,result);
    }
}
