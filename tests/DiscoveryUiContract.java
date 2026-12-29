package tv.vela.launcher;

import android.app.*;import android.content.*;import android.graphics.*;import android.graphics.drawable.BitmapDrawable;import android.os.*;import android.view.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.atomic.AtomicInteger;

/** Both real shells plus one bounded, account-free programme fixture; no physical TV or network. */
public abstract class DiscoveryUiContract extends Instrumentation {
    protected Context context;protected Activity activity;protected String profile,previous,phase="setup";
    private Bundle arguments;protected VelaHub fixture;private VelaDiscoveryView view;private final AtomicInteger queries=new AtomicInteger(),opened=new AtomicInteger();
    protected static final String[] CHANNELS={"24h","Antena 3","Cuatro","laSexta","Telecinco","Real Madrid TV"};
    private boolean galleryArt;
    private static final String[] PROGRAMMES={"Sintel","Sintel","Oppenheimer","Robot salvaje","The Last of Us","Gladiator II","Origen"};
    private static final int[] ART={0,0,2,12,7,11,3};
    // Different progress and remaining time lengths, including a simulcast and a film over two hours.
    private static final int[] LENGTH_MIN={15,15,180,102,56,148,148};
    private static final int[] ELAPSED_MIN={6,6,38,86,17,93,26};
    private final AtomicInteger missedPhoto=new AtomicInteger();
    protected static final String[] LOGOS={"24h-es.png","antena-3-es.png","cuatro-es.png","lasexta-es.png","telecinco-es.png","real-madrid-tv-es.png"};
    protected abstract Activity launch()throws Exception;protected abstract void television();protected abstract View discoverButton()throws Exception;protected abstract View timeline()throws Exception;protected abstract VelaWidgets.Strip widgets()throws Exception;protected abstract VelaHub currentHub()throws Exception;protected abstract void installFixture(VelaHub hub);protected abstract void removeFixture();protected abstract List<VelaHub.Hit> channels(String query)throws Exception;
    protected static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    protected Object field(Object o,String key)throws Exception{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Field f=t.getDeclaredField(key);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(key);}
    protected void set(Object o,String key,Object value){try{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Field f=t.getDeclaredField(key);f.setAccessible(true);f.set(o,value);return;}catch(NoSuchFieldException next){}throw new NoSuchFieldException(key);}catch(Exception e){throw new RuntimeException(e);}}
    protected void call(Object o,String key,Class<?>[] types,Object... args){try{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Method m=t.getDeclaredMethod(key,types);m.setAccessible(true);m.invoke(o,args);return;}catch(NoSuchMethodException next){}throw new NoSuchMethodException(key);}catch(Exception e){throw new RuntimeException(e);}}
    protected void ui(Runnable r){Throwable[] problem={null};runOnMainSync(()->{try{r.run();}catch(Throwable e){problem[0]=e;}});waitForIdleSync();if(problem[0]!=null)throw new AssertionError(problem[0]);}
    interface Ready{boolean ready()throws Exception;}
    protected void await(Ready r)throws Exception{long until=SystemClock.elapsedRealtime()+18000;while(SystemClock.elapsedRealtime()<until){waitForIdleSync();if(r.ready())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    protected View text(View v,String value){if(v instanceof TextView&&((TextView)v).getText().toString().equals(value))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=text(((ViewGroup)v).getChildAt(i),value);if(found!=null)return found;}return null;}
    protected Rect rect(View v){Rect r=new Rect();check(v.getGlobalVisibleRect(r),"Expected visible control "+v);return r;}
    protected void key(int k){sendKeyDownUpSync(k);waitForIdleSync();}
    protected void verifyLoadingNavigation()throws Exception{}
    protected void verifyGuideEntry()throws Exception{}
    protected void captureGuideViews(View entry)throws Exception{}
    // A non-null Drawable can still render as a blank header on TV GPUs.
    // Sample the known bright Sintel fixture, below the clock and clear of all labels.
    private void verifyGuidePicture(Bitmap screen){
        int lo=255,hi=0,lit=0;
        for(int y=12;y<28;y++)for(int x=64;x<90;x++){
            int c=screen.getPixel(screen.getWidth()*x/100,screen.getHeight()*y/100);
            int luma=(Color.red(c)*3+Color.green(c)*6+Color.blue(c))/10;
            lo=Math.min(lo,luma);hi=Math.max(hi,luma);
            if(luma>72)lit++;
        }
        check(hi-lo>48&&lit>20,"Decoded guide image not visible in the rendered header");
    }
    protected void shot(String label)throws Exception{java.util.concurrent.CountDownLatch drawn=new java.util.concurrent.CountDownLatch(1);ui(()->activity.getWindow().getDecorView().postOnAnimation(()->activity.getWindow().getDecorView().postOnAnimation(drawn::countDown)));check(drawn.await(3,java.util.concurrent.TimeUnit.SECONDS),"No rendered frame");Thread.sleep(250);Bitmap b=getUiAutomation().takeScreenshot();try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"discovery-"+label+".png"))){if("guia".equals(label))verifyGuidePicture(b);b.compress(Bitmap.CompressFormat.PNG,100,out);}finally{b.recycle();}}
    public void onCreate(Bundle b){super.onCreate(b);arguments=b;start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}
        java.util.concurrent.atomic.AtomicBoolean slowStart=new java.util.concurrent.atomic.AtomicBoolean(true);
        galleryArt=Arrays.asList(getContext().getAssets().list("")).contains("backdrop-2.jpg");
        RefinementHttp.install(url->{String path=url.getPath();
            if(path.equals("/art/feature.jpg"))return RefinementHttp.asset(getContext(),"sintel-guide.jpg");
            if(path.equals("/art/unavailable.jpg")){missedPhoto.incrementAndGet();return null;}
            if(path.startsWith("/art/backdrop-"))return RefinementHttp.asset(getContext(),path.substring(5));if(path.equals("/art/sintel.jpg")&&slowStart.getAndSet(false))throw new java.net.SocketTimeoutException("First picture request timed out");return path.equals("/art/sintel.jpg")?RefinementHttp.asset(getContext(),"sintel-guide.jpg"):path.startsWith("/logo/")?RefinementHttp.asset(getContext(),path.substring(6)):null;});
        previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"TV demo");VelaWorkspace.select(context,profile);L10n.choose(context,arguments.getString("language","es"));Ui.init(context);context.getSharedPreferences("updates",0).edit().putBoolean("automatic",false).commit();VelaWorkspace.prefs(context,"lite_updates").edit().putBoolean("automatic",false).commit();activity=launch();ui(()->{check(L10n.choose(activity,arguments.getString("language","es")),"Could not select the fixture language");Ui.init(activity);television();});verifyLoadingNavigation();await(()->discoverButton()!=null&&discoverButton().isShown()&&activity.hasWindowFocus());
        phase="real-header-and-toolbar";for(String[] selected:new String[][]{{"clock"},{"clock","weather"},{"programme","weather","date","clock"}}){VelaWidgets.State state=new VelaWidgets.State();state.items.addAll(Arrays.asList(selected));state.format=1;ui(()->VelaWidgets.save(context,state));await(()->{
            Map<?,?> cards=(Map<?,?>)field(widgets(),"cards");
            if(cards.size()!=selected.length)return false;
            for(View v:new View[]{widgets(),discoverButton(),timeline()})
                if(v==null||v.isLayoutRequested()||!v.isLaidOut()||!v.getGlobalVisibleRect(new Rect()))return false;
            for(Object card:cards.values()){
                View v=(View)card;
                if(v.isLayoutRequested()||!v.isLaidOut()||!v.getGlobalVisibleRect(new Rect()))return false;
            }
            return true;
        });
            Rect header=rect(widgets()),entry=rect(discoverButton()),guide=rect(timeline());
            check(entry.bottom<guide.top,"TV actions overlap the guide time scale");
            for(Object card:((Map<?,?>)field(widgets(),"cards")).values()){
                Rect bounds=rect((View)card);
                check(header.contains(bounds),"Widget escaped its header bounds");
                check(entry.right<=bounds.left&&entry.top<bounds.bottom&&entry.bottom>bounds.top,
                        "Guide action "+entry+" and widget "+bounds+" must share the same row without overlapping");
            }
        }
        verifyGuideEntry();View entry=discoverButton();ui(entry::requestFocus);key(KeyEvent.KEYCODE_DPAD_UP);check(widgets().hasFocus(),"TV toolbar Up does not reach widgets");key(KeyEvent.KEYCODE_DPAD_DOWN);check(entry.hasFocus(),"Widget Down did not restore the TV action");shot("header-four-widgets");
        if("sections".equals(arguments.getString("fixture"))||"unified-lite".equals(arguments.getString("fixture")))captureGuideViews(entry);
        key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->currentHub()!=null&&currentHub().page()==8);VelaHub real=currentHub();await(()->field(real,"discovery")!=null);check(((View[])field(real,"categories"))[8].getVisibility()!=View.VISIBLE,"Discovery still displays the settings menu");check(!Rect.intersects(rect(widgets()),rect((View)field(field(real,"discovery"),"back"))),"Discovery Back intersects widgets");ui(real::close);
        phase="six-cards-and-bounded-paging";createFixture();await(()->cards().size()==6&&!loading());awaitArtwork();
        shot("programmes");check(queries.get()==1,"Initial discovery requested multiple batches");check(((List<?>)field(view,"groups")).size()==23,"Shared event was not conservatively grouped");Object first=cards().get(0);ui(()->((View)first).requestFocus());
        shot("programmes-focused");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(((View)cards().get(1)).hasFocus(),"Right cannot reach the second card");key(KeyEvent.KEYCODE_DPAD_DOWN);check(((View)cards().get(1+(Integer)field(view,"columns"))).hasFocus(),"Down cannot reach the matching column in the next row");ui(()->((View)unchecked(view,"next")).performClick());check(queries.get()==1&&cards().size()==6,"Local card page reloaded the provider");
        await(()->{
            for(int i=0;i<6;i++)if(!imageReady(i,"image"))return false;
            return missedPhoto.get()>0;
        });
        check(!imageReady(0,"backdrop")&&field(cards().get(1),"backdrop")==null,"Failed or repeated photo must leave a clean logo tile");
        shot("missing-art");ui(()->((View)unchecked(view,"previous")).performClick());check(queries.get()==1,"Previous local card page reloaded the provider");awaitArtwork();
        phase="programme-sheet-and-channel-choice";ui(()->((View)cardsUnchecked().get(0)).requestFocus());key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->field(view,"sheet")!=null);VelaContentDetails detail=(VelaContentDetails)field(view,"sheet");check(detail.actions.getChildCount()==4,"Discovery detail did not use the shared programme controls");await(()->((VelaContentDetails)field(view,"sheet")).image.getDrawable() instanceof BitmapDrawable);Bitmap detailBitmap=((BitmapDrawable)((VelaContentDetails)field(view,"sheet")).image.getDrawable()).getBitmap();check(detailBitmap.getWidth()>256,"Detail reused the small thumbnail instead of loading its own resolution");check(!((View)cards().get(0)).isShown(),"Listing still visible behind the programme detail");
        shot("details");key(KeyEvent.KEYCODE_DPAD_CENTER);check((Boolean)field(view,"choosing")&&((VelaContentDetails)field(view,"sheet")).actions.getChildCount()==2,"Grouped programme did not offer its channels");key(KeyEvent.KEYCODE_BACK);check(!(Boolean)field(view,"choosing")&&field(view,"sheet")!=null,"Back lost the programme detail");key(KeyEvent.KEYCODE_BACK);check(field(view,"sheet")==null&&fixture.page()==8&&((View)cards().get(0)).isShown()&&((View)cards().get(0)).hasFocus(),"Back did not restore the selected programme card");
        phase="direct-filters-and-thumbnail-bound";TextView[] periods=(TextView[])field(view,"periods"),genres=(TextView[])field(view,"genres");ui(periods[0]::requestFocus);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!loading()&&(Integer)field(view,"mode")==1);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->!loading()&&(Integer)field(view,"genre")==2);check(queries.get()==3,"A direct filter ran redundant requests");awaitArtwork();shot("tonight-sports");Object art=field(view,"art");check(art!=null&&((android.util.LruCache<?,?>)field(art,"cache")).maxSize()==512*1024,"Discovery enlarged the artwork cache");
        switchFromDiscovery();
        checkLastPage();
        phase="discover guide refresh";
        ui(()->genres[0].performClick());await(()->!loading());
        ui(()->periods[0].performClick());await(()->!loading());
        int before=queries.get();
        List<VelaShows.Airing> slots=new ArrayList<>();
        for(Object card:cards())slots.add((VelaShows.Airing)field(card,"programme"));
        slots.add(new VelaShows.Airing("Expired","Example",1,2));
        ui(()->{view.accept(slots);call(view,"tickCards",new Class[]{});});
        await(()->!loading()&&queries.get()==before+1);
        ui(()->{view.accept(Collections.emptyList());call(view,"tickCards",new Class[]{});});
        await(()->!loading()&&queries.get()==before+2&&cards().size()==6);
        phase="large-german-and-english-fallback";ui(fixture::close);ui(()->{VelaReading.prefs(context).edit().putInt("text",2).commit();L10n.choose(context,"de");});createFixture();await(()->cards().size()==6&&!loading());awaitArtwork();shot("large-de");for(TextView control:(TextView[])field(view,"periods"))fits(control);for(TextView control:(TextView[])field(view,"genres"))fits(control);for(Object card:cards())fits((TextView)field(card,"title"));ui(fixture::close);ui(()->{VelaReading.prefs(context).edit().putInt("text",0).commit();L10n.choose(context,"en");});createFixture();await(()->cards().size()==6&&!loading());check(L10n.text("What to watch").equals("What to watch"),"English source fallback stopped working");awaitArtwork();shot("english");ui(fixture::pause);check(field(view,"art")==null,"Paused discovery retained its artwork worker");ui(fixture::resumeSearch);await(()->field(view,"art")!=null);
        result.putString("result","PASS actual one/two/four-widget bounds, real TV toolbar and widget D-pad return path, TV-canvas discovery without settings categories, six-card pages from bounded batches, separate logo and EPG photo, shared-event art, broken and duplicate photo fallback, direct filters, conservative shared-event channel choice, detail/back focus, schedule/cancel and channel choice, last-page and EPG focus recovery, large German and English fallback, bounded artwork and pause cleanup. Owned fixtures only.");
    }catch(Throwable error){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(error));try{if(activity!=null)shot("failure");}catch(Exception ignored){}}finally{try{if(fixture!=null)ui(fixture::close);if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
    private void switchFromDiscovery()throws Exception{
        phase="upcoming-programme-switch";
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(((View)cards().get(1)).hasFocus(),"Cannot reach upcoming programme");
        View original=(View)cards().get(1);
        VelaShows.Airing airing=(VelaShows.Airing)field(original,"programme");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(view,"resolved")!=null);
        TextView button=(TextView)field(view,"switchButton");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(button.hasFocus(),"Switch action not reachable from Watch live");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(VelaAutoTune.scheduled(context,"demo","station-2",airing.start)&&opened.get()==0,
                "Scheduling must target the exact channel without tuning it");
        check(button.getText().equals(L10n.text("Cancel switch")),"Scheduled switch is not cancellable");
        shot("switch");
        key(KeyEvent.KEYCODE_BACK);
        check(original==cards().get(1)&&original.hasFocus(),"Leaving schedule rebuilt the grid or lost focus");
        key(KeyEvent.KEYCODE_DPAD_CENTER);await(()->field(view,"resolved")!=null);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(!VelaAutoTune.scheduled(context,"demo","station-2",airing.start),"Switch not cancelled on reopening");
        shot("future");key(KeyEvent.KEYCODE_BACK);
        phase="future-simulcast";
        key(KeyEvent.KEYCODE_DPAD_LEFT);key(KeyEvent.KEYCODE_DPAD_CENTER);
        key(KeyEvent.KEYCODE_DPAD_CENTER);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(view,"resolved")!=null);
        check(((VelaAutoTune.Plan)field(view,"resolved")).key.equals("station-1"),"Second station was replaced with the first simulcast");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(VelaAutoTune.plans(context).size()==1&&VelaAutoTune.plans(context).get(0).key.equals("station-1"),
                "Wrong station chosen in future simulcast");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(VelaAutoTune.plans(context).isEmpty(),"Simulcast switch left behind");
        key(KeyEvent.KEYCODE_BACK);
        check((Boolean)field(view,"choosing")&&((VelaContentDetails)field(view,"sheet")).actions.getChildAt(1).hasFocus(),
                "Back did not restore the chosen station");
        key(KeyEvent.KEYCODE_BACK);key(KeyEvent.KEYCODE_BACK);
        check(opened.get()==0&&((View)cards().get(0)).hasFocus(),"Scheduling opened a stream or lost the card");
    }
    private void checkLastPage()throws Exception{
        phase="sparse-row-and-full-batch";
        for(int i=1;i<=3;i++)ui(()->((View)unchecked(view,"next")).performClick());
        check(cards().size()==5,"Expected a short last row");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)cards().get(4)).hasFocus(),"Down skipped incomplete final row");
        key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->!loading());
        check(cards().size()==5&&((View)cards().get(4)).hasFocus()&&!(Boolean)field(view,"more")
                &&(Integer)field(view,"ordinal")==3,"Empty next batch lost the last populated page or its selection");
        shot("last-page");
        phase="programme-refresh-focus";
        // Simulate an EPG replacement while the final row is selected.
        List<VelaShows.Airing> refreshed=new ArrayList<>();
        for(Object card:cards())refreshed.add((VelaShows.Airing)field(card,"programme"));
        VelaShows.Airing chosen=refreshed.get(4);
        refreshed.remove(0);
        ui(()->{set(view,"refreshing",true);view.accept(refreshed);});
        check(field(cards().get(3),"programme")==chosen&&((View)cards().get(3)).hasFocus(),
                "Updating the schedule shifted focus to a different programme");
        ui(()->{set(view,"batch",1);view.accept(Collections.emptyList());});
        TextView[] genres=(TextView[])field(view,"genres");
        ui(()->genres[2].requestFocus());
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)field(view,"previous")).hasFocus(),"Cannot step back from an expired batch");
    }
    private Object unchecked(Object o,String n){try{return field(o,n);}catch(Exception e){throw new RuntimeException(e);}}
    private boolean loading()throws Exception{return (Boolean)field(view,"loading");}
    private List<?> cards()throws Exception{return (List<?>)field(view,"cards");}
    private List<?> cardsUnchecked(){try{return cards();}catch(Exception e){throw new RuntimeException(e);}}
    private void fits(TextView v){android.text.Layout l=v.getLayout();check(l!=null,"Text not laid out");for(int i=0;i<l.getLineCount();i++)check(l.getEllipsisCount(i)==0,"Text clipped: "+v.getText());}
    private boolean imageReady(int at,String layer)throws Exception{
        ImageView image=(ImageView)field(cards().get(at),layer);
        return image!=null&&image.getDrawable() instanceof BitmapDrawable;
    }
    private void awaitArtwork()throws Exception{
        await(()->{
            for(int i=0;i<6;i++)if(!imageReady(i,"image")||((galleryArt||i==0)&&!imageReady(i,"backdrop")))return false;
            return true;
        });
        for(Object card:cards()){
            DrawableBitmap(card);
            ImageView photo=(ImageView)field(card,"backdrop");
            if(photo==null)continue;
            Bitmap b=((BitmapDrawable)photo.getDrawable()).getBitmap();
            check(b.getWidth()<=512&&b.getHeight()<=288,"Programme photo exceeds the thumbnail budget");
            check(((View)field(card,"image")).getWidth()<photo.getWidth(),"Logo replaced the programme background");
        }
    }
    private void DrawableBitmap(Object card)throws Exception{android.graphics.drawable.Drawable d=((ImageView)field(card,"image")).getDrawable();if(d instanceof BitmapDrawable){Bitmap b=((BitmapDrawable)d).getBitmap();check(b.getWidth()<=192&&b.getHeight()<=112,"Thumbnail decoded at detail size");}}
    private void createFixture(){ui(()->{fixture=new VelaHub(activity,new VelaHub.Host(){public List<VelaHub.Hit> search(String q,int p,CancellationSignal signal)throws Exception{signal.throwIfCanceled();return channels(q);}public List<VelaShows.Airing> airings(String q,int p,CancellationSignal signal){return Collections.emptyList();}public List<VelaShows.Airing> discover(int mode,int genre,int page,CancellationSignal signal){queries.incrementAndGet();if(page>0)return Collections.emptyList();List<VelaShows.Airing> out=new ArrayList<>();long now=System.currentTimeMillis()/1000,start=mode==0?now-1200:now+3600;for(int i=0;i<24;i++){signal.throwIfCanceled();
            String logo="https://vela-fixture.invalid/logo/"+LOGOS[i%6];
            String name=i<2||galleryArt&&i<PROGRAMMES.length?PROGRAMMES[i]:new String[]{"Noticias 24h","Cine de la noche","Documentales","Actualidad y debate","Grandes historias","Fútbol en directo"}[i%6];
            String picture="";
            // For a simulcast, only the second source supplies the matching photo.
            if(i==1)picture="https://vela-fixture.invalid/art/feature.jpg";
            else if(galleryArt&&i>=2&&i<ART.length)picture="https://vela-fixture.invalid/art/backdrop-"+ART[i]+".jpg";
            else if(i==7)picture="https://vela-fixture.invalid/art/unavailable.jpg";
            else if(i==8)picture=logo;
            long begins=start,ends=start+5400;
            if(i<LENGTH_MIN.length){
                begins=mode==0?now-60L*ELAPSED_MIN[i]:start+900L*Math.max(0,i-1);
                ends=begins+60L*LENGTH_MIN[i];
            }
            out.add(new VelaShows.Airing(name,CHANNELS[i%6],begins,ends,i<2?"shared-event":"owned-"+page+"-"+i,i>=2?"":"en".equals(Ui.locale().getLanguage())?"A young traveller sets out to find Scales, the little dragon she rescued.":"Una joven emprende un viaje para encontrar a Scales, el pequeño dragón que rescató.",picture,logo,"demo","station-"+i));
        }return out;}
        public String broadcastSource(){return "demo";}
        public VelaHub.Hit resolve(org.json.JSONObject item,CancellationSignal signal){
            signal.throwIfCanceled();
            String key=item.optString("channelKey");
            LiveTvData.Channel channel=new LiveTvData.Channel(key,item.optString("channel"),"TV","",Collections.emptyList());
            return new VelaHub.Hit("Channel",channel.name,"",channel);
        }
        public void activate(VelaHub.Hit hit){opened.incrementAndGet();}public VelaToolsData.Report diagnosis(CancellationSignal s){return new VelaToolsData.Report("");}public void repair(){}public boolean navigation(){return true;}public void closed(boolean changed){removeFixture();}},8,true);installFixture(fixture);try{view=(VelaDiscoveryView)field(fixture,"discovery");}catch(Exception e){throw new RuntimeException(e);}});}
}
