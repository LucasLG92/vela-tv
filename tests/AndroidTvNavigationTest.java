package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Real native controls, owned emulator and synthetic metadata. No account, stream or decoder. */
public final class AndroidTvNavigationTest extends Instrumentation {
    private Activity activity;private LiveTvPlayer player;private HomeLiveTvView host;private String phase="start";
    private final List<LiveTvData.Channel> all=new ArrayList<>();private final Set<String> favorites=new HashSet<>();
    private boolean failPage,deferPage;private int requests;
    private int chosen,zapped,toggled,lastPressed,starts;private FrameLayout root;private SharedPreferences sourcePrefs,epgPrefs;private Map<String,?> sourceBefore,epgBefore;private String seeded="";
    Object field(Object o,String name)throws Exception{java.lang.reflect.Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    void set(Object o,String name,Object value)throws Exception{java.lang.reflect.Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready {boolean ready()throws Exception;}
    void await(Ready r,String reason)throws Exception{long end=SystemClock.elapsedRealtime()+4000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(r.ready())return;Thread.sleep(16);}throw new AssertionError(reason);}
    void event(KeyEvent event){ui(()->{if(!host.onKey(event))activity.dispatchKeyEvent(event);});}
    void key(int key){long now=SystemClock.uptimeMillis();event(new KeyEvent(now,now,0,key,0));event(new KeyEvent(now,now+30,1,key,0));}
    void chooseFavorite(){if(!(activity instanceof VelaHub.Owner))return;VelaPlaybackPanel menu=(VelaPlaybackPanel)quietField(activity,"channelMenu");check(menu!=null,"Long OK did not open channel actions");ui(()->((java.util.List<View>)quietField(menu,"buttons")).get(0).performClick());}
    void hold(int key,boolean repeats){long now=SystemClock.uptimeMillis();event(new KeyEvent(now,now,0,key,0));if(repeats)event(new KeyEvent(now,now+TvRemotePress.HOLD_MS,0,key,1));event(new KeyEvent(now,now+TvRemotePress.HOLD_MS+10,1,key,0));chooseFavorite();}
    void page(int requested,boolean only){requests++;if(deferPage)return;if(failPage){player.channelError();return;}List<LiveTvData.Channel> source=new ArrayList<>();for(LiveTvData.Channel ch:all)if(!only||favorites.contains(ch.id))source.add(ch);int page=Math.min(requested,Math.max(0,(source.size()-1)/12)),from=page*12;player.channels(new ArrayList<>(source.subList(from,Math.min(from+12,source.size()))),Collections.emptyMap(),"Canales · Demo",page,source.size());}
    void shot(String name)throws Exception{Bitmap b=getUiAutomation().takeScreenshot();check(b!=null,"Native capture unavailable");try(OutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    private void standaloneNavigation(Context context)throws Exception{
        String scope=LiveTvData.hash(seeded);
        LiveTvData.prefs(context).edit().putString("tv-group-"+scope,"@all").putInt("tv-page-"+scope,0).commit();
        M3uClient client=new M3uClient(context);
        LiveTvData.Channel first=client.page(null,"",null,0).channels.get(0);
        List<LiveTvData.Channel> end=client.page(null,"",null,2).channels;
        LiveTvData.Channel last=end.get(end.size()-1);
        TvPersonalization history=new TvPersonalization(context,seeded);
        for(LiveTvData.Channel ch:Arrays.asList(last,first)){history.played(TvChannelLibrary.key(ch),ch.name);TvChannelLibrary.remember(context,seeded,ch);}
        LiveTvActivity screen=(LiveTvActivity)startActivitySync(new Intent(context,LiveTvActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            await(()->screen.hasWindowFocus()&&screen.catalog!=null&&!(Boolean)field(screen,"loading"),"Standalone guide did not open");
            ui(()->screen.play(screen.catalog.channels.get(0)));
            sendKeyDownUpSync(KeyEvent.KEYCODE_CHANNEL_DOWN);
            await(()->screen.playback!=null&&screen.playback.selected.id.equals(last.id),"CH- from the first channel did not reach the last page");
            sendKeyDownUpSync(KeyEvent.KEYCODE_CHANNEL_UP);
            await(()->screen.playback.selected.id.equals(first.id),"CH+ from the last page did not wrap");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);
            LiveTvPlayer video=screen.playback;
            ui(()->((View)quietField(video,"quickRecent")).performClick());
            await(()->video.pickerChannels.size()==2&&video.pickerChannels.get(0).id.equals(first.id),"Standalone Recent did not load history");
            ListView rows=(ListView)field(video,"quickList");
            ui(()->{rows.requestFocus();rows.setSelection(0);});
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            await(()->TvChannelLibrary.RECENT.equals(field(screen,"group")),"Confirming the running channel failed to adopt Recent");
            ui(screen::browse);
            check(screen.catalog.channels.size()==2&&screen.selected.id.equals(first.id),"Returning lost the selected recent channel");
            ListView groups=(ListView)field(screen,"groupList");
            check(((TvCatalogCache.Group)groups.getItemAtPosition(groups.getCheckedItemPosition())).id.equals(TvChannelLibrary.RECENT),"Guide category highlight differs from Recent");
        }finally{ui(screen::finish);}
    }
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){Bundle result=new Bundle();Context c=getTargetContext();String previousProfile=VelaWorkspace.active(c),fixtureProfile=null;try{
        setInTouchMode(false);sourcePrefs=LiveTvData.prefs(c);epgPrefs=c.getSharedPreferences("xmltv",0);sourceBefore=new HashMap<>(sourcePrefs.getAll());epgBefore=new HashMap<>(epgPrefs.getAll());check(TestEmulator.running(this),"Owned emulator required");
        fixtureProfile=VelaWorkspace.create(c,"Channels "+SystemClock.uptimeMillis());VelaWorkspace.select(c,fixtureProfile);LiveTvData.guideView(c,true);
        activity=startActivitySync(new Intent(c,XtreamLinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(activity::hasWindowFocus,"Channel fixture window did not receive focus");
        for(int i=0;i<25;i++)all.add(new LiveTvData.Channel("demo-"+i,"Canal "+(i+1)+" · Demo","Demo","",Collections.singletonList("http://127.0.0.1:9/demo-"+i+".m3u8")));
        root=new FrameLayout(activity);ui(()->{activity.setContentView(root);host=new HomeLiveTvView(activity,root,new HomeLiveTvView.Host(){public void focusNavigation(){}public void contentFocused(View v){}public void modal(boolean open){}});player=new LiveTvPlayer(activity,new LiveTvPlayer.Actions(){public void back(){}public void previous(){lastPressed++;}public void started(LiveTvData.Channel c){starts++;}public void zap(int direction){zapped+=direction;}public void channels(int p){page(p,false);}public void channels(int p,boolean f){page(p,f);}public void choose(LiveTvData.Channel ch){chosen++;player.select(ch);}public void favorite(LiveTvData.Channel ch){toggled++;if(!favorites.add(ch.id))favorites.remove(ch.id);player.favorites(favorites);}});root.addView(player,new FrameLayout.LayoutParams(-1,-1));player.channels(all.subList(0,12),Collections.emptyMap(),"Canales · Demo",0,all.size());player.select(all.get(0));player.requestFocus();});set(host,"player",player);set(player,"rendered",true);
        phase="favorite-indicator-does-not-select";final int[] selectedEvents={0};TvTimelineView timeline=new TvTimelineView(activity,new TvTimelineView.Actions(){public void selected(LiveTvData.Channel ch,LiveTvData.Programme p){selectedEvents[0]++;}public void activate(LiveTvData.Channel ch,LiveTvData.Programme p){}public void options(LiveTvData.Channel ch){}public boolean channels(int d){return false;}public void time(int d,long cursor){}});ui(()->{timeline.data(all.subList(0,3),Collections.emptyMap(),TvTimelineView.present(System.currentTimeMillis()/1000),all.get(0),false);});int beforeSelection=selectedEvents[0];ui(()->timeline.favorites(Collections.singleton(all.get(0).id)));check(selectedEvents[0]==beforeSelection&&timeline.getContentDescription().toString().startsWith("★"),"Favorite indicator changed selected/playing channel");
        phase="release-and-repeat-safety";hold(KeyEvent.KEYCODE_DPAD_CENTER,false);check(toggled==1&&favorites.contains(all.get(0).id),"Duration-only OK did not add exactly one favorite");hold(KeyEvent.KEYCODE_ENTER,true);check(toggled==2&&!favorites.contains(all.get(0).id),"Repeated long OK toggled twice");long now=SystemClock.uptimeMillis();event(new KeyEvent(now,now,0,KeyEvent.KEYCODE_DPAD_CENTER,0));event(KeyEvent.changeFlags(new KeyEvent(now,now+1000,1,KeyEvent.KEYCODE_DPAD_CENTER,0),KeyEvent.FLAG_CANCELED));check(toggled==2,"Canceled OK changed favorite");
        phase="timer-without-repeated-key-events";now=SystemClock.uptimeMillis();event(new KeyEvent(now,now,0,KeyEvent.KEYCODE_DPAD_CENTER,0));Thread.sleep(TvRemotePress.HOLD_MS+100);waitForIdleSync();check(activity instanceof VelaHub.Owner?toggled==2&&quietField(activity,"channelMenu")!=null:toggled==3,"Holding OK without repeats did not trigger its host action");event(new KeyEvent(now,now+TvRemotePress.HOLD_MS+150,1,KeyEvent.KEYCODE_DPAD_CENTER,0));chooseFavorite();check(toggled==3,"Release after timer toggled twice");
        phase="browse-without-tuning";key(KeyEvent.KEYCODE_DPAD_DOWN);ListView list=(ListView)field(player,"quickList");await(()->list.hasFocus()&&list.getSelectedItemPosition()==1,"First channel-list layout did not finish");check(list.hasFocus()&&list.getSelectedItemPosition()==1&&chosen==0&&zapped==0,"Arrow browse state: focus="+list.hasFocus()+", position="+list.getSelectedItemPosition()+", chosen="+chosen+", zapped="+zapped);hold(KeyEvent.KEYCODE_DPAD_CENTER,false);check(favorites.contains(all.get(1).id)&&chosen==0,"Picker favorite started playback");check(((LiveTvData.Channel)field(player,"selected")).id.equals(all.get(0).id),"Favorite moved the playing channel");int position=list.getSelectedItemPosition();ui(()->player.channelGuide(Collections.emptyMap()));check(list.getSelectedItemPosition()==position,"EPG refresh moved the selection");
        phase="failed-tab-and-retry";
        View favoriteTab=(View)field(player,"quickFavorites");
        ui(()->{failPage=true;favoriteTab.performClick();});
        check(list.getCount()==0&&favoriteTab.hasFocus()&&chosen==0,"Failed Favorites exposed rows from List or lost retry focus");
        int beforeRetry=requests;
        ui(()->failPage=false);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->requests==beforeRetry+1&&list.hasFocus()&&list.getCount()==2,"OK on the failed tab did not retry Favorites");
        phase="favourites-filter";ui(()->((View)quietField(player,"quickFavorites")).performClick());check(player.pickerFavorites&&player.pickerChannels.size()==2&&chosen==0,"Favorites filter failed or tuned a stream");ui(()->list.setSelection(1));await(()->list.getSelectedItemPosition()==1,"Favorite row did not settle");hold(KeyEvent.KEYCODE_DPAD_CENTER,true);check(player.pickerChannels.size()==1&&favorites.size()==1&&chosen==0,"Removing favorite did not refresh bounded panel");await(()->list.hasFocus()&&list.getSelectedItemPosition()==0,"Remaining favorite did not settle");check(list.hasFocus(),"Removing favorite lost list focus");
        phase="empty-and-reopened-favorites";hold(KeyEvent.KEYCODE_DPAD_CENTER,false);check(player.pickerChannels.isEmpty()&&favorites.isEmpty()&&chosen==0,"Removing last favorite did not leave an empty safe panel");key(KeyEvent.KEYCODE_BACK);hold(KeyEvent.KEYCODE_DPAD_CENTER,false);check(favorites.contains(all.get(0).id),"Could not favorite the running channel");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(player.pickerChannels.size()==1&&player.pickerFavorites&&chosen==0,"Reopening favorites retained a stale empty list");
        phase="page-navigation";ui(()->((View)quietField(player,"quickAll")).performClick());ui(()->list.setSelection(11));await(()->list.getSelectedItemPosition()==11,"Last visible row did not settle");key(KeyEvent.KEYCODE_DPAD_DOWN);await(()->player.pickerPage==1&&list.getSelectedItemPosition()==0,"Next page did not settle");check(player.pickerPage==1&&list.getSelectedItemPosition()==0&&chosen==0,"Next page did not retain expected edge");key(KeyEvent.KEYCODE_DPAD_UP);await(()->player.pickerPage==0&&list.getSelectedItemPosition()==11,"Previous page did not settle");check(player.pickerPage==0&&list.getSelectedItemPosition()==11,"Previous page snapped to playing channel");check(player.pickerChannels.size()<=12,"Picker retained more than one page");
        phase="explicit-choice-and-back";key(KeyEvent.KEYCODE_DPAD_CENTER);check(chosen==1&&((LiveTvData.Channel)field(player,"selected")).id.equals(all.get(11).id),"Short OK did not choose exactly once");key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_BACK);check(chosen==1,"Back changed channel");key(KeyEvent.KEYCODE_CHANNEL_UP);check(zapped==1,"CH+ no longer changes channel directly");
        phase="cancellation-and-layout";now=SystemClock.uptimeMillis();event(new KeyEvent(now,now,0,KeyEvent.KEYCODE_DPAD_CENTER,0));key(KeyEvent.KEYCODE_DPAD_RIGHT);Thread.sleep(TvRemotePress.HOLD_MS+80);check(toggled==7,"Focus change left an old OK callback running");check(field(player,"player")==null,"Browsing allocated a media decoder");ui(()->{player.metadata(new LiveTvData.Programme(System.currentTimeMillis()/1000-900,System.currentTimeMillis()/1000+2100,"Programa actual · Demo"),new LiveTvData.Programme(System.currentTimeMillis()/1000+2100,System.currentTimeMillis()/1000+5700,"Después · Demo"));});ui(()->{page(0,false);player.select(all.get(0));});key(KeyEvent.KEYCODE_DPAD_RIGHT);shot("vela-panel-canales-local");
        phase="indexed-source-and-channel-page-boundary";epgPrefs.edit().putBoolean("native",true).commit();new M3uClient(c).configure("https://example.invalid/vela-controls-demo.m3u","",false);seeded=LiveTvData.source(c);TvCatalogCache cache=new TvCatalogCache(c);try(TvCatalogCache.Writer writer=cache.writer(seeded)){for(LiveTvData.Channel item:all)writer.add(item,true);writer.commit("{}");}LiveTvData.toggle(c,seeded,all.get(0).id);LiveTvData.toggle(c,seeded,all.get(1).id);check(TvPlayerCatalog.page(c,"m3u","@favorites","Demo","",0).channels.size()==2,"Real indexed favorite source did not filter the shortlist");set(host,"source",seeded);set(host,"mode","m3u");set(host,"group","@all");set(host,"playerGroup","@all");set(host,"channels",new ArrayList<>(all.subList(0,12)));set(host,"selected",all.get(11));set(host,"page",0);set(host,"total",25);set(host,"active",true);java.lang.reflect.Method zap=HomeLiveTvView.class.getDeclaredMethod("zap",int.class);zap.setAccessible(true);ui(()->{try{zap.invoke(host,1);}catch(Exception e){throw new RuntimeException(e);}});long deadline=SystemClock.elapsedRealtime()+5000;while(!((LiveTvData.Channel)field(host,"selected")).id.equals(all.get(12).id)&&SystemClock.elapsedRealtime()<deadline){Thread.sleep(30);waitForIdleSync();}check(((LiveTvData.Channel)field(host,"selected")).id.equals(all.get(12).id)&&(Integer)field(host,"page")==1,"CH+ failed to cross the twelve-channel page boundary");
        phase="previous-and-success-gate";key(KeyEvent.KEYCODE_BACK);key(KeyEvent.KEYCODE_LAST_CHANNEL);check(lastPressed==1,"Previous channel key was not explicit");java.lang.reflect.Method success=LiveTvPlayer.class.getDeclaredMethod("notifyStarted");success.setAccessible(true);ui(()->{try{success.invoke(player);success.invoke(player);}catch(Exception e){throw new RuntimeException(e);}});check(starts==1,"A playback success was remembered twice");
        phase="organizer-header-bounds";ui(()->{
            // This detached host never resumes or fetches a real catalogue.
            // Apply the same source and guide toolbar layout as resume().
            TextView source=(TextView)quietField(host,"origin");
            source.setText("M3U  ⌄");
            VelaGuideHeader.toolbar(0,0,source,(TextView)quietField(host,"organizeAction"),
                    (TextView)quietField(host,"discoverAction"),true);
            ((View)quietField(host,"guidePane")).setVisibility(View.VISIBLE);host.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));host.layout(0,0,1920,1080);});View arrange=(View)field(host,"organizeAction");check(arrange.getWidth()>0&&(arrange.getBottom()<=((View)field(host,"guidePane")).getTop()||arrange.getRight()<=((View)field(host,"guidePane")).getLeft())&&((View)field(host,"origin")).getRight()<=arrange.getLeft(),"Organize action overlaps the guide date or source button");
        phase="indexed-personalization";TvPersonalization personal=new TvPersonalization(c,seeded);List<String> manual=new ArrayList<>();for(int i=13;i>=0;i--){if(i>=2)LiveTvData.toggle(c,seeded,all.get(i).id);manual.add(TvChannelLibrary.key(all.get(i)));}personal.order(manual);TvCatalogCache.Page first=TvPlayerCatalog.page(c,"m3u","@favorites","Demo","",0),second=TvPlayerCatalog.page(c,"m3u","@favorites","Demo","",1);check(first.channels.size()==12&&first.channels.get(0).id.equals(all.get(13).id)&&second.channels.size()==2&&second.channels.get(1).id.equals(all.get(0).id),"Manual favorite order did not cross indexed pages");personal.hide(TvChannelLibrary.key(all.get(13)),"Canal 14 · Demo",true);TvCatalogCache.Page hidden=TvPlayerCatalog.page(c,"m3u","@all","Demo","",0);check(hidden.total==24&&hidden.channels.size()==12&&hidden.channels.stream().noneMatch(ch->ch.id.equals(all.get(13).id)),"Hidden channel left a page gap or remained visible");check(TvPlayerCatalog.page(c,"m3u","@favorites","Demo","",0).total==13,"Hidden favorite remained in favorite paging");personal.hide(TvChannelLibrary.key(all.get(13)),"",false);check(TvPlayerCatalog.page(c,"m3u","@all","Demo","",0).total==25,"Restore did not recover the indexed channel");
        phase="encrypted-recent-shortlist";for(int i=0;i<15;i++){LiveTvData.Channel ch=all.get(i);personal.played(TvChannelLibrary.key(ch),ch.name);TvChannelLibrary.remember(c,seeded,ch);}check(TvChannelLibrary.recent(c,seeded).size()==12&&TvPlayerCatalog.page(c,"m3u",TvChannelLibrary.RECENT,"","",0).channels.get(0).id.equals(all.get(14).id),"Encrypted recent shortlist was not bounded or ordered");String privateHistory=c.getSharedPreferences("tv-history-"+LiveTvData.hash(seeded),0).getString("channels","");check(!privateHistory.contains("127.0.0.1")&&!privateHistory.contains("m3u8")&&!privateHistory.contains("demo-"),"History exposed playback metadata in preferences");personal.hide(TvChannelLibrary.key(all.get(13)),all.get(13).name,true);check(TvChannelLibrary.recent(c,seeded).stream().noneMatch(ch->ch.id.equals(all.get(13).id)),"Hidden channel remained in recent playback");TvChannelLibrary.clearRecent(c,seeded);check(TvChannelLibrary.recent(c,seeded).isEmpty(),"Clearing recent channels retained playable history");
        phase="interrupted-tab-request";
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        ui(()->{deferPage=true;((View)quietField(player,"quickRecent")).performClick();});
        int pendingRequests=requests;
        ui(()->{player.pause();deferPage=false;});
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->requests==pendingRequests+1&&!((Boolean)field(player,"pickerLoading"))&&list.getCount()>0,"Reopening after pause left the channel picker loading");
        phase="channel-list-memory-pressure";
        ui(()->((View)quietField(player,"quickAll")).performClick());
        await(()->list.hasFocus()&&list.getSelectedView()!=null&&list.getCount()==12,"List not ready for memory trim");
        LiveTvData.Channel tuned=player.selected;
        int at=list.getSelectedItemPosition();
        LiveTvData.Guide entry=new LiveTvData.Guide();
        long stamp=System.currentTimeMillis()/1000;
        entry.now=new LiveTvData.Programme(stamp-600,stamp+600,"Fixture progress");
        ui(()->player.channelGuide(Collections.singletonMap(player.pickerChannels.get(at).id,entry)));
        ViewGroup row=(ViewGroup)list.getSelectedView();
        check(row.getChildCount()==4&&((int)field(row,"progress"))>=500
                &&row.getContentDescription().toString().contains(entry.now.title),
                "The compact row lost guide progress or its accessible programme title");
        ui(player::trimMemory);
        check(field(player,"quickList")==list&&list.getSelectedView()==row&&list.hasFocus(),
                "Memory trim interrupted the open picker");
        int placements=((List<?>)field(player,"placements")).size();
        int rows=((ViewGroup)field(player,"quickDrawer")).getChildCount();
        key(KeyEvent.KEYCODE_BACK);
        ui(player::trimMemory);
        check(field(player,"quickList")==null&&field(player,"pickerRows")==null
                &&((ViewGroup)field(player,"quickDrawer")).getChildCount()==0
                &&((List<?>)field(player,"placements")).size()==placements-rows,
                "Closed picker views survived memory pressure");
        int loads=requests;
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        ListView restored=(ListView)field(player,"quickList");
        await(()->restored.hasFocus()&&restored.getCount()==12&&restored.getSelectedView()!=null,
                "Picker controls did not recover after memory pressure");
        check(restored!=list&&player.selected==tuned&&requests==loads
                &&((List<?>)field(player,"placements")).size()==placements
                &&player.pickerGuide.containsValue(entry),"Restoring the picker changed channel, reloaded or lost guide data");
        key(KeyEvent.KEYCODE_BACK);
        result.putString("picker_trim","PASS four children per row, released hidden controls and restored the cached page");
        phase="organizer-integrated-background-and-release";ui(()->{player.pause();try{set(host,"player",null);}catch(Exception e){throw new RuntimeException(e);}root.removeAllViews();root.addView(host,new FrameLayout.LayoutParams(1920,1080));host.resume();});await(()->!(Boolean)field(host,"loading"),"Guide did not settle before organizing");java.lang.reflect.Method organize=HomeLiveTvView.class.getDeclaredMethod("organize");organize.setAccessible(true);ui(()->{try{organize.invoke(host);}catch(Exception e){throw new RuntimeException(e);}});TvChannelOrganizer embedded=(TvChannelOrganizer)field(host,"organizer");await(()->!(Boolean)field(embedded,"busy"),"Embedded organizer did not load");check(embedded.getBackground()==null&&((View)field(host,"origin")).getVisibility()==View.INVISIBLE&&((View)field(host,"guidePane")).getVisibility()==View.INVISIBLE,"The organizer replaced the page background or left guide text underneath");check(((android.graphics.drawable.ColorDrawable)((View)field(host,"sheet")).getBackground()).getColor()==android.graphics.Color.TRANSPARENT,"Organizer sheet blocks the existing theme");ui(host::pause);check((Boolean)field(embedded,"closed")&&((java.util.concurrent.ExecutorService)field(embedded,"worker")).isShutdown()&&field(host,"organizer")==null,"Leaving TV retained the organizer worker");check(((View)field(host,"origin")).getVisibility()==View.VISIBLE&&((View)field(host,"guidePane")).getVisibility()==View.VISIBLE,"Closing organizer did not restore the guide chrome");
        phase="standalone-previous-next-and-active-row";standaloneNavigation(c);
        result.putString("result","PASS real native Full controls: long OK with timer, repeat and duration-only releases; cancellation; favorite exactly once; no accidental tune; explicit arrow browsing, retry after failed or interrupted tab loads, wrapping CH± and confirming the active channel in Recent; favorites filter, page-edge focus, metadata focus retention, max twelve records, no decoder while browsing; real indexed M3U favorite order across pages, hidden count and gap-free pages, restored channels, encrypted bounded history, source isolation, previous key and success callback deduplication; CH+ across pages using owned unreachable loopback streams. Synthetic demo only.");
    }catch(Throwable failure){result.putString("phase",phase);result.putString("error",android.util.Log.getStackTraceString(failure));}finally{if(activity!=null)ui(()->{if(player!=null)player.pause();if(host!=null)host.destroy();activity.finish();});if(sourcePrefs!=null)restore(sourcePrefs,sourceBefore);if(epgPrefs!=null)restore(epgPrefs,epgBefore);if(!seeded.isEmpty())new TvCatalogCache(c).removePrefix(seeded);
            if(fixtureProfile!=null)try{VelaWorkspace.select(c,previousProfile);VelaWorkspace.delete(c,fixtureProfile);}
            catch(java.io.IOException failure){if(!result.containsKey("error"))result.putString("error",android.util.Log.getStackTraceString(failure));}
        }finish(result.containsKey("error")?1:-1,result);}
    void restore(SharedPreferences prefs,Map<String,?> values){SharedPreferences.Editor edit=prefs.edit().clear();for(Map.Entry<String,?> entry:values.entrySet()){Object v=entry.getValue();String k=entry.getKey();if(v instanceof String)edit.putString(k,(String)v);else if(v instanceof Boolean)edit.putBoolean(k,(Boolean)v);else if(v instanceof Integer)edit.putInt(k,(Integer)v);else if(v instanceof Long)edit.putLong(k,(Long)v);else if(v instanceof Set)edit.putStringSet(k,new HashSet<>((Set<String>)v));}edit.commit();}
    Object quietField(Object o,String name){try{return field(o,name);}catch(Exception e){throw new RuntimeException(e);}}
}
