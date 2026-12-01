package tv.vela.launcher;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Observes public media sessions only while the profile's Home widget is on screen. */
final class VelaNowPlaying {
    interface Display { void show(String app,String detail); }

    private final Context context;
    private final Display display;
    private final ComponentName access;
    private final MediaSessionManager manager;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<MediaSession.Token,Session> sessions=new LinkedHashMap<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener changed=ignored->refresh();
    private boolean watching,closed,allowed;
    private AlertDialog panel,chooser;
    private MediaSession.Token selected;
    private boolean settingsMissing,resumeShown;
    private boolean observingGrant;
    private final ContentObserver grantChanged=new ContentObserver(main){
        @Override public void onChange(boolean selfChange){refresh();}
    };

    VelaNowPlaying(Context context,Display display){
        this.context=context;
        this.display=display;
        access=new ComponentName(context,VelaMediaAccess.class);
        manager=context.getSystemService(MediaSessionManager.class);
        if(!VelaSessions.guest(context)&&supported()){
            settingsMissing=true;
            for(Intent intent:settingsIntents())if(intent.resolveActivity(context.getPackageManager())!=null){settingsMissing=false;break;}
            try{
                context.getContentResolver().registerContentObserver(Settings.Secure.getUriFor("enabled_notification_listeners"),false,grantChanged);
                observingGrant=true;
            }catch(SecurityException unavailable){/* Recheck whenever Home resumes or the card opens. */}
        }
    }

    private final class Session extends MediaController.Callback {
        final MediaController controller;
        final String app;
        PlaybackState state;
        String title;
        Session(MediaController controller){
            this.controller=controller;
            String pkg=controller.getPackageName();
            PackageManager pm=context.getPackageManager();
            String name=pkg;
            try{name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();}
            catch(PackageManager.NameNotFoundException removed){}
            app=VelaWorkspace.clean(name,100);
            state=controller.getPlaybackState();
            title=title(controller.getMetadata());
        }
        @Override public void onPlaybackStateChanged(PlaybackState updated){state=updated;render();}
        @Override public void onMetadataChanged(MediaMetadata data){title=title(data);render();}
        @Override public void onSessionDestroyed(){refresh();}
        String title(MediaMetadata metadata){
            CharSequence title=metadata==null?null:metadata.getDescription().getTitle();
            return title==null?"":VelaWorkspace.clean(title.toString(),180);
        }
        String description(){
            String status=L10n.text(rank(state)==0?"Playing":rank(state)==1?"Buffering":"Paused");
            return title.isEmpty()?status:status+" · "+title;
        }
    }

    private static int rank(PlaybackState state){
        if(state==null)return 3;
        switch(state.getState()){
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:return 0;
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:return 1;
            case PlaybackState.STATE_PAUSED:return 2;
            default:return 3;
        }
    }
    private boolean supported(){
        ActivityManager device=context.getSystemService(ActivityManager.class);
        return manager!=null && !(Build.VERSION.SDK_INT<=29 && device!=null && device.isLowRamDevice());
    }

    void refresh(){
        if(closed)return;
        allowed=false;
        if(!VelaSessions.guest(context)&&supported()){
            try{
                if(!watching){manager.addOnActiveSessionsChangedListener(changed,access,main);watching=true;}
                List<MediaController> current=manager.getActiveSessions(access);
                allowed=true;
                Map<MediaSession.Token,Session> next=new LinkedHashMap<>();
                for(MediaController controller:current){
                    MediaSession.Token token=controller.getSessionToken();
                    Session session=sessions.get(token);
                    if(session==null){
                        session=new Session(controller);
                        controller.registerCallback(session,main);
                    }
                    next.put(token,session);
                }
                for(Session previous:sessions.values())if(!next.containsKey(previous.controller.getSessionToken()))
                    previous.controller.unregisterCallback(previous);
                sessions.clear();
                sessions.putAll(next);
            }catch(SecurityException revoked){stopWatching();}
        }else stopWatching();
        render();
    }

    private void clearSessions(){
        for(Session session:sessions.values())session.controller.unregisterCallback(session);
        sessions.clear();
    }
    private void stopWatching(){
        if(watching){
            try{manager.removeOnActiveSessionsChangedListener(changed);}catch(SecurityException revoked){}
            watching=false;
        }
        clearSessions();
    }
    private List<Session> available(){
        List<Session> items=new ArrayList<>();
        for(Session session:sessions.values())if(rank(session.state)<3)items.add(session);
        // Keep Android's priority order within each playback state.
        items.sort((a,b)->Integer.compare(rank(a.state),rank(b.state)));
        return items;
    }
    private boolean canOfferSettings(){
        return !allowed && !settingsMissing && supported() && !VelaSessions.blocked(context);
    }
    private String emptyCard(){
        if(VelaSessions.guest(context)||!supported()||(!allowed&&settingsMissing))return L10n.text("Unavailable on this TV or profile");
        return L10n.text(allowed?"No active playback":"Notification access required");
    }
    private Session selected(List<Session> items){
        for(Session s:items)if(s.controller.getSessionToken().equals(selected))return s;
        return items.isEmpty()?null:items.get(0);
    }
    private void render(){
        if(closed)return;
        List<Session> items=available();
        Session first=items.isEmpty()?null:items.get(0);
        display.show(first==null?L10n.text("Now playing"):first.app,first==null?emptyCard():first.description());
        if(panel==null||!panel.isShowing())return;
        Session session=selected(items);
        selected=session==null?null:session.controller.getSessionToken();
        String message=session!=null?session.app+"\n"+session.description():emptyCard();
        if(!allowed&&settingsMissing&&supported()&&!VelaSessions.guest(context))
            message=L10n.text("This TV does not offer notification access settings.");
        if(canOfferSettings())message=L10n.text("To identify the app that is playing, allow Vela notification access in Android settings. Vela uses media sessions and does not save notifications or listening history.");
        panel.setMessage(message);
        Button action=panel.getButton(AlertDialog.BUTTON_POSITIVE);
        PlaybackState state=session==null?null:session.state;
        resumeShown=rank(state)==2;
        String command=command(state);
        action.setText(canOfferSettings()?L10n.text("Open settings"):command);
        action.setVisibility(canOfferSettings()||!command.isEmpty()?View.VISIBLE:View.GONE);
        panel.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(items.size()>1?View.VISIBLE:View.GONE);
    }
    private static String command(PlaybackState state){
        int priority=rank(state);
        if(priority==3)return "";
        boolean paused=priority==2;
        long supported=(paused?PlaybackState.ACTION_PLAY:PlaybackState.ACTION_PAUSE)|PlaybackState.ACTION_PLAY_PAUSE;
        return (state.getActions()&supported)==0?"":L10n.text(paused?"Resume playback":"Pause");
    }
    void open(){
        if(closed)return;
        refresh();
        selected=null;
        if(panel!=null)return;
        panel=new AlertDialog.Builder(context).setTitle(L10n.text("Now playing")).setMessage("")
                .setPositiveButton(L10n.text("Pause"),null).setNeutralButton(L10n.text("Choose app"),null)
                .setNegativeButton(L10n.text("Close"),null).create();
        panel.setOnDismissListener(d->{panel=null;selected=null;});
        panel.show();
        panel.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->act());
        panel.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->choose());
        render();
    }
    private void act(){
        if(canOfferSettings()){openSettings();return;}
        MediaSession.Token target=selected;
        boolean resume=resumeShown;
        refresh(); // Recheck the grant and the displayed token before sending a transport command.
        Session session=sessions.get(target);
        if(session==null||!allowed||!target.equals(selected))return;
        PlaybackState state=session.controller.getPlaybackState();
        if(command(state).isEmpty()||resume!=(rank(state)==2))return;
        try{
            if(resume)session.controller.getTransportControls().play();
            else session.controller.getTransportControls().pause();
        }catch(SecurityException revoked){refresh();}
    }
    private void choose(){
        List<Session> items=available();
        String[] names=new String[items.size()];
        for(int i=0;i<items.size();i++)names[i]=items.get(i).app+" · "+items.get(i).description();
        chooser=new AlertDialog.Builder(context).setTitle(L10n.text("Choose app")).setItems(names,(d,i)->{
            selected=items.get(i).controller.getSessionToken();render();
        }).setNegativeButton(L10n.text("Cancel"),null).create();
        chooser.setOnDismissListener(d->chooser=null);
        chooser.show();
    }
    private List<Intent> settingsIntents(){
        List<Intent> choices=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=30)choices.add(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,access.flattenToString()));
        choices.add(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        return choices;
    }
    private void openSettings(){
        for(Intent intent:settingsIntents()){
            try{context.startActivity(intent);return;}
            catch(ActivityNotFoundException|SecurityException unavailable){}
        }
        settingsMissing=true;
        render();
    }
    void close(){
        closed=true;
        if(observingGrant){context.getContentResolver().unregisterContentObserver(grantChanged);observingGrant=false;}
        if(chooser!=null)chooser.dismiss();
        if(panel!=null)panel.dismiss();
        stopWatching();
    }
}
