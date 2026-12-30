package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.lang.reflect.Field;
import java.util.*;

/** Run on a disposable emulator with adb reverse tcp:38421 and the local demonstration film. */
public final class AndroidBroadcastDesignTest extends Instrumentation {
    private LiveTvPlayer player;
    private Activity activity;
    private boolean tour;
    private String previousLanguage,previousMode,previousProfile,profile,language;
    private final List<LiveTvData.Channel> lineup=new ArrayList<>();
    private final Map<String,LiveTvData.Guide> listings=new HashMap<>();
    private static final String origin="http://127.0.0.1:38421/";
    private static void check(boolean valid,String reason){if(!valid)throw new AssertionError(reason);}
    private void key(int code){runOnMainSync(()->{for(int phase:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}){KeyEvent event=new KeyEvent(phase,code);if(!player.key(event))player.dispatchKeyEvent(event);}});waitForIdleSync();}
    private void cancelKey(int code){
        long when=SystemClock.uptimeMillis();
        runOnMainSync(()->{
            player.key(new KeyEvent(when,when,KeyEvent.ACTION_DOWN,code,0));
            player.key(new KeyEvent(when,when,KeyEvent.ACTION_UP,code,0,0,-1,0,KeyEvent.FLAG_CANCELED));
        });
        waitForIdleSync();
    }
    private void heldPlayPause()throws Exception{
        LiveTvData.Channel channel=lineup.get(1);
        runOnMainSync(()->player.selectReplay(channel,listings.get(channel.id).now,origin+"cine.mp4"));
        long until=SystemClock.elapsedRealtime()+22000;
        while(!(player.rendered&&player.prepared)&&SystemClock.elapsedRealtime()<until){
            waitForIdleSync();Thread.sleep(60);
        }
        check(player.rendered&&player.prepared,"Replay did not start");
        int code=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        boolean[] pausedAndResumed=new boolean[2];
        runOnMainSync(()->{
            long when=SystemClock.uptimeMillis();
            player.key(new KeyEvent(when,when,KeyEvent.ACTION_DOWN,code,0));
            player.key(new KeyEvent(when,when+500,KeyEvent.ACTION_DOWN,code,1));
            player.key(new KeyEvent(when,when+550,KeyEvent.ACTION_UP,code,0));
            pausedAndResumed[0]=!playing();
            player.key(new KeyEvent(KeyEvent.ACTION_DOWN,code));
            player.key(new KeyEvent(KeyEvent.ACTION_UP,code));
            pausedAndResumed[1]=playing();
        });
        check(pausedAndResumed[0]&&pausedAndResumed[1],"Holding Play/Pause toggled playback more than once");
    }
    private boolean playing(){return player.dvr!=null?player.dvr.playing():player.player.isPlaying();}
    private View view(String field)throws Exception{Field f=LiveTvPlayer.class.getDeclaredField(field);f.setAccessible(true);return (View)f.get(player);}
    private void photo(String name)throws Exception{
        waitForIdleSync();Thread.sleep(520);
        Bitmap b=getUiAutomation().takeScreenshot();check(b!=null,"Display capture failed");
        try(FileOutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),"broadcast-"+name+".jpg"))){b.compress(Bitmap.CompressFormat.JPEG,93,out);}finally{b.recycle();}
    }
    private static final class TestTuner extends TvView {
        List<TvTrackInfo> subtitles=Collections.emptyList();String selected;boolean captions;
        TestTuner(Context context){super(context);}
        @Override public List<TvTrackInfo> getTracks(int type){return type==TvTrackInfo.TYPE_SUBTITLE?subtitles:Collections.emptyList();}
        @Override public String getSelectedTrack(int type){return type==TvTrackInfo.TYPE_SUBTITLE?selected:null;}
        @Override public void selectTrack(int type,String id){check(type==TvTrackInfo.TYPE_SUBTITLE,"Unexpected audio choice");selected=id;}
        @Override public void setCaptionEnabled(boolean enabled){captions=enabled;}
    }
    private static TvTrackInfo subtitles(String id,String language,String name){
        return new TvTrackInfo.Builder(TvTrackInfo.TYPE_SUBTITLE,id).setLanguage(language).setDescription(name).build();
    }
    private void checkOnMain(Runnable test){
        AssertionError[] error={null};
        runOnMainSync(()->{try{test.run();}catch(AssertionError failure){error[0]=failure;}});
        if(error[0]!=null)throw error[0];
    }
    private List<VelaPlaybackPanel.Item> pictureItems(){
        try{
            java.lang.reflect.Method method=LiveTvPlayer.class.getDeclaredMethod("playbackItems");
            method.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<VelaPlaybackPanel.Item> all=(List<VelaPlaybackPanel.Item>)method.invoke(player);
            List<VelaPlaybackPanel.Item> picture=new ArrayList<>();
            for(VelaPlaybackPanel.Item item:all)if(item.group==VelaPlaybackPanel.Group.PICTURE)picture.add(item);
            return picture;
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private void independentPictureChoices(){
        String name="Test channel "+UUID.randomUUID();
        List<String> movie=Collections.singletonList(origin+"cine.mp4");
        LiveTvData.Channel one=new LiveTvData.Channel(name+"-1",name,"group A","",movie);
        LiveTvData.Channel two=new LiveTvData.Channel(name+"-2",name,"group B","",movie);
        player.pause();player.select(one);pictureItems().get(2).action.run();
        check(pictureItems().get(2).selected,"The picture menu did not show the chosen mode");
        player.select(two);
        check(pictureItems().get(0).selected,"Two IPTV channels with the same name shared a picture choice");
        player.select(new LiveTvData.Channel(one.id,name+" HD",one.group,"",movie));
        check(pictureItems().get(2).selected,"Renaming an existing channel reset its picture choice");
        LiveTvData.Channel accountA=new LiveTvData.Channel("xc-1",name,"g","",movie,"1",name+"-a");
        LiveTvData.Channel accountB=new LiveTvData.Channel("xc-1",name,"g","",movie,"1",name+"-b");
        player.select(accountA);pictureItems().get(1).action.run();player.select(accountB);
        check(pictureItems().get(0).selected,"Two Xtream accounts shared a picture mode through the same stream ID");
        player.select(accountA);
        check(pictureItems().get(1).selected,"Switching accounts lost the first account's picture mode");
    }
    private void tunerPreferences(){
        String input="test."+UUID.randomUUID();
        LiveTvData.Channel one=new LiveTvData.Channel(1,input,"1",input,false,false,false);
        LiveTvData.Channel two=new LiveTvData.Channel(2,input,"2",input,false,false,false);
        VelaPlaybackPanel.ChannelChoices first=new VelaPlaybackPanel.ChannelChoices(activity,"antenna",one);
        VelaPlaybackPanel.ChannelChoices second=new VelaPlaybackPanel.ChannelChoices(activity,"antenna",two);
        first.setPicture(1);
        check(first.picture()==1&&second.picture()==0,"Two tuner services inherited one zoom setting");
        TestTuner tuner=new TestTuner(activity);
        tuner.subtitles=Arrays.asList(subtitles("default","en","English"),subtitles("off","es","Spanish"));
        List<VelaPlaybackPanel.Item> items=new ArrayList<>();
        VelaPlaybackPanel.tvItems(activity,tuner,one,items);
        items.get(2).action.run();
        tuner.selected="default";tuner.captions=false;
        VelaPlaybackPanel.restoreTv(activity,tuner,one);
        check("off".equals(tuner.selected)&&tuner.captions,"A track named off was mistaken for disabled subtitles");
        tuner.selected="default";
        VelaPlaybackPanel.restoreTv(activity,tuner,two);
        check("default".equals(tuner.selected),"Two services with the same display name shared a subtitle choice");
        tuner.subtitles=Arrays.asList(subtitles("off","en","English"),subtitles("new","es","Spanish"));
        VelaPlaybackPanel.restoreTv(activity,tuner,one);
        check("new".equals(tuner.selected),"A recycled tuner ID selected another language");
        tuner.subtitles=Arrays.asList(subtitles("a","es","Spanish"),subtitles("b","es","Spanish"));
        tuner.selected="b";
        VelaPlaybackPanel.restoreTv(activity,tuner,one);
        check("b".equals(tuner.selected),"Ambiguous tuner tracks overrode the current selection");
        String old=VelaPlaybackPanel.key(two.name,"sub");
        VelaPlaybackPanel.prefs(activity).edit().putString(old,"a").apply();
        VelaPlaybackPanel.restoreTv(activity,tuner,two);
        check("a".equals(tuner.selected),"Existing tuner preference was lost");
        VelaPlaybackPanel.prefs(activity).edit().remove(old).apply();
        items.get(0).action.run();
        tuner.selected="b";tuner.captions=true;
        VelaPlaybackPanel.restoreTv(activity,tuner,one);
        check(tuner.selected==null&&!tuner.captions,"Explicit Off was lost");
        tuner.selected="b";
        VelaPlaybackPanel.restoreTv(activity,tuner,two);
        check("a".equals(tuner.selected),"Migrated choice still depended on the legacy record");
    }
    private void trayTrackOrder(){
        List<VelaPlaybackPanel.Item> choices=new ArrayList<>();
        String[] chosen={""};
        for(String id:new String[]{"main","commentary","description"}){
            choices.add(new VelaPlaybackPanel.Item(VelaPlaybackPanel.Group.AUDIO,"Español",false,id,()->chosen[0]=id));
        }
        VelaPlaybackTray[] tray=new VelaPlaybackTray[1];
        runOnMainSync(()->{
            tray[0]=new VelaPlaybackTray(activity,"Test","Test",null,()->choices,()->{});
            ((FrameLayout)activity.findViewById(android.R.id.content)).addView(tray[0]);
        });
        waitForIdleSync();
        runOnMainSync(()->tray[0].findFocus().performClick());
        waitForIdleSync();
        runOnMainSync(()->{
            tray[0].remote(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
            Collections.swap(choices,1,2);
            tray[0].tracksChanged();
        });
        waitForIdleSync();
        runOnMainSync(()->{
            try{tray[0].findFocus().performClick();}finally{tray[0].close();}
        });
        check("commentary".equals(chosen[0]),"The focused track changed after the provider reordered the list: "+chosen[0]);
    }
    public void onCreate(Bundle args){super.onCreate(args);language=args.getString("language","es");tour="true".equals(args.getString("tour"));start();}
    public void onStart(){
        Bundle result=new Bundle();
        try{
            try(ParcelFileDescriptor property=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");
                InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(property)){
                check(input.read()=='1',"Use an emulator");
            }
            setInTouchMode(false);Context c=getTargetContext();
            Ui.init(c);previousLanguage=L10n.choice();previousMode=VelaEdition.mode(c);
            previousProfile=VelaWorkspace.active(c);profile=VelaWorkspace.create(c,"Broadcast fixture");
            VelaWorkspace.select(c,profile);VelaEdition.select(c,"full");L10n.choose(c,language);Ui.init(c);
            String[] names={"La 1","La 2","Antena 3","Cuatro","laSexta","24h"},logos={"tve-1-es","tve-2-es","antena-3-es","cuatro-es","lasexta-es","24h-es"};
            String[] titles={"El viaje del agua","Sintel","Una noche en el museo","Horizontes","El mundo en imágenes","Diario 24"};
            long now=System.currentTimeMillis()/1000;
            for(int i=0;i<names.length;i++){
                LiveTvData.Channel ch=new LiveTvData.Channel("demo-"+i,names[i],"Televisión",origin+logos[i]+".png",Collections.singletonList(origin+"cine.mp4"));lineup.add(ch);
                LiveTvData.Guide guide=new LiveTvData.Guide();guide.now=new LiveTvData.Programme(now-420-i*60,now+360+i*60,titles[i]);guide.next=new LiveTvData.Programme(guide.now.end,guide.now.end+1800,"en".equals(language)?"The Art of Animation":"El arte de la animación");listings.put(ch.id,guide);
            }
            activity=startActivitySync(new Intent(c,SettingsActivity.class).putExtra("fromSetup",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            runOnMainSync(()->{L10n.choose(activity,language);Ui.init(activity);FrameLayout root=new FrameLayout(activity);activity.setContentView(root);player=new LiveTvPlayer(activity,new LiveTvPlayer.Actions(){
                public void back(){}public void zap(int n){}public void choose(LiveTvData.Channel ch){}
                public void channels(int page){player.channels(lineup,listings,"en".equals(language)?"All channels":"Todos los canales",0,lineup.size());}
            });root.addView(player,new FrameLayout.LayoutParams(-1,-1));player.select(lineup.get(1));LiveTvData.Guide g=listings.get(lineup.get(1).id);player.metadata(g.now,g.next);player.channels(lineup,listings,"en".equals(language)?"All channels":"Todos los canales",0,lineup.size());player.resume();});
            long until=SystemClock.elapsedRealtime()+22000;while(!player.rendered&&SystemClock.elapsedRealtime()<until){waitForIdleSync();Thread.sleep(60);}
            check(player.rendered,"The fixture must render a video frame");
            Thread.sleep(420);
            ParcelFileDescriptor recorder=null;
            if(tour)recorder=getUiAutomation().executeShellCommand("screenrecord --size 1280x720 --bit-rate 4500000 --time-limit 19 /sdcard/Android/data/tv.vela.launcher/files/vela-player-tour.mp4");
            photo("01-entrada");
            until=SystemClock.elapsedRealtime()+7500;while(view("panel").isShown()&&SystemClock.elapsedRealtime()<until)Thread.sleep(100);
            check(!view("panel").isShown()&&!view("intro").isShown(),"The video should be clear");photo("02-emision");if(tour)Thread.sleep(1400);
            key(KeyEvent.KEYCODE_DPAD_CENTER);check(view("panel").isShown(),"OK should restore programme information");Thread.sleep(350);photo("03-informacion");if(tour)Thread.sleep(2400);
            key(KeyEvent.KEYCODE_DPAD_LEFT);check(view("controls")!=null&&!view("panel").isShown(),"Playback controls should replace the programme HUD");photo("04-controles");if(tour)Thread.sleep(2200);
            VelaPlaybackTray tray=(VelaPlaybackTray)view("controls");
            // Only available groups take remote focus. A silent clip can start on Picture.
            if(tray.findFocus().getContentDescription().toString().startsWith(L10n.text("Audio")+","))key(KeyEvent.KEYCODE_DPAD_RIGHT);
            if(tray.findFocus().getContentDescription().toString().startsWith(L10n.text("Subtitles")+",")){
                key(KeyEvent.KEYCODE_DPAD_CENTER);
                photo("06-subtitulos");key(KeyEvent.KEYCODE_BACK);key(KeyEvent.KEYCODE_DPAD_RIGHT);
            }
            check(tray.findFocus().getContentDescription().toString().startsWith(L10n.text("Picture")+","),"Picture missing from the command strip");
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            check(tray!=null&&tray.findFocus()!=null,"Missing picture choices");
            View pictureChoice=tray.findFocus();
            cancelKey(KeyEvent.KEYCODE_DPAD_CENTER);
            check(tray.findFocus()==pictureChoice,"Cancelled OK activated a picture choice");
            cancelKey(KeyEvent.KEYCODE_BACK);
            check(tray.findFocus()==pictureChoice,"Cancelled Back left the picture choices");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);
            checkOnMain(()->check(pictureItems().get(1).selected,"Picture option did not apply"));
            key(KeyEvent.KEYCODE_DPAD_CENTER);key(KeyEvent.KEYCODE_DPAD_LEFT);key(KeyEvent.KEYCODE_DPAD_CENTER);
            key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);
            View advancedChoice=tray.findFocus();
            cancelKey(KeyEvent.KEYCODE_BACK);
            check(advancedChoice!=null&&tray.findFocus()==advancedChoice,"Cancelled Back closed the advanced panel");
            key(KeyEvent.KEYCODE_BACK);
            check(view("controls")!=null,"Back from advanced must restore the strip");
            key(KeyEvent.KEYCODE_BACK);
            key(KeyEvent.KEYCODE_DPAD_RIGHT);check(view("quickDrawer").isShown(),"Right should open channel surfing");key(KeyEvent.KEYCODE_DPAD_DOWN);android.widget.ListView rows=(android.widget.ListView)view("quickList");check(rows.hasFocus()&&rows.getSelectedItemPosition()==2&&player.selected==lineup.get(1),"Browsing should move focus without changing the film");// Wait out the transient toast from the unsupported test picture option.
            Thread.sleep(2400);
            photo("05-canales");if(tour)Thread.sleep(2400);key(KeyEvent.KEYCODE_BACK);
            check(!view("quickDrawer").isShown()&&player.rendered,"Back should return to the same playing channel");
            if(recorder!=null){try(InputStream stdout=new ParcelFileDescriptor.AutoCloseInputStream(recorder)){byte[] buffer=new byte[256];while(stdout.read(buffer)!=-1){}}}
            heldPlayPause();
            checkOnMain(this::tunerPreferences);
            trayTrackOrder();
            checkOnMain(this::independentPictureChoices);
            result.putString("result","PASS picture choices by service and Xtream account, tuner IDs, same-name channels, track reordering, single toggle per Play/Pause press, native opening, clean video, OK info, left controls, right channel list, return to a decoded local film.");
        }catch(Throwable error){result.putString("error",android.util.Log.getStackTraceString(error));}
        finally{
            if(activity!=null)runOnMainSync(()->{if(player!=null)player.pause();activity.finish();});
            try{
                if(profile!=null){
                    VelaWorkspace.select(getTargetContext(),previousProfile);
                    VelaWorkspace.delete(getTargetContext(),profile);
                }
            }catch(IOException failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
            if(previousLanguage!=null)L10n.choose(getTargetContext(),previousLanguage);
            if("lite".equals(previousMode))VelaEdition.select(getTargetContext(),"lite");
            finish(result.containsKey("error")?1:-1,result);
        }
    }
}
