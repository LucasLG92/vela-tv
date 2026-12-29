package tv.vela.launcher;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import android.app.*;import android.content.*;import android.graphics.*;import android.graphics.drawable.*;import android.os.*;import android.view.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.text.*;import java.util.*;

/** Deterministic native regressions. Reserved HTTPS fixture only; no account, live stream or physical TV. */
public final class AndroidTvRegressionTest extends Instrumentation {
    private Context context;private HomeActivity activity;private String previous,profile;private HomeLiveTvView tv;private final Map<String,String> checks=new LinkedHashMap<>();private byte[] red,blue;private Map<String,?> xmlPreferences;
    interface Step {void run()throws Exception;}interface Ready {boolean ready()throws Exception;}
    void check(boolean value,String why){if(!value)throw new AssertionError(why);}void ui(Runnable task){Throwable[] error={null};runOnMainSync(()->{try{task.run();}catch(Throwable e){error[0]=e;}});waitForIdleSync();if(error[0]!=null)throw new AssertionError(error[0]);}
    Object field(Object target,String name)throws Exception{for(Class<?> c=target.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException absent){}throw new NoSuchFieldException(name);}
    void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}void await(Ready test)throws Exception{long end=SystemClock.elapsedRealtime()+18000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(test.ready())return;Thread.sleep(60);}throw new AssertionError("Timed out awaiting fixture UI");}
    void runCase(String name,Step task){try{task.run();checks.put(name,"PASS");}catch(Throwable e){checks.put(name,"FAIL "+e);}}
    static byte[] png(int color)throws Exception{Bitmap b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);b.eraseColor(color);ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();return out.toByteArray();}
    static String stamp(long sec){SimpleDateFormat f=new SimpleDateFormat("yyyyMMddHHmmss Z",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date(sec*1000));}
    byte[] reply(java.net.URL url)throws Exception{if(url.getPath().equals("/original.png"))return red;if(url.getPath().equals("/corrected.png"))return blue;if(url.getPath().equals("/channels.m3u")){StringBuilder b=new StringBuilder("#EXTM3U\n");for(int i=1;i<=36;i++)b.append("#EXTINF:-1 tvg-id=\"demo").append(i).append("\" tvg-logo=\"https://vela-fixture.invalid/original.png\" group-title=\"Demo\",Canal Demo ").append(String.format(Locale.ROOT,"%02d",i)).append("\nhttps://vela-fixture.invalid/never-play/").append(i).append(".m3u8\n");return RefinementHttp.text(b.toString());}if(url.getPath().equals("/guide.xml")){long now=System.currentTimeMillis()/1000;StringBuilder b=new StringBuilder("<tv>");for(int i=1;i<=36;i++)b.append("<channel id='demo").append(i).append("'><display-name>Canal Demo ").append(String.format(Locale.ROOT,"%02d",i)).append("</display-name><icon src='https://vela-fixture.invalid/").append(i==2?"corrected.png":"original.png").append("'/></channel>");for(int i=1;i<=36;i++)if(i!=3)b.append("<programme channel='demo").append(i).append("' start='").append(stamp(now-1800)).append("' stop='").append(stamp(now+7200)).append("'><title>Programa Demo ").append(i).append("</title><category>Sports</category></programme>");return RefinementHttp.text(b.append("</tv>").toString());}return null;}
    TvTimelineView timeline()throws Exception{return (TvTimelineView)field(tv,"timeline");}int row()throws Exception{return (Integer)field(timeline(),"row");}List<LiveTvData.Channel> visible()throws Exception{return (List<LiveTvData.Channel>)field(tv,"guideChannels");}
    void emptyGuide()throws Exception{
        ListView categories=(ListView)field(tv,"categoryList");
        TextView detail=(TextView)field(tv,"guideDetail"),hint=(TextView)field(tv,"guideTiming");
        TvTimelineView grid=timeline();
        setInTouchMode(false);
        await(()->grid.programme()!=null);
        ui(()->{categories.requestFocus();categories.setSelection(0);});
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(categories.hasFocus()&&categories.getSelectedItemPosition()==1,"Down did not select Favorites");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->"@favorites".equals(field(tv,"displayedGroup"))&&!(Boolean)field(tv,"loading"));
        boolean emptyState=detail.getText().toString().equals(L10n.text("No favorites yet"))
                &&hint.getText().toString().equals(L10n.text("Hold OK on a channel to add a favorite."));
        boolean emptyFocus=categories.hasFocus()&&!grid.isShown()&&grid.getContentDescription()==null;
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(categories.hasFocus()&&categories.getSelectedItemPosition()==0,"Up did not select All channels");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->grid.hasFocus()&&grid.programme()!=null);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(grid.programme()==null,"Expected a channel without EPG");
        String before=grid.getContentDescription().toString();
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        String after=grid.getContentDescription().toString();
        boolean describedTime=!after.equals(before)&&after.contains(L10n.text("No programme information"));
        key(KeyEvent.KEYCODE_BACK);
        check(grid.hasFocus()&&grid.followsNow(),"Back from a gap did not restore live focus");
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(grid.programme()!=null,"Up did not return to a channel with listings");
        check(emptyState,"An empty Favourites list retained programme details or omitted the recovery hint");
        check(emptyFocus,"The empty guide retained its grid or moved category focus");
        check(describedTime,"Moving right over a guide gap did not describe the selected time");
    }
    void pageKey(int code){
        ui(()->{
            long at=SystemClock.uptimeMillis();
            check(activity.dispatchKeyEvent(new KeyEvent(at,at,KeyEvent.ACTION_DOWN,code,0)),"Page press escaped the guide");
            check(activity.dispatchKeyEvent(new KeyEvent(at,at+500,KeyEvent.ACTION_DOWN,code,1)),"Page repeat escaped the guide");
            check(activity.dispatchKeyEvent(new KeyEvent(at,at+800,KeyEvent.ACTION_UP,code,0)),"Page release escaped the guide");
        });
    }
    void paging()throws Exception{
        TvTimelineView timeline=timeline();
        ListView categories=(ListView)field(tv,"categoryList");
        await(()->!visible().isEmpty());
        check(field(tv,"channelRow")==null&&field(tv,"heroLogo")==null,"Guide built the hidden Channels controls");
        View firstLogo=timeline.getChildAt(0);
        ui(categories::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(timeline::hasFocus);
        int rows=VelaReading.rows(context);
        List<LiveTvData.Channel> page=(List<LiveTvData.Channel>)field(tv,"channels");
        pageKey(KeyEvent.KEYCODE_CHANNEL_DOWN);
        check(timeline.hasFocus()&&row()==0&&(Integer)field(tv,"guideOffset")==0,"CH- at the start escaped the guide");
        pageKey(KeyEvent.KEYCODE_CHANNEL_UP);
        check(row()==0&&(Integer)field(tv,"guideOffset")==rows&&!(Boolean)field(tv,"loading"),
                "CH+ should advance one screen even when held");
        check(firstLogo!=null&&timeline.getChildAt(0)==firstLogo&&timeline.getChildCount()==visible().size(),
                "CH+ rebuilt the guide logos or retained off-page slots");
        pageKey(KeyEvent.KEYCODE_PAGE_UP);
        check(row()==rows-1&&(Integer)field(tv,"guideOffset")==0&&timeline.followsNow(),"Page Up lost the live cursor");
        for(int i=1;i<rows;i++)key(KeyEvent.KEYCODE_DPAD_UP);
        for(int i=1;i<rows;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(row()==rows-1,"Did not reach the final visible channel");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->(Integer)field(tv,"guideOffset")==rows);
        check(row()==0&&((LiveTvData.Channel)field(tv,"selected")).id.equals(page.get(rows).id),"Next visible channel page kept its final row instead of its first");
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(()->(Integer)field(tv,"guideOffset")==0);
        check(row()==rows-1,"Previous visible page did not select its last channel");
        for(int i=rows;i<=12;i++)key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->(Integer)field(tv,"page")==1&&!(Boolean)field(tv,"loading"));
        check(row()==0,"Next catalog page did not select its first channel");
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(()->(Integer)field(tv,"page")==0&&!(Boolean)field(tv,"loading"));
        check(row()==visible().size()-1,"Previous catalog page did not select its final channel");
        Thread.sleep(300);
        check(row()==visible().size()-1,"Async guide completion changed the requested row");
        long browsed=timeline.cursorTime()+900;
        ui(()->timeline.cursor(browsed));
        pageKey(KeyEvent.KEYCODE_PAGE_DOWN);
        await(()->(Integer)field(tv,"page")==1&&!(Boolean)field(tv,"loading")&&!timeline.waiting());
        check(timeline.hasFocus()&&row()==0&&!timeline.followsNow()&&timeline.cursorTime()==browsed,
                "Page Down changed the selected time across catalogues");
        pageKey(KeyEvent.KEYCODE_CHANNEL_DOWN);
        await(()->(Integer)field(tv,"page")==0&&!(Boolean)field(tv,"loading")&&!timeline.waiting());
        check(row()==visible().size()-1&&timeline.cursorTime()==browsed&&!timeline.followsNow(),
                "CH- did not return to the last row at the browsed time");
        key(KeyEvent.KEYCODE_BACK);
        check(timeline.hasFocus()&&timeline.followsNow(),"Back did not resume live time after a page jump");
        checks.put("guide_page_keys","PASS");
    }
    void discovery()throws Exception{
        View origin=(View)field(tv,"origin"),organize=(View)field(tv,"organizeAction"),discover=(View)field(tv,"discoverAction");
        ui(origin::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(organize.hasFocus(),"Right from source did not reach Organize");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(discover.hasFocus(),"What to watch cannot be reached with the remote from the source controls");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(activity,"hub")!=null);
        check((Integer)field(field(activity,"hub"),"page")==8,"OK did not open What to watch in the shell");
        check(((View)field(activity,"hub")).hasFocus(),"What to watch opened without remote focus");
        // Returning resumes the TV catalogue. Keep its I/O pending until the remote reaches the header.
        ExecutorService workers=(ExecutorService)field(tv,"io");
        CountDownLatch occupied=new CountDownLatch(2),release=new CountDownLatch(1);
        for(int i=0;i<2;i++)workers.execute(()->{
            occupied.countDown();
            try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException stopped){Thread.currentThread().interrupt();}
        });
        View widgets=(View)field(field(activity,"home"),"headerStatus");
        try{
            check(occupied.await(5,TimeUnit.SECONDS),"Guide workers did not settle");
            key(KeyEvent.KEYCODE_BACK);
            await(()->field(activity,"hub")==null);
            check(discover.hasFocus(),"Back did not restore What to watch focus");
            check((Boolean)field(tv,"loading"),"Returning from What to watch did not begin a catalogue refresh");
            key(KeyEvent.KEYCODE_DPAD_UP);
            check(widgets.hasFocus(),"Up from What to watch did not reach the header");
        }finally{release.countDown();}
        await(()->!(Boolean)field(tv,"loading"));
        ui(()->check(widgets.hasFocus(),"The resumed catalogue moved header focus to "+activity.getCurrentFocus()));
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(discover.hasFocus(),"Down from the header did not return to What to watch");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)field(tv,"categoryList")).hasFocus(),"Down from What to watch did not reach guide categories");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(timeline().hasFocus(),"Right from categories did not reach the guide, category index "+
                ((ListView)field(tv,"categoryList")).getSelectedItemPosition()+", loading "+field(tv,"loading")+
                ", channels "+visible().size()+", focusable "+timeline().isFocusable());
        ui(()->{tv.pause();LiveTvData.guideView(context,false);tv.resume();});
        await(()->!(Boolean)field(tv,"loading")&&!((List<?>)field(tv,"cards")).isEmpty());
        ui(origin::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(discover.hasFocus(),"Channel view cannot reach What to watch");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)field(tv,"watch")).hasFocus(),"Channel view did not return to Watch now");
    }
    void channelPaging()throws Exception{
        List<View> cards=(List<View>)field(tv,"cards");
        check(cards.size()==12&&(Integer)field(tv,"page")==0,"Expected a full first page of channels");
        ui(()->cards.get(11).requestFocus());
        String last=((LiveTvData.Channel)field(tv,"selected")).id;
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->!(Boolean)field(tv,"loading"));
        check((Integer)field(tv,"page")==1&&cards.get(0).hasFocus(),"Right did not move from channel 12 to 13");
        String next=((LiveTvData.Channel)field(tv,"selected")).id;
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->!(Boolean)field(tv,"loading"));
        check((Integer)field(tv,"page")==0&&cards.get(11).hasFocus()&&last.equals(((LiveTvData.Channel)field(tv,"selected")).id),
                "Left from channel 13 did not return to channel 12");
        pageKey(KeyEvent.KEYCODE_CHANNEL_UP);
        await(()->!(Boolean)field(tv,"loading"));
        check((Integer)field(tv,"page")==1&&cards.get(0).hasFocus()&&next.equals(((LiveTvData.Channel)field(tv,"selected")).id),
                "Holding CH+ skipped channels or lost focus");
        pageKey(KeyEvent.KEYCODE_PAGE_UP);
        await(()->!(Boolean)field(tv,"loading"));
        check((Integer)field(tv,"page")==0&&cards.get(11).hasFocus(),"Page Up did not return to the last card");
        pageKey(KeyEvent.KEYCODE_CHANNEL_DOWN);
        check(cards.get(11).hasFocus()&&!(Boolean)field(tv,"loading"),"CH- at the start escaped or reloaded the page");
    }
    void channelRollover()throws Exception{
        Field guide=HomeLiveTvView.class.getDeclaredField("guide");
        guide.setAccessible(true);
        Method refresh=HomeLiveTvView.class.getDeclaredMethod("updateProgrammes");
        refresh.setAccessible(true);
        TextView title=(TextView)field(tv,"title"),upcoming=(TextView)field(tv,"nextShow");
        String id=((LiveTvData.Channel)field(tv,"selected")).id;
        ui(()->{
            try{
                Object saved=guide.get(tv);
                try{
                    long now=System.currentTimeMillis()/1000;
                    LiveTvData.Guide row=new LiveTvData.Guide();
                    guide.set(tv,Collections.singletonMap(id,row));
                    row.next=new LiveTvData.Programme(now+300,now+600,"Later");
                    refresh.invoke(tv);
                    check(upcoming.getText().toString().contains("Later"),"Upcoming programme disappeared");
                    row.next=new LiveTvData.Programme(now-60,now+300,"Already live");
                    refresh.invoke(tv);
                    check("Already live".contentEquals(title.getText())&&upcoming.length()==0,
                            "A programme that just started still appears under Up next");
                }finally{guide.set(tv,saved);refresh.invoke(tv);}
            }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        });
    }
    // A real guide screen, with a deterministic mix of short and long programmes.
    private void guideSample()throws Exception{
        ui(()->{tv.pause();LiveTvData.guideView(context,true);tv.resume();});
        await(()->!(Boolean)field(tv,"loading")&&!(Boolean)field(tv,"guideLoading")&&timeline().isShown()&&!visible().isEmpty());
        TvTimelineView grid=timeline();
        long live=System.currentTimeMillis()/1000,start=TvTimelineView.present(live);
        String[] channels={"Horizonte","Costa Norte","Índigo","Estadio","Prisma","Viaje Sur"};
        String[][] titles={{"Un planeta vivo","El tiempo","Rutas del mundo","Naturaleza salvaje"},
                {"Noticias al día","Desconexión regional","El mapa del tiempo","La entrevista"},
                {"Cine en familia","Flash","Música en directo","La gran aventura"},
                {"La jornada","Resumen de la liga","El partido","Zona mixta"},
                {"Cocina en casa","Arte","Jardines","La casa del lago"},
                {"Islas del mundo","Cultura","Mareas","Paisajes del norte"}};
        int[][] lengths={{55,15,45},{35,10,15},{90,15,40},{50,10,95},{40,15,35},{75,15,10}};
        List<LiveTvData.Channel> lineup=new ArrayList<>();
        Map<String,List<LiveTvData.Programme>> listings=new LinkedHashMap<>();
        for(int i=0;i<channels.length;i++){
            LiveTvData.Channel station=new LiveTvData.Channel("sample-"+i,channels[i],"Demo","",Collections.emptyList());
            lineup.add(station);
            List<LiveTvData.Programme> shows=new ArrayList<>();
            long at=start;
            for(int j=0;j<4;j++){
                long end=j<3?at+lengths[i][j]*60:start+TvTimelineView.SECONDS;
                shows.add(new LiveTvData.Programme(at,end,titles[i][j],
                        i==0&&j==0?"Del litoral a las cumbres, seguimos la vida de las especies que habitan la península ibérica.":""));
                at=end;
            }
            listings.put(station.id,shows);
        }
        ui(()->{
            grid.favorites(new HashSet<>(Arrays.asList("sample-1","sample-5")));
            grid.data(lineup,listings,start,lineup.get(0),false);
            grid.followNow(live);
            grid.requestFocus();
            for(int i=0;i<grid.getChildCount()&&i<channels.length;i++){
                LiveTvLogos.LogoView logo=(LiveTvLogos.LogoView)grid.getChildAt(i);
                logo.setImageDrawable(null);logo.label(channels[i]);
            }
        });
        SystemClock.sleep(500);waitForIdleSync();
        Bitmap b=getUiAutomation().takeScreenshot();
        check(b!=null,"Guide screenshot unavailable");
        try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"guide-short.png"))){
            check(b.compress(Bitmap.CompressFormat.PNG,100,out),"Cannot save guide screenshot");
        }finally{b.recycle();}
    }
    int color(ImageView v){return v.getDrawable() instanceof BitmapDrawable?((BitmapDrawable)v.getDrawable()).getBitmap().getPixel(20,20):0;}
    void logos()throws Exception{LiveTvData.Channel ch=new M3uClient(context).page(null,"",null,0).channels.get(0);LiveTvLogos[] loader={null};ImageView[] view={null};try{ui(()->{loader[0]=new LiveTvLogos(context);view[0]=new LiveTvLogos.LogoView(context,ch.name);loader[0].load(ch,view[0]);});await(()->color(view[0])==Color.RED);VelaGuideFix.set(context,ch.name,"demo2",0);ui(()->loader[0].load(ch,view[0]));await(()->color(view[0])==Color.BLUE);check(new XmlTvGuide(context).guide(Collections.singletonList(ch)).get(ch.id).now.title.equals("Programa Demo 2"),"Corrected logo and programme identity disagree");VelaGuideFix.reset(context,ch.name);ui(()->loader[0].load(ch,view[0]));await(()->color(view[0])==Color.RED);check(((android.util.LruCache<?,?>)field(loader[0],"cache")).size()<=768,"Logo cache budget changed");}finally{VelaGuideFix.reset(context,ch.name);if(loader[0]!=null)ui(loader[0]::close);}}
    private void checkExtInfNames()throws Exception{
        String list="#EXTM3U\n"
                +"#EXTINF:-1 tvg-id=\"regional\" tvg-name=\"Radio, Norte\" group-title=\"Radio\",\nhttps://radio.invalid/norte\n"
                +"#EXTINF:-1 tvg-name=\"Other name\" group-title=\"Radio\",Magazine, tvg-id=\"Especial\"\nhttps://radio.invalid/magazine\n";
        TvCatalogCache store=new TvCatalogCache(context);
        String source="test-extinf-names";
        try{
            try(TvCatalogCache.Writer writer=store.writer(source)){
                M3uClient.parse(new StringReader(list),false,writer);
                writer.commit("{}");
            }
            List<LiveTvData.Channel> channels=store.page(source,"Radio","",null,0).channels;
            check(channels.size()==2,"M3U dropped an entry with tvg-name and an empty display title");
            LiveTvData.Channel regional=channels.get(0),magazine=channels.get(1);
            check(regional.name.equals("Radio, Norte")&&regional.epgId.equals("regional"),"Quoted tvg-name or guide identity lost");
            check(magazine.name.equals("Magazine, tvg-id=\"Especial\"")&&magazine.epgId.isEmpty(),"Display title was interpreted as M3U attributes");
        }finally{store.remove(source);}
    }
    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();String oldMode=VelaEdition.prefs(context).getString("mode","");try{try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}xmlPreferences=new HashMap<>(context.getSharedPreferences("xmltv",0).getAll());previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"TV Fix "+SystemClock.elapsedRealtime());VelaWorkspace.select(context,profile);VelaEdition.select(context,"full");L10n.choose(context,"es");Ui.init(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();red=png(Color.RED);blue=png(Color.BLUE);RefinementHttp.install(this::reply);new M3uClient(context).configure("https://vela-fixture.invalid/channels.m3u","https://vela-fixture.invalid/guide.xml",false);new M3uClient(context).refresh(false);new XmlTvGuide(context).configure("https://vela-fixture.invalid/guide.xml");new XmlTvGuide(context).guide(new M3uClient(context).page(null,"",null,0).channels);LiveTvData.guideView(context,true);activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Object home=field(activity,"home");ui(()->{try{((List<View>)field(home,"sideButtons")).get(6).performClick();}catch(Exception e){throw new RuntimeException(e);}});await(()->field(home,"liveTv")!=null);tv=(HomeLiveTvView)field(home,"liveTv");await(()->!(Boolean)field(tv,"loading")&&!(Boolean)field(tv,"guideLoading"));runCase("extinf_names",this::checkExtInfNames);runCase("empty_guide",this::emptyGuide);runCase("paging",this::paging);runCase("discovery_remote",this::discovery);runCase("channel_paging",this::channelPaging);runCase("channel_rollover",this::channelRollover);runCase("corrected_logo",this::logos);guideSample();for(Map.Entry<String,String> item:checks.entrySet())result.putString(item.getKey(),item.getValue());}catch(Throwable e){result.putString("error",android.util.Log.getStackTraceString(e));}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);if(oldMode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,oldMode);}if(xmlPreferences!=null){SharedPreferences.Editor edit=context.getSharedPreferences("xmltv",0).edit().clear();for(Map.Entry<String,?> entry:xmlPreferences.entrySet()){Object v=entry.getValue();if(v instanceof String)edit.putString(entry.getKey(),(String)v);else if(v instanceof Boolean)edit.putBoolean(entry.getKey(),(Boolean)v);else if(v instanceof Long)edit.putLong(entry.getKey(),(Long)v);else if(v instanceof Integer)edit.putInt(entry.getKey(),(Integer)v);}edit.commit();}}catch(Exception ignored){}}boolean ok=!result.containsKey("error")&&checks.size()==8;for(String value:checks.values())ok&=value.equals("PASS");result.putString("result",ok?"PASS channel row page keys, channel 12 to 13 and back, Up next rollover, native channel paging in both directions and across catalog pages, async guide completion, actual remote What to watch activation/return, corrected EPG logo precedence/cache reset and original-logo restoration. Fixture only; no playback or personal credentials.":"FAIL native TV regressions");finish(ok?-1:1,result);}
}
