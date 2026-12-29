package tv.vela.launcher;

import android.app.*;import android.content.*;import android.graphics.*;import android.os.*;import android.view.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;

/** Integrated live TV checks and publication captures on a clean emulator: actual public channels, original logos and current XMLTV. */
public final class AndroidHomeLiveTvTest extends Instrumentation {
    private void browseThenReturn(TvTimelineView timeline){
        ui(()->{timeline.requestFocus();timeline.cursor(TvTimelineView.present(System.currentTimeMillis()/1000)+TvTimelineView.SECONDS-1);});
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
    }
    private HomeActivity activity;private String phase="setup";private boolean captures=true,browseOnly;
    private Object get(Object target,String name)throws Exception{if(target instanceof ScreenActivity)target=((ScreenActivity)target).screen;for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    private Object unchecked(Object target,String name){try{return get(target,name);}catch(Exception e){throw new RuntimeException(e);}}
    private boolean shownText(View v,String text){if(!v.isShown())return false;if(v instanceof TextView&&((TextView)v).getText().toString().equals(text))return true;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)if(shownText(((ViewGroup)v).getChildAt(i),text))return true;return false;}
    private void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    interface Ready{boolean ready()throws Exception;}
    private void await(Ready ready,String why)throws Exception{long end=SystemClock.elapsedRealtime()+90000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(ready.ready())return;Thread.sleep(100);}throw new AssertionError(why);}
    private void click(View v){ui(v::requestFocus);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitForIdleSync();}
    private boolean identified(Object value){try{ImageView image=(ImageView)value;return image.isShown()&&image.getWidth()>0&&(image.getDrawable()!=null||!((String)get(image,"label")).isEmpty());}catch(Exception bad){return false;}}
    private void capture(Context c,String name)throws Exception{if(!captures)return;Thread.sleep(450);waitForIdleSync();Bitmap b=getUiAutomation().takeScreenshot();check(b!=null&&b.getWidth()==3840&&b.getHeight()==2160,"Native 4K screenshot missing");try(OutputStream out=new FileOutputStream(new File(c.getExternalFilesDir(null),name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}finally{b.recycle();}}
    private void press(int key){
        sendKeyDownUpSync(key);
        waitForIdleSync();
    }
    private Object decoder(LiveTvPlayer playback){
        return playback.dvr!=null?playback.dvr:playback.player;
    }
    private long videoProgress(LiveTvPlayer playback){
        long[] progress={0};
        runOnMainSync(()->progress[0]=playback.dvr!=null?playback.dvr.progress():playback.player.getCurrentPosition());
        return progress[0];
    }
    private void loadedGroup(HomeLiveTvView tv,String group)throws Exception{
        await(()->group.equals(get(tv,"group"))&&!(Boolean)get(tv,"loading")&&!(Boolean)get(tv,"categoryPending"),
                "Category did not finish loading: "+group);
    }
    private void pagedCategories(Context c,M3uClient client,CinemaHomeView home,List<View> side)throws Exception{
        String source=M3uClient.identity(c),key="favorites-"+LiveTvData.hash(source);
        LinkedHashSet<String> favorites=new LinkedHashSet<>();
        for(int page=0;page<2;page++)
            for(LiveTvData.Channel ch:client.page(null,"",null,page).channels)favorites.add(ch.id);
        check(favorites.size()==24,"Expected two complete pages of test favorites");
        LiveTvData.prefs(c).edit().putStringSet(key,favorites).putString("tv-group-"+LiveTvData.hash(source),"@favorites")
                .putInt("tv-page-"+LiveTvData.hash(source),0).commit();
        new TvPersonalization(c,source).clearRecent();
        LiveTvData.guideView(c,false);
        click(side.get(6));
        HomeLiveTvView tv=(HomeLiveTvView)get(home,"liveTv");
        loadedGroup(tv,"@favorites");
        List<View> cards=(List<View>)get(tv,"cards");
        ui(()->{
            cards.get(11).requestFocus();
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
            Object firstLoad=unchecked(tv,"catalogJob");
            long now=SystemClock.uptimeMillis();
            activity.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,1));
            check(unchecked(tv,"catalogJob")==firstLoad,"Holding Right restarted the pending page");
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
        });
        await(()->(Integer)get(tv,"page")==1&&!(Boolean)get(tv,"loading"),"Right did not reach page two");
        ui(()->cards.get(3).requestFocus());
        String original=((LiveTvData.Channel)get(tv,"selected")).id;
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(tv,TvChannelLibrary.RECENT);
        check(activity.getCurrentFocus()==get(tv,"emptyChannels"),"Empty Recent did not keep focus");
        press(KeyEvent.KEYCODE_DPAD_UP);
        loadedGroup(tv,"@favorites");
        check((Integer)get(tv,"page")==1&&original.equals(((LiveTvData.Channel)get(tv,"selected")).id)
                &&activity.getCurrentFocus()==cards.get(3),"Returning from Recent lost the page, channel or focus");

        ui(()->{
            for(int arrow:new int[]{KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_UP}){
                activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,arrow));
                activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,arrow));
            }
        });
        loadedGroup(tv,"@favorites");
        check((Integer)get(tv,"page")==1&&activity.getCurrentFocus()==cards.get(3),"A quick reversal lost the displayed page");

        LiveTvData.Channel recent=client.page(null,"",null,0).channels.get(0);
        TvChannelLibrary.remember(c,source,recent);
        new TvPersonalization(c,source).played(TvChannelLibrary.key(recent),recent.name);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(tv,TvChannelLibrary.RECENT);
        check(cards.size()==1,"Expected a one-channel Recent category");
        favorites.remove(recent.id);
        LiveTvData.prefs(c).edit().putStringSet(key,new LinkedHashSet<>(favorites)).commit();
        press(KeyEvent.KEYCODE_DPAD_UP);
        loadedGroup(tv,"@favorites");
        check(original.equals(((LiveTvData.Channel)get(tv,"selected")).id)&&activity.getCurrentFocus()==cards.get(2),
                "A moved favorite was replaced by its old neighbour");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(tv,TvChannelLibrary.RECENT);
        Set<String> small=new LinkedHashSet<>(new ArrayList<>(favorites).subList(0,2));
        LiveTvData.prefs(c).edit().putStringSet(key,small).commit();
        press(KeyEvent.KEYCODE_DPAD_UP);
        loadedGroup(tv,"@favorites");
        check((Integer)get(tv,"page")==0&&cards.size()==2&&activity.getCurrentFocus()==cards.get(1),
                "Shortened favorites did not clamp the saved page and column");

        new TvPersonalization(c,source).clearRecent();
        VelaLayout.save(c,VelaLayout.read(c).put("start",VelaLayout.TELEVISION));
        ui(()->check(home.openStart(),"Television Home did not open"));
        HomeLiveTvView start=(HomeLiveTvView)get(home,"liveTv");
        loadedGroup(start,"@favorites");
        List<View> homeCards=(List<View>)get(start,"cards");
        ui(()->homeCards.get(1).requestFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(start,TvChannelLibrary.RECENT);
        check(activity.getCurrentFocus()==get(start,"emptyChannels"),"Television Home rejected an explicit empty category");
        LiveTvData.prefs(c).edit().remove(key).commit();
        press(KeyEvent.KEYCODE_DPAD_UP);
        loadedGroup(start,"@favorites");
        check(((List<?>)get(start,"channels")).isEmpty(),"Explicit empty Favorites was unexpectedly replaced");
        click(side.get(6));
        ui(()->check(home.openStart(),"Television Home did not reopen"));
        HomeLiveTvView freshStart=(HomeLiveTvView)get(home,"liveTv");
        loadedGroup(freshStart,"@all");
        check(!((List<?>)get(freshStart,"channels")).isEmpty(),"Fresh Television Home did not fall back to All");
        sourcePositions(c,client,freshStart,key,favorites);
    }
    private void sourcePositions(Context c,M3uClient client,HomeLiveTvView tv,String key,Set<String> favorites)throws Exception{
        LiveTvData.prefs(c).edit().putStringSet(key,new LinkedHashSet<>(favorites)).commit();
        List<View> cards=(List<View>)get(tv,"cards");
        ui(()->cards.get(0).requestFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(tv,"@favorites");
        ui(()->cards.get(11).requestFocus());
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->(Integer)get(tv,"page")==1&&!(Boolean)get(tv,"loading"),"First source did not reach page two");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        loadedGroup(tv,TvChannelLibrary.RECENT);
        List<LiveTvData.Channel> sample=new ArrayList<>();
        for(int page=0;page<2;page++)sample.addAll(client.page(null,"",null,page).channels);
        ui(tv::pause);
        client.configure("https://example.invalid/paged-categories.m3u","",false);
        String source=M3uClient.identity(c);
        TvCatalogCache cache=new TvCatalogCache(c);
        try{
            try(TvCatalogCache.Writer writer=cache.writer(source)){
                for(LiveTvData.Channel channel:sample)writer.add(channel,false);
                writer.commit("{\"headersVersion\":1}");
            }
            ui(tv::resume);
            loadedGroup(tv,"@all");
            LiveTvData.prefs(c).edit().putStringSet("favorites-"+LiveTvData.hash(source),new LinkedHashSet<>(favorites)).commit();
            ui(()->cards.get(0).requestFocus());
            press(KeyEvent.KEYCODE_DPAD_DOWN);
            loadedGroup(tv,"@favorites");
            check((Integer)get(tv,"page")==0&&activity.getCurrentFocus()==cards.get(0),"New source inherited the old Favorites position");
        }finally{ui(tv::pause);cache.remove(source);}
    }
    private void enterProgrammeRows(HomeLiveTvView tv,TvTimelineView timeline)throws Exception{
        ListView categories=(ListView)get(tv,"categoryList");
        await(()->timeline.hasFocus()&&((Map<?,?>)get(timeline,"programmes")).size()>=4,
                "The saved programme did not receive focus after loading");
        ui(categories::requestFocus);
        check(categories.hasFocus()&&((View)get(tv,"categoryDrawer")).getAlpha()==1f,"Category drawer did not open");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.hasFocus(),"Right did not move from categories to the programme rows");
    }
    private void chooseView(Context c,HomeLiveTvView tv,boolean guide)throws Exception{
        SettingsActivity settings=(SettingsActivity)startActivitySync(new Intent(c,SettingsActivity.class).putExtra("page",22).putExtra("returnToCaller",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Object settingsView=get(settings,"view");check((Integer)get(settingsView,"page")==22,"TV Settings did not open");
        click(((List<View>)get(settingsView,"rows")).get(guide?0:1));check(LiveTvData.guideView(c)==guide,"Settings did not save chosen TV view");
        if(guide)capture(c,"05-ajustes-vista-tv");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);await(()->activity.hasWindowFocus()&&(Boolean)get(tv,"active")&&(Boolean)get(tv,"guideMode")==guide&&!(Boolean)get(tv,"loading"),"Chosen view not applied on returning from Settings");
    }
    private void restore(SharedPreferences p,Map<String,?> before){SharedPreferences.Editor e=p.edit().clear();for(Map.Entry<String,?> item:before.entrySet()){Object v=item.getValue();String k=item.getKey();if(v instanceof String)e.putString(k,(String)v);else if(v instanceof Integer)e.putInt(k,(Integer)v);else if(v instanceof Long)e.putLong(k,(Long)v);else if(v instanceof Float)e.putFloat(k,(Float)v);else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);else if(v instanceof Set)e.putStringSet(k,new HashSet<>((Set<String>)v));}e.commit();}
    public void onCreate(Bundle b){super.onCreate(b);captures=!"false".equals(b.getString("captures"));browseOnly="true".equals(b.getString("browse-only"));start();}
    public void onStart(){Bundle result=new Bundle();Context c=getTargetContext();Map<SharedPreferences,Map<String,?>> saved=new LinkedHashMap<>();try{
        check(TestEmulator.running(this),"Clean emulator required");check(!new PlexClient(c).connected()&&!new JellyfinClient(c).connected()&&!new XtreamClient(c).connected(),"Preview must not use personal accounts");Locale.setDefault(new Locale("es","ES"));L10n.choose(c,"es");Ui.init(c);
        for(SharedPreferences p:new SharedPreferences[]{VelaLayout.prefs(c),LiveTvData.prefs(c),Personalization.prefs(c),Visuals.prefs(c),AmbientWeather.prefs(c),Updates.prefs(c),c.getSharedPreferences("xmltv",0)})saved.put(p,new HashMap<>(p.getAll()));
        Personalization.complete(c);Updates.prefs(c).edit().putBoolean("automatic",false).putBoolean("download",false).commit();AmbientWeather.select(c,new AmbientWeather.Place("Reikiavik · Demo","",64.15,-21.94,"Atlantic/Reykjavik"));
        M3uClient client=new M3uClient(c);client.configure(LiveTvData.DEFAULT_M3U,"",false);client.refresh(false);XmlTvGuide xml=new XmlTvGuide(c);xml.configure(XmlTvGuide.DEFAULT_URL);
        Set<String> wanted=new HashSet<>(Arrays.asList("la1","la2","24h","clangeo","eltorotv","trece","teledeporte","telemadrid","realmadridtv","canalsurandalucia")),found=new HashSet<>(),favorites=new LinkedHashSet<>();for(int page=0;page<100&&found.size()<wanted.size();page++){TvCatalogCache.Page p=client.page(null,"",null,page);for(LiveTvData.Channel ch:p.channels){String name=TvChannelNames.match(ch.name);if(wanted.contains(name)&&found.add(name))favorites.add(ch.id);}if((page+1)*12>=p.total)break;}check(favorites.size()>=6,"Public channels unavailable");String source=M3uClient.identity(c);
        SharedPreferences channelPreferences=VelaWorkspace.channelPrefs(c,source);
        saved.put(channelPreferences,new HashMap<>(channelPreferences.getAll()));
        SharedPreferences history=VelaWorkspace.prefs(c,"tv-history-"+LiveTvData.hash(source));
        saved.put(history,new HashMap<>(history.getAll()));
        new TvPersonalization(c,source).clearRecent();
        LiveTvData.prefs(c).edit().putStringSet("favorites-"+LiveTvData.hash(source),favorites).putString("tv-group-"+LiveTvData.hash(source),"@favorites").putInt("tv-page-"+LiveTvData.hash(source),0).commit();xml.guide(client.page(null,"",favorites,0).channels);
        LiveTvData.prefs(c).edit().remove("tv-view").putBoolean("tv-timeline",false).commit();check(LiveTvData.guideView(c),"Existing installs did not default to Guide");
        phase="enter";activity=(HomeActivity)startActivitySync(new Intent(c,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));CinemaHomeView home=(CinemaHomeView)get(activity,"home");Object navigation=get(home,"sidebar"),clock=get(home,"headerStatus");List<View> side=(List<View>)get(home,"sideButtons");ui(()->side.get(0).requestFocus());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();check(side.get(6).hasFocus(),"Live TV is not immediately below Home");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();check(side.get(1).hasFocus(),"Movie navigation skipped after TV");click(side.get(6));await(()->get(home,"liveTv")!=null,"TV not attached to home");HomeLiveTvView tv=(HomeLiveTvView)get(home,"liveTv");await(()->!((List<?>)get(tv,"channels")).isEmpty()&&!(Boolean)get(tv,"loading")&&!(Boolean)get(tv,"guideLoading"),"Public TV did not load");check(activity.hasWindowFocus()&&get(home,"sidebar")==navigation&&get(home,"headerStatus")==clock,"TV launched another activity or replaced shared chrome");check(get(home,"heroBitmap")==null,"Hidden home artwork retained");check(get(tv,"player")==null,"TV autoplayed while browsing");
        check((Boolean)get(tv,"guideMode"),"Guide was not the default view");check(!shownText(tv,"⋯")&&!shownText(tv,"Guía")&&!shownText(tv,"Canales")&&!shownText(tv,"Abrir guía"),"View selector still present in TV interface");TvTimelineView timeline=(TvTimelineView)get(tv,"timeline");android.graphics.Rect guideHeader=new android.graphics.Rect(),discoverBounds=new android.graphics.Rect();timeline.getGlobalVisibleRect(guideHeader);((View)get(tv,"discoverAction")).getGlobalVisibleRect(discoverBounds);check(!android.graphics.Rect.intersects(guideHeader,discoverBounds),"Discovery action overlaps guide times");
        enterProgrammeRows(tv,timeline);
        phase="async-sidebar-focus";ui(()->{side.get(6).requestFocus();try{java.lang.reflect.Method render=tv.getClass().getDeclaredMethod("render",boolean.class);render.setAccessible(true);render.invoke(tv,true);}catch(Exception failure){throw new RuntimeException(failure);}});check(side.get(6).hasFocus(),"Late guide refresh stole sidebar focus");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();enterProgrammeRows(tv,timeline);
        check(((List<?>)get(tv,"cards")).isEmpty(),"Hidden channel cards allocated in Guide");
        check(timeline.getHeight()==TvTimelineView.HEADER+TvTimelineView.GUIDE_ROWS_HEIGHT&&(Integer)get(timeline,"rowHeight")==TvTimelineView.GUIDE_ROWS_HEIGHT/VelaReading.rows(c),"Guide rows do not fill the available height");
        Rect timelineBounds=new Rect(),detailBounds=new Rect();timeline.getGlobalVisibleRect(timelineBounds);((View)get(tv,"guideDetail")).getGlobalVisibleRect(detailBounds);check(detailBounds.bottom<timelineBounds.top,"Programme details overlap the guide");
        List<LiveTvData.Channel> visible=(List<LiveTvData.Channel>)get(tv,"guideChannels");Map<String,List<LiveTvData.Programme>> schedule=(Map<String,List<LiveTvData.Programme>>)get(timeline,"programmes");long now=System.currentTimeMillis()/1000;LiveTvData.Channel currentChannel=null;LiveTvData.Programme currentProgramme=null;
        for(LiveTvData.Channel ch:visible)for(LiveTvData.Programme p:schedule.getOrDefault(ch.id,Collections.emptyList()))if(currentChannel==null&&p.current(now)&&schedule.getOrDefault(ch.id,Collections.emptyList()).stream().anyMatch(next->next.start>=p.end&&next.start<TvTimelineView.present(now)+TvTimelineView.SECONDS)){currentChannel=ch;currentProgramme=p;}
        check(currentChannel!=null,"No current public EPG programme to check footer");LiveTvData.Channel current=currentChannel;LiveTvData.Programme currentP=currentProgramme;
        ui(()->{timeline.data(visible,schedule,(Long)unchecked(tv,"guideStart"),current,false);timeline.cursor(System.currentTimeMillis()/1000);});
        check(((TextView)get(tv,"guideDetail")).getText().toString().equals(currentP.title),"Footer does not describe selected programme");check(((TextView)get(tv,"guideStation")).getText().toString().contains(TvChannelNames.display(current.name)),"Footer channel missing");check(((VelaGuideHeader.Interval)get(get(tv,"guideHeader"),"progress")).getProgress()>0&&((TextView)get(tv,"guideStation")).getText().toString().contains("En emisión")&&((TextView)get(tv,"guideTiming")).getText().toString().startsWith("Queda"),"Current programme progress or remaining time missing");await(()->{ImageView image=(ImageView)get(tv,"detailLogo");return image.isShown()&&image.getWidth()>0&&(image.getDrawable()!=null||!((String)get(image,"label")).isEmpty());},"Selected channel has neither artwork nor its identity fallback");capture(c,"02-guia-integrada");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();await(()->timeline.programme()!=null&&timeline.programme().start>now,"Next public EPG programme unavailable");LiveTvData.Programme future=timeline.programme();capture(c,"08-proximos-programas");check(((VelaGuideHeader.Interval)get(get(tv,"guideHeader"),"progress")).getProgress()==0&&((TextView)get(tv,"guideTiming")).getText().toString().startsWith("Empieza en "),"Future programme countdown or progress was incorrect");
        ui(()->{timeline.data(visible,Collections.emptyMap(),(Long)unchecked(tv,"guideStart"),current,false);timeline.cursor(System.currentTimeMillis()/1000);});check(((View)get(get(tv,"guideHeader"),"progress")).getVisibility()==View.INVISIBLE&&((TextView)get(tv,"guideTiming")).getText().length()==0,"Missing EPG retained a stale progress or remaining time");
        browseThenReturn(timeline);check((Long)get(tv,"guideStart")==TvTimelineView.present(System.currentTimeMillis()/1000)&&timeline.hasFocus(),"Back did not reset and focus Guide");
        phase="channels-settings";chooseView(c,tv,false);List<View> cards=(List<View>)get(tv,"cards");check(cards.size()<=12&&!cards.isEmpty(),"Unbounded or missing channel views");check(cards.contains(activity.getCurrentFocus()),"Switching to Channels left the remote outside the channel row");check(((View)get(tv,"categoryViewport")).getVisibility()==View.GONE,"Categories unexpectedly visible in Channels");await(()->identified(get(tv,"heroLogo")),"Hero logo missing");await(()->((List<?>)get(tv,"logosOnScreen")).stream().filter(v->identified(v)).count()>=4,"Representative public channel logos missing");capture(c,"01-tv-integrada");ui(()->{try{Method m=HomeLiveTvView.class.getDeclaredMethod("sourcePicker");m.setAccessible(true);m.invoke(tv);}catch(Exception e){throw new RuntimeException(e);}});capture(c,"09-fuentes-tv");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();int capturedCards=cards.size();
        ui(()->cards.get(Math.min(2,cards.size()-1)).requestFocus());
        phase="categories";
        String originalChannel=((LiveTvData.Channel)get(tv,"selected")).id;
        String originalGroup=(String)get(tv,"group");
        int oldColumn=((List<?>)get(tv,"channels")).indexOf(get(tv,"selected"));
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
        await(()->TvChannelLibrary.RECENT.equals(get(tv,"group"))&&!(Boolean)get(tv,"loading")&&!(Boolean)get(tv,"categoryPending"),
                "Down did not switch from Favorites to Recent");
        check(((List<?>)get(tv,"channels")).isEmpty(),"Recent should be empty in the test profile");
        check(activity.getCurrentFocus()==get(tv,"emptyChannels"),"Focus left the empty category");
        capture(c,"04-tv-categoria-siguiente");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);waitForIdleSync();
        await(()->originalGroup.equals(get(tv,"group"))&&!(Boolean)get(tv,"loading"),"Up did not return to the previous list");
        check(((LiveTvData.Channel)get(tv,"selected")).id.equals(originalChannel),"Returning across an empty category lost the selected channel");
        check(((List<?>)get(tv,"cards")).get(oldColumn)==activity.getCurrentFocus(),"Returning across an empty category lost the focused card");
        ui(()->((List<View>)unchecked(tv,"cards")).get(0).requestFocus());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();check(side.get(6).hasFocus(),"Left did not enter shared navigation from Channels");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();check(((List<View>)get(tv,"cards")).contains(activity.getCurrentFocus()),"Right did not return to channels");
        phase="guide-settings";chooseView(c,tv,true);await(()->((Map<?,?>)get(timeline,"programmes")).size()>=4&&timeline.hasFocus(),"Settings Guide did not load");check(timeline.getChildCount()<=6,"Unbounded guide logos");await(()->((ListView)get(tv,"categoryList")).getChildCount()>0&&((View)get(tv,"categoryViewport")).getVisibility()==View.VISIBLE,"Guide category column not rendered");check(timeline.getWidth()==1658&&((View)get(tv,"categoryDrawer")).getAlpha()==0f,"Folded categories cover the programme guide");
        phase="category-clipping";List<TvCatalogCache.Group> realGroups=new ArrayList<>((List<TvCatalogCache.Group>)get(tv,"groups"));List<TvCatalogCache.Group> categoryGroupsRef=(List<TvCatalogCache.Group>)get(tv,"groups");ListView categories=(ListView)get(tv,"categoryList");BaseAdapter adapter=(BaseAdapter)get(tv,"categoryAdapter");FrameLayout viewport=(FrameLayout)get(tv,"categoryViewport");TextView help=(TextView)get(tv,"categoryHelp");ui(()->{categoryGroupsRef.clear();for(int i=0;i<180;i++)categoryGroupsRef.add(new TvCatalogCache.Group("clip-"+i,"Categoría de prueba "+i,0));adapter.notifyDataSetChanged();categories.requestFocus();categories.setSelection(0);});for(int i=0;i<42;i++){sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();check(viewport.getHeight()==VelaGuideHeader.Categories.LIST&&categories.getChildCount()<=12,"Category list expanded or retained excessive rows");Rect clip=new Rect(),footer=new Rect();viewport.getGlobalVisibleRect(clip);help.getGlobalVisibleRect(footer);check(clip.bottom<footer.top,"Categories overlap help");for(int j=0;j<categories.getChildCount();j++){Rect rowBounds=new Rect();if(categories.getChildAt(j).getGlobalVisibleRect(rowBounds))check(clip.contains(rowBounds),"Category row escaped viewport");}}check(categories.getFirstVisiblePosition()>0,"Long category list did not scroll");ui(()->{categoryGroupsRef.clear();categoryGroupsRef.addAll(realGroups);adapter.notifyDataSetChanged();categories.setSelection(1);timeline.requestFocus();});
        for(int i=0;i<4;i++)browseThenReturn(timeline);check(((List<?>)get(tv,"logosOnScreen")).size()<=6,"Guide logo references accumulate");
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();check(side.get(6).hasFocus(),"Back did not return to shared TV navigation");capture(c,"03-tv-barra-lateral");click(side.get(0));await(()->get(home,"liveTv")==null,"TV view not released on leaving");check(((ExecutorService)get(tv,"io")).isShutdown()&&get(tv,"logos")==null&&get(tv,"player")==null,"TV resources retained after returning Home");check(activity.hasWindowFocus()&&get(home,"sidebar")==navigation,"Home navigation replaced activity");
        if(!browseOnly){phase="playback";click(side.get(6));await(()->get(home,"liveTv")!=null,"TV did not reopen");HomeLiveTvView again=(HomeLiveTvView)get(home,"liveTv");await(()->!((List<?>)get(again,"channels")).isEmpty()&&!(Boolean)get(again,"loading"),"Reopened channels missing");check((Boolean)get(again,"guideMode"),"Explicit Guide preference not restored");await(()->((ListView)get(again,"categoryList")).hasFocus(),"Reopened guide did not focus its categories");
        ListView allCategories=(ListView)get(again,"categoryList");ui(()->{allCategories.requestFocus();allCategories.setSelection(0);});sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->get(again,"group").equals("@all")&&!(Boolean)get(again,"loading")&&!(Boolean)get(again,"guideLoading"),"All-channel list did not load");click((View)get(again,"timeline"));await(()->get(again,"player")!=null&&((LiveTvPlayer)get(again,"player")).rendered,"Integrated public broadcast did not decode");
        LiveTvPlayer playback=(LiveTvPlayer)get(again,"player");ui(()->{
            check((playback.dvr!=null)!=(playback.player!=null),"Expected one active playback engine");
            int width=playback.dvr!=null?playback.dvr.width():playback.player.getVideoWidth();
            check(playback.getParent()==home&&width>0,"Video is not in the Home host");
        });
        await(()->identified(get(playback,"channelLogo")),"Playback channel logo unavailable");
        check(get(again,"logos")==null,"Hidden browse logos retained while playing");
        VelaPlayerUi.Information info=(VelaPlayerUi.Information)get(playback,"panel");
        await(()->info.title.length()>0&&info.rail.getVisibility()==View.VISIBLE,"Playback programme metadata missing");
        check(!info.hasFocusable()&&!shownText(playback,"Canales")&&!shownText(playback,"Otra señal"),"Removed playback actions still appear");
        capture(c,"06-reproductor");
        phase="player-controls";
        await(()->((View)get(playback,"intro")).getVisibility()==View.GONE&&info.getVisibility()==View.GONE,"Live/quality or playback panel stayed permanently visible");
        Object playingDecoder=decoder(playback);
        String playingId=playback.selected.id;
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(((View)get(playback,"quickDrawer")).getVisibility()==View.VISIBLE&&decoder(playback)==playingDecoder,"Right did not open channels over the same decoder");
        ListView picker=(ListView)get(playback,"quickList");
        await(()->picker.getChildCount()>0&&!(Boolean)get(playback,"pickerLoading")&&!playback.pickerGuide.isEmpty(),"Channel picker did not load the visible schedule");
        check(picker.getChildCount()<=8&&playback.pickerChannels.size()<=12,"Channel picker inflated the whole catalog");
        int rowsWithTiming=0;
        for(int rowIndex=0;rowIndex<picker.getChildCount();rowIndex++){
            View row=picker.getChildAt(rowIndex);
            TextView remaining=(TextView)get(row,"remaining");
            LiveTvData.Channel ch=playback.pickerChannels.get(picker.getFirstVisiblePosition()+rowIndex);
            LiveTvData.Guide rowGuide=playback.pickerGuide.get(ch.id);
            long currentTime=System.currentTimeMillis()/1000;
            LiveTvData.Programme programme=rowGuide==null?null:rowGuide.current(currentTime);
            if(programme==null){
                check(remaining.getVisibility()==View.INVISIBLE&&remaining.length()==0,"Missing guide invented a remaining time");
            }else{
                check(remaining.getVisibility()==View.VISIBLE&&remaining.getText().toString().equals(LiveTvActivity.remainingText(programme.remainingMinutes(currentTime))),"Channel remaining time does not match EPG");
                rowsWithTiming++;
            }
        }
        check(rowsWithTiming>=3,"Channel picker is missing programme remaining times");
        long beforeBrowse=videoProgress(playback);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->{
            check(playback.selected.id.equals(playingId),"Browsing switched away from the playing channel");
            check(decoder(playback)==playingDecoder,"Browsing replaced the decoder");
            return videoProgress(playback)>beforeBrowse;
        },"Video stopped advancing while browsing channels");
        int focusBeforeTick=picker.getSelectedItemPosition();ui(()->{try{java.lang.reflect.Method tickMethod=HomeLiveTvView.class.getDeclaredMethod("updateProgrammes");tickMethod.setAccessible(true);tickMethod.invoke(again);}catch(Exception e){throw new RuntimeException(e);}});
        check(picker.getSelectedItemPosition()==focusBeforeTick&&decoder(playback)==playingDecoder,"Minute refresh moved channel focus or replaced decoder");
        capture(c,"07-canales-reproductor");
        click((View)get(playback,"quickNext"));
        await(()->playback.pickerPage==1&&!(Boolean)get(playback,"pickerLoading"),"Picker did not page through the indexed source");
        check(playback.pickerChannels.size()<=12&&decoder(playback)==playingDecoder&&playback.selected.id.equals(playingId),"Paging changed video or retained too many channels");
        click((View)get(playback,"quickPrevious"));
        await(()->playback.pickerPage==0&&!(Boolean)get(playback,"pickerLoading"),"Picker did not return to its previous page");
        press(KeyEvent.KEYCODE_BACK);
        check(get(again,"player")==playback&&decoder(playback)==playingDecoder&&((View)get(playback,"quickDrawer")).getVisibility()==View.GONE&&picker.getChildCount()==0,"Back exited playback instead of closing/releasing channel rows");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check(info.getVisibility()==View.VISIBLE&&((View)get(playback,"intro")).getVisibility()==View.GONE,"OK did not restore controls or repeated the introductory badges");
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        check(get(playback,"controls")!=null&&decoder(playback)==playingDecoder,"Left did not open persistent playback controls");
        capture(c,"10-controles-reproductor");
        press(KeyEvent.KEYCODE_MENU);
        check(get(playback,"controls")==null,"Menu did not toggle playback controls closed");
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        check(info.getVisibility()==View.VISIBLE&&get(playback,"controls")==null,"First Left did not open programme information");
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        check(get(playback,"controls")!=null,"Second Left did not reopen controls");
        press(KeyEvent.KEYCODE_BACK);
        check(get(playback,"controls")==null&&decoder(playback)==playingDecoder,"Back key release was swallowed by the playback host");
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        check(info.getVisibility()==View.VISIBLE,"Programme information did not reopen after closing controls");
        press(KeyEvent.KEYCODE_BACK);
        check(get(again,"player")==playback&&decoder(playback)==playingDecoder&&info.getVisibility()==View.GONE,"Back from information exited playback");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(picker.hasFocus(),"Right did not open picker while programme information was visible");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        int chosenIndex=picker.getSelectedItemPosition();
        String chosenId=playback.pickerChannels.get(chosenIndex).id;
        check(!chosenId.equals(playingId),"Picker did not move off the playing channel");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->playback.selected.id.equals(chosenId)&&playback.rendered,"OK did not change to the chosen public channel");
        check(get(again,"player")==playback&&decoder(playback)!=playingDecoder&&((View)get(playback,"quickDrawer")).getVisibility()==View.GONE,"Channel selection did not reuse the player or close the picker");
        press(KeyEvent.KEYCODE_BACK);
        check(get(again,"player")==playback&&decoder(playback)!=null&&info.getVisibility()==View.GONE,"First Back did not dismiss programme information");
        press(KeyEvent.KEYCODE_BACK);
        check(get(again,"player")==null&&!side.get(6).hasFocus()&&get(playback,"artwork")==null,"Back retained decoder/artwork or consumed twice");click(side.get(0));
        await(()->get(home,"liveTv")==null,"TV remained attached after playback");
        }
        phase="paged-categories";pagedCategories(c,client,home,side);
        result.putInt("channel_cards",capturedCards);result.putString("result","PASS local integrated TV preview: HomeActivity and shared sidebar/clock retained, actual public M3U channels and XMLTV, available original logos with an initials fallback, no autoplay, twelve-record page bound, integrated six-channel guide, bounded logo references, back to shared navigation and executor/logo release on return Home. Native public broadcast decoded in the Home host and Back released playback once. Category column only in Guide, full-width Channels, real Up/Down list switching with preserved channel column, Left/Right navigation and 180 recycled categories bounded above help verified. Settings-only Guide/Channels choice survives resume/reopen; all existing installs default to Guide, expanded programme rows, remote return to live, selected channel logo or initials fallback, live progress and future programme state verified. Live TV directly below Home verified with remote; actual playback logo/programme/progress, timed introductory quality and live badges, auto-hide, Right channel drawer, indexed page navigation without replacing decoder, Back dismiss, OK controls and real channel selection reusing the player verified. TV overflow removed, guide height expanded with Settings choice retained, no playback action buttons, EPG remaining times and minute refresh preserve channel focus verified. Native 4K captures when enabled; no personal accounts or locations.");
        if(browseOnly)result.putString("result","PASS real public catalogue and XMLTV browse-only UI: shared sidebar/header, current and future programme details, progress, original logos or legible identity fallbacks, category focus/clipping, settings-only view selection, source picker, bounded channel and logo views, remote navigation and resource release; no decoder or physical television used.");
    }catch(Throwable error){result.putString("error",phase+": "+android.util.Log.getStackTraceString(error));}finally{if(activity!=null)ui(activity::finish);for(Map.Entry<SharedPreferences,Map<String,?>> entry:saved.entrySet())restore(entry.getKey(),entry.getValue());}finish(result.containsKey("error")?1:-1,result);}
}
