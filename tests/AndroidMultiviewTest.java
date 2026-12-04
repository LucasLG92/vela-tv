package tv.vela.launcher;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Exercises the native player with four owned HLS videos on loopback. */
public final class AndroidMultiviewTest extends Instrumentation {
    private Bundle args;
    private LiveTvActivity activity;
    private LiveTvPlayer player;
    private String phase;

    @Override public void onCreate(Bundle args){super.onCreate(args);this.args=args;start();}

    private static void check(boolean value,String detail){
        if(!value)throw new AssertionError(detail);
    }
    private static Object field(Object target,String name)throws Exception{
        Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);
    }
    private <T> T ui(Callable<T> work)throws Exception{
        FutureTask<T> call=new FutureTask<>(work);runOnMainSync(call);return call.get();
    }
    private void await(Callable<Boolean> work)throws Exception{
        long end=SystemClock.uptimeMillis()+27000;
        do{
            if(ui(work))return;
            SystemClock.sleep(70);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Timed out: "+phase);
    }
    private void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    private VelaMultiview mosaic()throws Exception{return (VelaMultiview)field(player,"multiview");}
    @SuppressWarnings("unchecked")
    private List<View> tiles(VelaMultiview mosaic)throws Exception{return (List<View>)field(mosaic,"tiles");}
    private VelaMultiviewStream stream(View tile)throws Exception{return (VelaMultiviewStream)field(tile,"stream");}
    private View tile(String name)throws Exception{
        for(View tile:tiles(mosaic()))if(((LiveTvData.Channel)field(tile,"channel")).name.equals(name))return tile;
        throw new AssertionError("No tile for "+name);
    }
    private void click(String label)throws Exception{
        String expected=L10n.text(label);
        View target=ui(()->{
            ArrayList<View> found=new ArrayList<>();
            activity.getWindow().getDecorView().findViewsWithText(found,expected,View.FIND_VIEWS_WITH_TEXT);
            for(View view:found)if(view instanceof TextView&&view.isShown()&&view.isFocusable()&&view.isClickable()
                    &&((TextView)view).getText().toString().split("\\n",2)[0].equals(expected))return view;
            return null;
        });
        check(target!=null,"Missing action "+label);
        ui(target::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }
    private void pick(String channel)throws Exception{
        await(()->{
            ListView list=(ListView)field(player,"quickList");
            if(!list.isShown()||list.getAdapter()==null)return false;
            for(int i=0;i<list.getCount();i++){
                if(((LiveTvData.Channel)list.getItemAtPosition(i)).name.equals(channel)){
                    list.requestFocus();list.setSelection(i);return true;
                }
            }
            return false;
        });
        waitForIdleSync();
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }
    private void add(String channel)throws Exception{
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        click("Add channel");
        pick(channel);
    }
    private void ready(int count)throws Exception{
        await(()->{
            if(mosaic()==null||tiles(mosaic()).size()!=count)return false;
            for(View tile:tiles(mosaic()))if(stream(tile)==null||!stream(tile).ready())return false;
            return true;
        });
    }
    private void audible(String name)throws Exception{
        await(()->{
            if(tile(name)!=field(mosaic(),"selected"))return false;
            for(View tile:tiles(mosaic())){
                float volume=stream(tile).volume();
                if(volume!=(tile==tile(name)?1f:0f))return false;
            }
            return true;
        });
    }
    private void shot(String name)throws Exception{
        if(!"true".equals(args.getString("capturePanel")))return;
        try(ParcelFileDescriptor.AutoCloseInputStream capture=new ParcelFileDescriptor.AutoCloseInputStream(
                getUiAutomation().executeShellCommand("screencap -p /data/local/tmp/vela-multiview-"+name+".png"))){
            while(capture.read()!=-1){}
        }
    }
    private long[] tokens(List<View> tiles)throws Exception{
        long[] counters=new long[tiles.size()];
        for(int i=0;i<counters.length;i++)counters[i]=stream(tiles.get(i)).progressToken();
        return counters;
    }
    private static final class QueuedSource extends VelaMultiview.Source {
        final VelaMultiview.Listener listener;
        boolean ready,closed;
        QueuedSource(Context context,VelaMultiview.Listener listener){super(context);this.listener=listener;}
        void complete(){ready=true;listener.ready();}
        void fail(){listener.failed();}
        @Override boolean ready(){return ready;}
        @Override void audible(boolean enabled){}
        @Override public void close(){closed=true;}
    }
    private void startupQueue()throws Exception{
        phase="serialized decoder startup";
        ui(()->{
            List<QueuedSource> started=new ArrayList<>();
            VelaMultiview board=new VelaMultiview(activity,new VelaMultiview.Host(){
                public void pickChannel(){}
                public void singleChannel(LiveTvData.Channel channel){}
            },4,(channel,primary,listener)->{
                QueuedSource stream=new QueuedSource(activity,listener);
                started.add(stream);return stream;
            },channel->channel.id);
            List<?> channels=(List<?>)field(activity,"pageChannels");
            try{
                for(int i=0;i<4;i++)board.add((LiveTvData.Channel)channels.get(i));
                check(started.size()==1,"Opened multiple decoders before the first window was ready");
                started.get(0).complete();
                check(started.size()==2,"First frame did not release the second window");
                started.get(1).fail();
                check(started.size()==3,"A failed window blocked the queue");
                started.get(2).complete();
                check(started.size()==4,"Queue did not reach the fourth window");
            }finally{board.close();}
            for(QueuedSource stream:started)check(stream.closed,"Queue left a decoder attached after close");
            return null;
        });
    }
    private void openTwo()throws Exception{
        phase="enter from the player controls";
        key(KeyEvent.KEYCODE_MENU);
        for(int i=0;i<3;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        click("Multiview");
        pick("Alpha");
        check(ui(()->mosaic()==null),"Accepted a duplicate of the playing channel");
        pick("Bravo");
    }
    private void exercise()throws Exception{
        openTwo();
        ready(2);
        audible("Alpha");shot("two");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        audible("Bravo");
        phase="three videos and a failed fourth channel";
        add("Charlie");ready(3);
        audible("Bravo");shot("three");
        add("Failure");
        await(()->(Boolean)field(tile("Failure"),"failed"));
        audible("Bravo");
        View failed=ui(()->tile("Failure"));
        ui(failed::requestFocus);
        check(ui(()->{
            for(View tile:tiles(mosaic()))if(stream(tile).volume()!=0f)return false;
            return true;
        }),"A peer kept playing audio while the failed tile was selected");
        VelaMultiviewStream beforeRetry=ui(()->stream(tile("Failure")));
        VelaMultiviewStream playing=ui(()->stream(tile("Bravo")));
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        click("Try again");
        await(()->stream(tile("Failure"))!=null&&stream(tile("Failure"))!=beforeRetry
                &&(Boolean)field(tile("Failure"),"failed"));
        check(ui(()->stream(tile("Bravo"))==playing&&playing.ready()),"Retry interrupted another tile");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        click("Remove channel");
        ready(3);
        phase="four videos, switch audio and remove selected tile";
        add("Delta");ready(4);shot("four");
        View alpha=ui(()->tile("Alpha"));ui(alpha::requestFocus);
        audible("Alpha");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);audible("Bravo");
        key(KeyEvent.KEYCODE_DPAD_DOWN);audible("Delta");
        List<View> beforeRemoval=ui(()->new ArrayList<>(tiles(mosaic())));
        long[] counters=ui(()->tokens(beforeRemoval));
        await(()->{
            long[] now=tokens(beforeRemoval);
            for(int i=0;i<now.length;i++)if(now[i]<=counters[i])return false;
            return true;
        });
        VelaMultiviewStream removed=ui(()->stream(tile("Delta")));
        key(KeyEvent.KEYCODE_DPAD_CENTER);click("Remove channel");ready(3);
        check(ui(()->!removed.ready()&&removed.volume()==0f),"Removed stream kept playing");
        check(ui(()->tiles(mosaic()).containsAll(beforeRemoval.subList(0,3))),"Removing one tile restarted other players");
        audible("Charlie");
        key(KeyEvent.KEYCODE_DPAD_CENTER);click("Remove channel");ready(2);
        audible("Bravo");
        key(KeyEvent.KEYCODE_DPAD_CENTER);click("Remove channel");
        phase="return to the remaining channel";
        await(()->mosaic()==null&&player.selected.name.equals("Alpha")&&player.rendered);
    }

    /** Simulate a provider returning HTTPS-to-HTTP 302 without any external traffic. */
    private static void redirectBravoToLoopback(String base){
        URL.setURLStreamHandlerFactory(protocol->{
            if(!protocol.equals("https"))return null;
            return new URLStreamHandler(){
                @Override protected URLConnection openConnection(URL url)throws IOException{
                    if(!url.getHost().equals("vela-multiview.invalid")||!url.getPath().equals("/Bravo/live.m3u8"))
                        throw new IOException("Unexpected test URL");
                    return new HttpsURLConnection(url){
                        public void connect(){}
                        public void disconnect(){}
                        public boolean usingProxy(){return false;}
                        public String getCipherSuite(){return "fixture";}
                        public Certificate[] getLocalCertificates(){return null;}
                        public Certificate[] getServerCertificates(){return null;}
                        public int getResponseCode(){return HTTP_MOVED_TEMP;}
                        public String getHeaderField(String name){
                            return "Location".equalsIgnoreCase(name)?base+url.getPath():null;
                        }
                    };
                }
            };
        });
    }

    @Override public void onStart(){
        Context context=getTargetContext();Bundle result=new Bundle();
        String previous=null,profile=null,oldMode=null;
        try{
            check(TestEmulator.running(this),"Owned emulator required");
            String base=args.getString("fixture","");
            URI uri=new URI(base);
            check("http".equals(uri.getScheme())&&"127.0.0.1".equals(uri.getHost())&&uri.getPort()>0&&uri.getPath().isEmpty(),"Owned loopback fixture required");
            previous=VelaWorkspace.active(context);
            oldMode=VelaEdition.prefs(context).getString("mode",null);
            profile=VelaWorkspace.create(context,"Multiview fixture");
            VelaWorkspace.select(context,profile);
            VelaEdition.select(context,"full");
            String fixtureType=uri.getQuery();
            boolean mpegTs="xtream-mpegts".equals(fixtureType);
            String username=mpegTs?"single":"demo";
            if(mpegTs||"xtream".equals(fixtureType)){
                XtreamClient client=new XtreamClient(context);
                client.save(client.login("http://127.0.0.1:"+uri.getPort(),username,"fixture",true));
            }else{
                check(fixtureType==null,"Unexpected fixture type");
                redirectBravoToLoopback(base);
                new M3uClient(context).configure(base+"/channels.m3u","",true);
                LiveTvData.select(context,"m3u");
            }
            LiveTvData.guideView(context,false);
            Ui.init(context);
            activity=(LiveTvActivity)startActivitySync(new Intent(context,LiveTvActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            phase="load the IPTV source";
            await(()->!((Boolean)field(activity,"loading"))&&((List<?>)field(activity,"pageChannels")).size()==5);
            ui(()->{
                for(Object object:(List<?>)field(activity,"pageChannels")){
                    LiveTvData.Channel channel=(LiveTvData.Channel)object;
                    if(channel.name.equals("Alpha"))activity.play(channel);
                }
                player=(LiveTvPlayer)field(activity,"playback");return null;
            });
            phase="decode initial IPTV channel";await(()->player!=null&&player.rendered);
            if(mpegTs){
                phase="select MPEG-TS in the advanced playback menu";
                key(KeyEvent.KEYCODE_MENU);
                for(int i=0;i<3;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);
                key(KeyEvent.KEYCODE_DPAD_CENTER);
                click("Multiview format");
                click("Multiview format");
                check(ui(()->VelaMultiviewFormat.preference(context)==VelaMultiviewFormat.MPEG_TS),
                        "The remote did not select MPEG-TS");
                key(KeyEvent.KEYCODE_BACK);
                key(KeyEvent.KEYCODE_BACK);
                phase="play two advertised signals despite conflicting account metadata";
                openTwo();
                ready(2);audible("Alpha");
                key(KeyEvent.KEYCODE_DPAD_RIGHT);audible("Bravo");
                long alpha=ui(()->stream(tile("Alpha")).progressToken());
                long bravo=ui(()->stream(tile("Bravo")).progressToken());
                await(()->stream(tile("Alpha")).progressToken()>alpha
                        &&stream(tile("Bravo")).progressToken()>bravo);
                check(!ui(()->mosaic().full()),"A metadata limit stopped Multiview");
                URLConnection requests=new URL("http://127.0.0.1:"+uri.getPort()+"/fixture-ts-requests?user="+username).openConnection();
                requests.setConnectTimeout(2000);
                requests.setReadTimeout(2000);
                try(InputStream reply=requests.getInputStream();ByteArrayOutputStream output=new ByteArrayOutputStream()){
                    byte[] data=new byte[128];
                    for(int size;(size=reply.read(data))!=-1;)output.write(data,0,size);
                    String expected="Alpha,Bravo";
                    check(expected.equals(new String(output.toByteArray(),StandardCharsets.US_ASCII)),
                            "The selected format must be used for each channel, including the original HLS channel");
                }
                result.putString("result","PASS two MPEG-TS streams and one selected audio despite the provider metadata");
            }else{
                startupQueue();exercise();
                result.putString("result","PASS serialized startup, real HLS in four tiles, one audio, isolated failure and retry, remote removal and return to normal TV");
            }
        }catch(Throwable failure){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(failure));}
        finally{
            try{
                if(activity!=null)runOnMainSync(activity::finish);
                if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}
                if(previous!=null)VelaEdition.prefs(context).edit().putString("mode",oldMode).commit();
            }catch(Exception failure){result.putString("cleanup",android.util.Log.getStackTraceString(failure));}
        }
        finish(result.containsKey("error")||result.containsKey("cleanup")?1:-1,result);
    }
}
