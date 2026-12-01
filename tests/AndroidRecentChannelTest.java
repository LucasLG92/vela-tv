package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Reopens a real Apps shortcut beyond the first search page, using owned synthetic streams. */
public final class AndroidRecentChannelTest extends Instrumentation {
    private Context context;private HomeActivity activity;private String profile,previous,language,phase="setup",source,otherSource;
    interface Ready {boolean value()throws Exception;}
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Field f=t.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    void call(Object o,String name,Class<?>[] types,Object... args){try{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(o,args);}catch(Exception e){throw new RuntimeException(e);}}
    void ui(Runnable task){Throwable[] error={null};runOnMainSync(()->{try{task.run();}catch(Throwable e){error[0]=e;}});waitForIdleSync();if(error[0]!=null)throw new AssertionError(error[0]);}
    void await(Ready ready)throws Exception{long end=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(ready.value())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    View action(View root){if(root instanceof VelaRecentActivity.Card)return root;if(root instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)root).getChildCount();i++){View found=action(((android.view.ViewGroup)root).getChildAt(i));if(found!=null)return found;}return null;}
    void openApps(Object home){ui(()->call(home,"showApps",new Class[]{View.class},activity.getCurrentFocus()));}
    void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    void keyImmediately(HomeLiveTvView tv,int code){
        tv.onKey(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        tv.onKey(new KeyEvent(KeyEvent.ACTION_UP,code));
    }
    void backToChannels(HomeLiveTvView tv)throws Exception{
        for(int i=0;i<4&&field(tv,"player")!=null;i++)key(KeyEvent.KEYCODE_BACK);
        await(()->field(tv,"player")==null&&!(Boolean)field(tv,"loading"));
    }
    void checkGuide(HomeLiveTvView tv,String group,int page,int total,String id)throws Exception{
        check(group.equals(field(tv,"group"))&&group.equals(field(tv,"displayedGroup")),"Wrong category on return");
        check((Integer)field(tv,"total")==total&&(Integer)field(tv,"page")==page,"Wrong catalog page or total on return");
        List<LiveTvData.Channel> visible=(List<LiveTvData.Channel>)field(tv,"guideChannels");
        TvTimelineView timeline=(TvTimelineView)field(tv,"timeline");
        check(timeline.hasFocus()&&visible.get((Integer)field(timeline,"row")).id.equals(id),"Guide focus did not follow "+id);
        check(((LiveTvData.Channel)field(tv,"selected")).id.equals(id),"Guide selected another channel");
        String scope=LiveTvData.hash(source);
        check(group.equals(LiveTvData.prefs(context).getString("tv-group-"+scope,""))
                &&LiveTvData.prefs(context).getInt("tv-page-"+scope,-1)==page
                &&id.equals(LiveTvData.prefs(context).getString("last-"+scope,"")),"Saved position mixes categories or pages");
    }
    void chooseRow(LiveTvPlayer player,int index,String expected)throws Exception{
        android.widget.ListView list=(android.widget.ListView)field(player,"quickList");
        ui(()->{list.requestFocus();list.setSelection(index);});
        await(()->list.hasFocus()&&list.getSelectedItemPosition()==index);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->player.selected.id.equals(expected));
    }
    void returnNavigation(HomeLiveTvView tv,LiveTvData.Channel anchor,M3uClient client)throws Exception{
        phase="return-from-Apps-shortcut";
        backToChannels(tv);
        checkGuide(tv,"@all",1,31,anchor.id);
        check(((List<?>)field(tv,"channels")).size()==12&&((List<?>)field(tv,"groups")).size()>3,"Direct tune discarded the channel page or provider categories");

        List<LiveTvData.Channel> first=client.page(null,"",null,0).channels;
        TvPersonalization history=new TvPersonalization(context,source);
        for(LiveTvData.Channel ch:first.subList(0,2)){history.played(TvChannelLibrary.key(ch),ch.name);TvChannelLibrary.remember(context,source,ch);}
        phase="immediate-Back-from-search";
        LiveTvData.Channel nearby=client.page(null,"",null,1).channels.get(7);
        ui(()->{tv.openSearch(nearby);keyImmediately(tv,KeyEvent.KEYCODE_BACK);});
        await(()->field(tv,"player")==null&&!(Boolean)field(tv,"loading"));
        checkGuide(tv,"@all",1,31,nearby.id);

        phase="previous-channel-cancelled-by-Back";
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        ui(()->{keyImmediately(tv,KeyEvent.KEYCODE_LAST_CHANNEL);keyImmediately(tv,KeyEvent.KEYCODE_BACK);});
        java.util.concurrent.ThreadPoolExecutor worker=(java.util.concurrent.ThreadPoolExecutor)field(tv,"io");
        await(()->worker.getActiveCount()==0&&worker.getQueue().isEmpty());
        waitForIdleSync();
        check(field(tv,"player")==null,"A late previous-channel request reopened playback");
        checkGuide(tv,"@all",1,31,nearby.id);

        phase="return-from-previous-channel";
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        key(KeyEvent.KEYCODE_LAST_CHANNEL);
        await(()->((LiveTvPlayer)field(tv,"player")).selected.id.equals(first.get(1).id));
        backToChannels(tv);
        checkGuide(tv,TvChannelLibrary.RECENT,0,2,first.get(1).id);

        phase="return-from-drawer-page";
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        LiveTvPlayer player=(LiveTvPlayer)field(tv,"player");
        check(player.pickerRecent&&!player.pickerFavorites,"Recent guide and player pill disagree");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        View all=(View)field(player,"quickAll"),next=(View)field(player,"quickNext");
        ui(all::performClick);
        await(()->player.pickerTotal==31&&player.pickerPage==0);
        ui(next::performClick);
        await(()->player.pickerTotal==31&&player.pickerPage==1);
        chooseRow(player,8,anchor.id);
        backToChannels(tv);
        checkGuide(tv,"@all",1,31,anchor.id);

        phase="confirm-current-channel-in-another-list";
        LiveTvData.toggle(context,source,anchor.id);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        LiveTvPlayer samePlayer=(LiveTvPlayer)field(tv,"player");
        LiveTvData.Channel playing=samePlayer.selected;
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        View favorites=(View)field(samePlayer,"quickFavorites");
        ui(favorites::performClick);
        await(()->samePlayer.pickerTotal==1&&samePlayer.pickerFavorites);
        check(samePlayer.pickerChannels.get(0)!=playing,"Fixture must resolve a separate catalog record");
        chooseRow(samePlayer,0,anchor.id);
        check(field(tv,"player")==samePlayer&&samePlayer.selected==playing,"Confirming the live row retuned the player");
        backToChannels(tv);
        checkGuide(tv,"@favorites",0,1,anchor.id);
    }
    void switchSource(HomeLiveTvView tv,M3uClient client)throws Exception{
        phase="source-change-with-player-open";
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        ui(tv::pause);
        client.configure("https://vela-fixture.invalid/other-channel-list.m3u","",false);
        otherSource=M3uClient.identity(context);
        LiveTvData.Channel other=new LiveTvData.Channel("other","Other channel","Other group","",Collections.singletonList("http://127.0.0.1:9/never-play/other.ts"));
        try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(otherSource)){writer.add(other,false);writer.commit("{\"headersVersion\":1}");}
        ui(()->{tv.resume();try{
            check(field(tv,"player")==null&&((List<?>)field(tv,"channels")).isEmpty()
                    &&((List<?>)field(tv,"guideChannels")).isEmpty(),"Old source remained visible while the new source loaded");
        }catch(Exception e){throw new RuntimeException(e);}});
        await(()->!(Boolean)field(tv,"loading"));
        check(otherSource.equals(field(tv,"source"))&&(Integer)field(tv,"total")==1
                &&((LiveTvData.Channel)field(tv,"selected")).id.equals(other.id),"New source returned old channels");
    }
    void appHistory() throws Exception {
        phase="profile-app-history";
        SharedPreferences prefs=VelaRecentActivity.prefs(context);
        String old="org.example.previous";
        org.json.JSONObject legacy=new org.json.JSONObject().put("kind","app").put("key",old)
                .put("title","Previously opened app").put("profile",profile);
        prefs.edit().putString("item",legacy.toString()).commit();
        check(VelaRecentActivity.apps(context).equals(Collections.singletonList(old)),"Upgrade lost the previous app");
        VelaRecentActivity.channel(context,"channel","Demo channel","antenna");
        check(VelaRecentActivity.apps(context).equals(Collections.singletonList(old)),"A channel replaced app history");

        List<String> expected=new ArrayList<>();
        for(int i=0;i<VelaRecentActivity.MAX_APPS+3;i++){
            String pkg="org.example.app"+i;
            VelaRecentActivity.save(context,"app",pkg,"App "+i,"");
            expected.add(0,pkg);
        }
        expected=new ArrayList<>(expected.subList(0,VelaRecentActivity.MAX_APPS));
        check(expected.equals(VelaRecentActivity.apps(context)),"App history is unbounded or out of order");
        String reopened=expected.remove(4);
        expected.add(0,reopened);
        VelaRecentActivity.save(context,"app",reopened,"Reopened","");
        check(expected.equals(VelaRecentActivity.apps(context)),"Reopening an app duplicated it or discarded earlier apps");
        check(VelaRecentActivity.appIntent(context,reopened)==null,"Uninstalled app resolved to another package");

        List<LiteCatalog.App> installed=LiteCatalog.apps(context);
        check(!installed.isEmpty(),"Fixture needs an external launcher app");
        Intent direct=installed.get(0).intent();
        String pkg=direct.getComponent().getPackageName();
        VelaRecentActivity.launched(context,new Intent(direct).setAction(Intent.ACTION_VIEW)
                .setData(android.net.Uri.parse("content://android.media.tv/channel/18")));
        VelaRecentActivity.launched(context,new Intent(direct).putExtra("ItemId","fictional-title"));
        VelaRecentActivity.launched(context,new Intent(Intent.ACTION_MAIN));
        VelaRecentActivity.launched(context,new Intent(context,HomeActivity.class).setAction(Intent.ACTION_MAIN));
        check(expected.equals(VelaRecentActivity.apps(context)),"A channel, title, chooser or Vela was counted as an app");
        VelaRecentActivity.launched(context,direct);
        Intent resolved=VelaRecentActivity.appIntent(context,pkg);
        check(resolved!=null && pkg.equals(resolved.getComponent().getPackageName()),"App resolution changed package");
        check(pkg.equals(VelaRecentActivity.apps(context).get(0)),"Direct launch was not recorded");
        check(!VelaWorkspace.snapshot(context).getJSONObject("settings").has("vela-last-activity"),"App history reached portable settings");

        String other=VelaWorkspace.create(context,"Other recent apps");
        try {
            VelaWorkspace.select(context,other);
            check(VelaRecentActivity.apps(context).isEmpty(),"App history crossed profiles");
            VelaRecentActivity.clearApps(context);
        } finally {
            VelaWorkspace.select(context,profile);
            VelaWorkspace.delete(context,other);
        }
        check(pkg.equals(VelaRecentActivity.apps(context).get(0)),"Clearing another profile affected this one");
        VelaRecentActivity.clearApps(context);
        check(VelaRecentActivity.apps(context).isEmpty() && VelaRecentActivity.read(context).length()==0,"Cleared app remained accessible");
        for(String kind:new String[]{"channel","hdmi"}) {
            VelaRecentActivity.save(context,"app",old,"Example","");
            VelaRecentActivity.save(context,kind,"example","Example","");
            VelaRecentActivity.clearApps(context);
            check(VelaRecentActivity.apps(context).isEmpty() && kind.equals(VelaRecentActivity.read(context).optString("kind")),
                    "Clearing apps lost the last "+kind+" or revived history");
        }
    }

    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();Map<String,?> before=new HashMap<>(LiveTvData.prefs(context).getAll());try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}
        setInTouchMode(false);RefinementHttp.install(url->null);language=L10n.choice();previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Recent Demo");VelaWorkspace.select(context,profile);L10n.choose(context,"en");Ui.init(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();
        appHistory();
        M3uClient client=new M3uClient(context);client.configure("https://vela-fixture.invalid/recent-channels.m3u","",false);source=M3uClient.identity(context);
        LiveTvData.Channel target=new LiveTvData.Channel("recent-target","[ES] Canal Demo FHD","Demo","",Collections.singletonList("http://127.0.0.1:9/never-play/target.ts"));
        try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(source)){for(int i=1;i<=30;i++)writer.add(new LiveTvData.Channel("recent-"+i,"[ES] Canal Demo "+i+" HD","Demo","",Collections.singletonList("http://127.0.0.1:9/never-play/"+i+".ts")),false);writer.add(target,false);writer.commit("{}");}
        String title=TvChannelNames.display(target.name);check(client.page(null,title,null,0).total==31,"Fixture must span multiple pages of similarly named channels");
        check(client.page(null,title,null,0).channels.get(0).id.equals(target.id),"Exact channel match was buried behind partial names");
        check(client.page(null,"CanalDemo",null,0).total==1,"Formatting differences prevented the canonical channel match");
        Set<String> pageIds=new HashSet<>();for(int p=0;p<3;p++)for(LiveTvData.Channel ch:client.page(null,title,null,p).channels)check(pageIds.add(ch.id),"Exact-first search repeated a channel across pages");check(pageIds.size()==31,"Exact-first search lost channels between pages");
        TvPersonalization order=new TvPersonalization(context,source);order.order(Arrays.asList(TvChannelLibrary.key(client.page(null,title,null,1).channels.get(0)),TvChannelLibrary.key(target)));Set<String> chosen=new LinkedHashSet<>(Arrays.asList("recent-1",target.id));check(client.page(null,title,chosen,0).channels.get(0).id.equals(target.id),"Favourite search ordering or SQL bind positions failed");
        CancellationSignal cancelled=new CancellationSignal();cancelled.cancel();boolean stopped=false;try{new TvCatalogCache(context).page(source,null,title,null,0,cancelled);}catch(OperationCanceledException expected){stopped=true;}check(stopped,"Cancelled search still queried the catalogue");
        // Legacy reference with no shortlist: reproduces the original identity-vs-search bug.
        LiveTvData.Channel anchor=client.page(null,"",null,1).channels.get(8);
        LiveTvData.guideView(context,true);
        String scope=LiveTvData.hash(source);
        LiveTvData.prefs(context).edit().putString("tv-group-"+scope,"@all").putInt("tv-page-"+scope,1)
                .putString("last-"+scope,anchor.id).commit();
        VelaRecentActivity.channel(context,target.id,title,source);
        activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Object home=field(activity,"home");phase="actual-recent-shortcut";openApps(home);await(()->action(activity.getWindow().getDecorView())!=null);
        android.widget.GridView grid=(android.widget.GridView)field(field(field(home,"panels"),"screen"),"grid");await(()->grid.getCount()>0&&grid.getChildCount()>0);
        View shortcut=action(activity.getWindow().getDecorView());ui(shortcut::requestFocus);await(()->activity.hasWindowFocus()&&shortcut.hasFocus());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(home,"liveTv")!=null&&field(field(home,"liveTv"),"player")!=null);Object player=field(field(home,"liveTv"),"player");check(((LiveTvData.Channel)field(player,"selected")).id.equals(target.id),"Shortcut opened another channel or failed to open the player");
        check(TvChannelLibrary.resolveActivity(context,source,target.id,"A different channel")==null,"Reused channel ID ignored the original title");
        HomeLiveTvView tv=(HomeLiveTvView)field(home,"liveTv");
        returnNavigation(tv,anchor,client);
        phase="bounded-history-variants-and-visibility";new TvPersonalization(context,source).played(TvChannelLibrary.key(target),title);TvChannelLibrary.remember(context,source,target);
        LiveTvData.Channel replacement=new LiveTvData.Channel("recent-replacement","[ES] Canal Demo HD","Demo","",Collections.singletonList("http://127.0.0.1:9/never-play/replacement.ts"));
        try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(source)){writer.add(replacement,false);writer.commit("{}");}
        check(TvChannelLibrary.resolveActivity(context,source,target.id,title).id.equals(replacement.id),"Channel family did not recover after its quality/ID changed");
        TvPersonalization personal=new TvPersonalization(context,source);personal.hide(TvChannelLibrary.key(target),title,true);check(TvChannelLibrary.resolveActivity(context,source,target.id,title)==null,"Hidden channel reopened from the shortcut");personal.hide(TvChannelLibrary.key(target),title,false);
        check(TvChannelLibrary.resolveActivity(context,"another-source",target.id,title)==null,"Activity crossed source scope");
        phase="xtream-category-cache";String xc="xtream:owned-demo",prefix="xc:owned-demo:7";try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(prefix)){writer.add(target,false);writer.add(replacement,false);writer.commit("{}");}
        check(new TvCatalogCache(context).resolveHistory(xc,target.id,"")!=null,"Xtream category-only cache could not resolve an exact identity");check(new TvCatalogCache(context).page(xc,null,"CanalDemo",null,0).total==1,"Cached Xtream category search did not group its channel family");check(new TvCatalogCache(context).resolveHistory("xtream:other-demo",target.id,"")==null,"Xtream account scopes crossed");new TvCatalogCache(context).remove(prefix);
        switchSource(tv,client);
        result.putString("result","PASS real remote Back restores the visited page, complete recent list and drawer selection; source change drops old rows. Apps Recent activity OK opens the correct channel beyond 30 similar titles; legacy references without history, changed quality IDs, hidden/source checks and bounded Xtream category-cache resolution. Owned emulator and unreachable loopback streams only.");
    }catch(Throwable error){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(error));}finally{try{if(activity!=null)ui(activity::finish);if(otherSource!=null)new TvCatalogCache(context).remove(otherSource);if(source!=null)new TvCatalogCache(context).remove(source);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(language!=null)L10n.choose(context,language);SharedPreferences.Editor edit=LiveTvData.prefs(context).edit().clear();for(Map.Entry<String,?> e:before.entrySet()){Object v=e.getValue();if(v instanceof String)edit.putString(e.getKey(),(String)v);else if(v instanceof Boolean)edit.putBoolean(e.getKey(),(Boolean)v);else if(v instanceof Integer)edit.putInt(e.getKey(),(Integer)v);else if(v instanceof Long)edit.putLong(e.getKey(),(Long)v);else if(v instanceof Float)edit.putFloat(e.getKey(),(Float)v);else if(v instanceof Set)edit.putStringSet(e.getKey(),new HashSet<>((Set<String>)v));}edit.commit();}catch(Exception ignored){}}
        finish(result.containsKey("error")?1:-1,result);
    }
}
