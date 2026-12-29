package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

/** Real shared result views, remote navigation, paging and profile-scoped launch policy. */
public final class AndroidSearchUxTest extends Instrumentation {
    private Context context;private Activity activity;private VelaHub hub,anchor;private String previous,profile,mode,language,phase="setup";private Bundle args;
    private final AtomicInteger requests=new AtomicInteger(),opened=new AtomicInteger();private volatile java.util.List<VelaHub.Hit> values=Collections.emptyList();private volatile VelaHub.Hit selected;private volatile String scope="fixture";private volatile CountDownLatch gate;private volatile boolean failSearch;
    private volatile String requestedQuery;private volatile int requestedPage;
    private volatile List<VelaHub.Hit> secondPage=Collections.emptyList();
    public static final class Lite extends LiteHomeActivity {protected boolean allowAutomaticChecks(){return false;}}
    public Activity newActivity(ClassLoader l,String n,Intent i)throws InstantiationException,IllegalAccessException,ClassNotFoundException{return n.equals(LiteHomeActivity.class.getName())?new Lite():super.newActivity(l,n,i);}
    interface Ready{boolean get()throws Exception;}
    void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    Object field(Object o,String name)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void await(Ready condition)throws Exception{
        long until=SystemClock.elapsedRealtime()+18000;
        while(SystemClock.elapsedRealtime()<until){
            FutureTask<Boolean> sample=new FutureTask<>(condition::get);
            runOnMainSync(sample);
            if(sample.get())return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timeout "+phase);
    }
    VelaSearchView view()throws Exception{return (VelaSearchView)field(hub,"searchView");}
    java.util.List<View> tiles()throws Exception{return (java.util.List<View>)field(view(),"tiles");}
    void shot(String name)throws Exception{Thread.sleep(450);Bitmap b=getUiAutomation().takeScreenshot();try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"voice-search-api"+Build.VERSION.SDK_INT+"-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}finally{b.recycle();}}
    void fixture()throws Exception{if(hub!=null)ui(hub::close);requests.set(0);opened.set(0);selected=null;
        VelaHub.Host anchorHost=(VelaHub.Host)field(anchor,"host");ui(()->{hub=new VelaHub(activity,new VelaHub.Host(){
            public java.util.List<VelaHub.Hit> search(String q,int page,CancellationSignal signal)throws Exception{requestedQuery=q;requestedPage=page;requests.incrementAndGet();CountDownLatch hold=gate;if(hold!=null)hold.await(10,TimeUnit.SECONDS);signal.throwIfCanceled();if(failSearch)throw new IOException("Provider unavailable");return page==0?values:page==1?secondPage:Collections.emptyList();}
            public java.util.List<VelaShows.Airing> airings(String q,int p,CancellationSignal s){return Collections.emptyList();}
            public void activate(VelaHub.Hit h){selected=h;opened.incrementAndGet();}public VelaToolsData.Report diagnosis(CancellationSignal s){return new VelaToolsData.Report("");}public void repair(){}public void closed(boolean changed){}public String scope(){return scope;}
            public boolean navigation(){return anchorHost.navigation();}public void title(String label){anchorHost.title(label);}public void contentFocused(){anchorHost.contentFocused();}
            public Runnable artwork(VelaHub.Hit hit,ImageView target,int width,int height){return anchorHost.artwork(hit,target,width,height);}
        },0,true);ViewGroup parent=(ViewGroup)anchor.getParent();parent.addView(hub,anchor.getLayoutParams());hub.focusNavigation();});
    }
    void voice(String phrase)throws Exception{ui(()->hub.voiceQuery(VelaVoice.parse(phrase)));}
    void search(String text)throws Exception{ui(()->{try{view().input.setText(text);view().input.onEditorAction(EditorInfo.IME_ACTION_SEARCH);}catch(Exception e){throw new RuntimeException(e);}});}
    void key(int code){ui(()->{activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));});}
    View text(View v,String title){if(v instanceof TextView&&((TextView)v).getText().toString().contains(title))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=text(((ViewGroup)v).getChildAt(i),title);if(found!=null)return found;}return null;}
    void press(String title){View v=text(hub,title);check(v!=null,"Missing "+title);ui(()->{View w=v;while(w!=null&&!w.isClickable())w=w.getParent() instanceof View?(View)w.getParent():null;if(w!=null)w.performClick();});}
    private volatile int providerCalls;private volatile boolean providerFixture,failMovies;
    byte[] providerReply(java.net.URL url)throws Exception{
        if(url.getPath().startsWith("/search-art/"))return RefinementHttp.asset(getContext(),url.getPath().endsWith("channel")?"antena-3-es.png":"backdrop-1.jpg");
        if(url.getPath().equals("/photo/:/transcode")||url.getPath().startsWith("/Items/")){
            String path=url.getPath().startsWith("/Items/")?url.getPath():java.net.URLDecoder.decode(url.getQuery(),"UTF-8");
            java.util.regex.Matcher poster=java.util.regex.Pattern.compile("(?:/metadata/|/Items/0{28})710([1-6])/").matcher(path);
            if(poster.find())return RefinementHttp.asset(getContext(),"poster-"+poster.group(1)+".jpg");
        }
        if(url.getPath().equals("/photo/:/transcode")||url.getPath().startsWith("/Items/"))return RefinementHttp.asset(getContext(),url.getPath().startsWith("/Items/")?"poster-2.jpg":"poster-1.jpg");
        if(!providerFixture)return null;String q=url.getQuery();if(url.getPath().equals("/library/sections"))throw new AssertionError("Search enumerated libraries");
        if(!url.getPath().equals("/library/all"))return null;providerCalls++;if(failMovies&&q.contains("type=1"))throw new IOException("Fixture unavailable");
        check(q.contains("title=Alien")&&q.contains("X-Plex-Container-Size=24"),"Unbounded or incorrect global search");boolean show=q.contains("type=2");int offset=q.contains("Start=24")?24:0;
        return RefinementHttp.text(new JSONObject().put("MediaContainer",new JSONObject().put("offset",offset).put("totalSize",50).put("Metadata",new JSONArray().put(new JSONObject().put("ratingKey",show?"202":"101").put("title",show?"Alien: Earth":"Alien").put("type",show?"show":"movie")))).toString());
    }
    ImageView resultImage(int index)throws Exception{return (ImageView)((ViewGroup)tiles().get(index)).getChildAt(0);}
    void posterGallery()throws Exception{
        phase="library search gallery";
        boolean large=VelaReading.scale(context)>1.12f;
        int cards=large?4:6;
        JSONArray catalog=new JSONArray(new String(RefinementHttp.asset(getContext(),"catalog.json"),java.nio.charset.StandardCharsets.UTF_8));
        List<VelaHub.Hit> hits=new ArrayList<>();
        for(int i=1;i<=6;i++){
            JSONObject item=catalog.getJSONObject(i-1);
            boolean plex=(i&1)==1;
            PlexClient.Film film=new PlexClient.Film();
            film.title=item.getString("title");
            if("es".equals(Ui.locale().getLanguage())){
                if("Inception".equals(film.title))film.title="Origen";
                if("Death of a Unicorn".equals(film.title))film.title="La muerte de un unicornio";
            }
            film.type=item.getString("type");
            film.key="gallery-"+i;
            film.provider=plex?"Plex":"Jellyfin";
            film.packageName=plex?"com.plexapp.android":JellyfinClient.PACKAGE;
            film.meta=Integer.toString(item.getInt("year"));
            film.thumb=plex?"vela-plex:/library/metadata/710"+i+"/thumb"
                    :"vela-jellyfin:/Items/"+String.format(Locale.ROOT,"%032d",7100+i)+"/Images/Primary?tag=gallery";
            hits.add(new VelaHub.Hit(film.provider,film.title,film.meta,film,true));
        }
        PlexClient plex=new PlexClient(context);
        plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverToken","emulator-fixture").putString("serverId","search-gallery").commit();
        JellyfinClient.prefs(context).edit().putString("base","https://vela-fixture.invalid").putString("serverId","search-gallery").putString("userId","00000000000000000000000000000001").putString("token","emulator-fixture").commit();
        try{
            values=hits;fixture();search("es".equals(Ui.locale().getLanguage())?"Cine":"Cinema");
            await(()->{
                if(tiles().size()!=cards||!tiles().get(0).hasFocus())return false;
                for(int i=0;i<cards;i++)if(!(resultImage(i).getDrawable() instanceof android.graphics.drawable.BitmapDrawable))return false;
                return true;
            });
            int edge=0,top=tiles().get(0).getTop();
            for(int i=0;i<cards;i++){
                View tile=tiles().get(i),title=text(tile,hits.get(i).title);
                check(tile.getTop()==top&&tile.getLeft()>=edge,"Posters wrap or overlap at "+i);
                edge=tile.getRight();
                Rect photo=new Rect(),caption=new Rect();
                check(resultImage(i).getGlobalVisibleRect(photo)&&title!=null&&title.getGlobalVisibleRect(caption)
                        &&caption.top>=photo.bottom-1&&caption.height()>0,"Missing or overlapping poster caption "+i);
            }
            key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_RIGHT);key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check(tiles().get(3).hasFocus(),"Right did not reach the fourth poster");
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            check(tiles().get(2).hasFocus(),"Left did not select the third poster");
            key(KeyEvent.KEYCODE_DPAD_UP);
            check(((View[])field(view(),"filters"))[0].hasFocus(),"Up skipped the active filter");
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            check(tiles().get(2).hasFocus()&&requests.get()==1,"Returning from filters lost the selected poster or repeated the query");
            if(large){
                shot("10-large-posters");
                return;
            }
            shot("08-posters");
            hits.add(hits.get(0));
            search("Cinema 2");
            await(()->requests.get()==2&&tiles().size()==6&&tiles().get(0).hasFocus());
            for(int i=0;i<6;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check(tiles().size()==1&&tiles().get(0).hasFocus(),"Right did not reach the next poster page");
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            check(tiles().size()==6&&tiles().get(5).hasFocus()&&requests.get()==2,"Left did not recover the previous page edge");
            phase="resume previous selection";
            ui(hub::resumeSearch);
            await(()->requests.get()==3&&tiles().size()==6&&tiles().get(5).hasFocus());
            phase="left across a provider boundary";
            VelaHub.Hits morePosters=new VelaHub.Hits();
            morePosters.addAll(hits);
            morePosters.add(hits.get(1));
            morePosters.more=true;
            values=morePosters;
            secondPage=Collections.singletonList(hits.get(2));
            try{
                search("Cinema 3");
                await(()->requests.get()==4&&tiles().size()==6&&tiles().get(0).hasFocus());
                for(int i=0;i<8;i++)key(KeyEvent.KEYCODE_DPAD_RIGHT);
                await(()->requests.get()==5&&tiles().size()==1&&tiles().get(0).hasFocus());
                key(KeyEvent.KEYCODE_DPAD_LEFT);
                await(()->requests.get()==6&&requestedPage==0&&tiles().size()==2&&tiles().get(1).hasFocus());
                key(KeyEvent.KEYCODE_DPAD_LEFT);
                key(KeyEvent.KEYCODE_DPAD_LEFT);
                check(tiles().get(5).hasFocus()&&requests.get()==6,"Left lost the previous poster edge");
            }finally{secondPage=Collections.emptyList();}
        }finally{
            plex.prefs.edit().clear().commit();
            JellyfinClient.prefs(context).edit().clear().commit();
        }
    }
    void artwork()throws Exception{
        phase="real result artwork";List<VelaHub.Hit> art=new ArrayList<>();
        if(!VelaEdition.lite(context)){
            PlexClient plex=new PlexClient(context);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverToken","emulator-fixture").putString("serverId","search-art").commit();
            JellyfinClient.prefs(context).edit().putString("base","https://vela-fixture.invalid").putString("serverId","search-art").putString("userId","00000000000000000000000000000001").putString("token","emulator-fixture").commit();
            for(int n=0;n<2;n++){PlexClient.Film film=new PlexClient.Film();film.title=n==0?"Superman":"Oppenheimer";film.key="art-"+n;film.type="movie";film.thumb=n==0?"vela-plex:/library/metadata/101/thumb":"vela-jellyfin:/Items/00000000000000000000000000000002/Images/Primary?tag=fixture";film.packageName=n==0?"com.plexapp.android":JellyfinClient.PACKAGE;art.add(new VelaHub.Hit(n==0?"Plex":"Jellyfin",film.title,(n==0?"2025":"2023")+" · Demo",film));}
        }
        art.add(new VelaHub.Hit(VelaWorkspace.t("Channel","Canal"),"Antena 3","Generalistas",new LiveTvData.Channel("search-art","Antena 3","Generalistas","https://vela-fixture.invalid/search-art/channel",Collections.singletonList("http://127.0.0.1:9/never-play"))));
        long now=System.currentTimeMillis()/1000;art.add(new VelaHub.Hit(VelaWorkspace.t("Programme","Programa"),"Superman","Antena 3 · Demo",new VelaShows.Airing("Superman","Antena 3",now-600,now+600,"art","Demo","https://vela-fixture.invalid/search-art/programme","")));
        try{
            values=art;fixture();voice("busca demo");await(()->tiles().size()==art.size());
            await(()->{for(int n=0;n<art.size();n++)if(!(resultImage(n).getDrawable() instanceof android.graphics.drawable.BitmapDrawable))return false;return true;});
            Object loader=field(view(),"programmeArt");check(((android.util.LruCache<?,?>)field(loader,"cache")).maxSize()==512*1024,"Search enlarged the shared TV artwork budget");
            check(((java.util.List<?>)field(view(),"imageRequests")).size()==(VelaEdition.lite(context)?0:2),"Library artwork did not use the cancellable Home loader");
            shot("05-real-artwork");
            for(int n=0;n<art.size();n++)if(art.get(n).value instanceof VelaShows.Airing){
                View programme=tiles().get(n);
                ui(programme::requestFocus);
                check(programme.hasFocus(),"Programme search result lost focus");
                shot("09-on-air");
                break;
            }
            ui(()->{try{view().pause();}catch(Exception e){throw new RuntimeException(e);}});
            for(int n=0;n<art.size();n++)check(resultImage(n).getDrawable()==null,"Pausing search retained a result image");
            check(field(view(),"programmeArt")==null&&((java.util.List<?>)field(view(),"imageRequests")).isEmpty(),"Pausing search retained artwork workers or subscriptions");
            fixture();voice("busca demo");await(()->{if(tiles().size()!=art.size())return false;for(int n=0;n<art.size();n++)if(!(resultImage(n).getDrawable() instanceof android.graphics.drawable.BitmapDrawable))return false;return true;});
        }finally{if(!VelaEdition.lite(context)){new PlexClient(context).prefs.edit().clear().commit();JellyfinClient.prefs(context).edit().clear().commit();}}
    }
    @SuppressWarnings("unchecked")
    void searchFromRail()throws Exception{
        phase="remote-search-from-rail";
        // Exercise the real activity, not the overlaid fake provider.
        if(hub!=null){ui(hub::close);hub=null;}
        ui(anchor::close);
        await(()->field(activity,"hub")==null);
        ViewGroup rail=activity.findViewById(android.R.id.content).findViewWithTag("vela-sidebar");
        View origin=VelaEdition.lite(context)?((View[])field(activity,"navigation"))[0]
                :((List<View>)field(field(activity,"home"),"sideButtons")).get(0);
        ui(origin::requestFocus);
        await(()->origin.hasFocus()&&(Boolean)field(rail,"expanded"));
        int left=KeyEvent.KEYCODE_DPAD_LEFT;
        ui(()->{
            // The release that reached the capsule from content is not a second press.
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,left));
            long t=SystemClock.uptimeMillis();
            activity.dispatchKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,left,0));
            activity.dispatchKeyEvent(new KeyEvent(t,t+550,KeyEvent.ACTION_DOWN,left,1));
            activity.dispatchKeyEvent(new KeyEvent(t,t+600,KeyEvent.ACTION_UP,left,0));
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,left));
            activity.dispatchKeyEvent(new KeyEvent(t,t+610,KeyEvent.ACTION_UP,left,0,0,0,0,KeyEvent.FLAG_CANCELED));
        });
        check(field(activity,"hub")==null&&origin.hasFocus(),"Held, trailing or cancelled Left launched Search");
        key(left);
        await(()->field(activity,"hub")!=null);
        VelaHub search=(VelaHub)field(activity,"hub");
        await(()->search.page()==0&&((VelaSearchView)field(search,"searchView")).input.hasFocus());
        key(KeyEvent.KEYCODE_BACK);
        await(()->field(activity,"hub")==null&&origin.hasFocus()&&(Boolean)field(rail,"expanded"));
        // Recreate the host used by the remaining provider and voice fixtures.
        ui(()->((VelaHub.Owner)activity).tools(0));
        anchor=(VelaHub)field(activity,"hub");
        ui(()->{anchor.pause();anchor.setVisibility(View.GONE);});
    }
    void voiceSurfaces()throws Exception{
        phase="voice on hidden navigation";try(ParcelFileDescriptor permission=getUiAutomation().executeShellCommand("pm grant "+context.getPackageName()+" android.permission.RECORD_AUDIO");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(permission)){while(in.read()!=-1){}}
        View rail=activity.findViewById(android.R.id.content).findViewWithTag("vela-sidebar");check(rail!=null&&rail.isShown(),"Real navigation missing from voice fixture");
        int visibility=rail.getVisibility(),width=rail.getLayoutParams().width,focusability=((ViewGroup)rail).getDescendantFocusability();float alpha=rail.getAlpha();
        final android.speech.RecognitionListener[] callback={null};final AtomicInteger destroyed=new AtomicInteger();
        VelaVoiceSearch voice=new VelaVoiceSearch(activity,new VelaVoiceSearch.Host(){public void phrase(String s){}public void keyboard(){}},a->new VelaVoiceSearch.Engine(){public void start(Intent i,android.speech.RecognitionListener listener){callback[0]=listener;}public void stop(){}public void cancel(){}public void destroy(){destroyed.incrementAndGet();}});
        try{
            runOnMainSync(voice::start);runOnMainSync(()->callback[0].onReadyForSpeech(new Bundle()));await(()->!(Boolean)field(field(field(voice,"panel"),"signal"),"compact"));
            for(boolean reduced:new boolean[]{false,true}){
                if(reduced){runOnMainSync(voice::cancel);runOnMainSync(()->Visuals.prefs(context).edit().putBoolean("reducedMotion",true).commit());runOnMainSync(voice::start);runOnMainSync(()->callback[0].onReadyForSpeech(new Bundle()));}
                for(int hidden:new int[]{View.GONE,View.INVISIBLE}){
                    phase="voice hidden="+hidden+" reduced="+reduced;
                    runOnMainSync(()->rail.setVisibility(hidden));
                    View signal=(View)field(field(voice,"panel"),"signal");
                    // The pre-draw callback requests the compact size for the next layout pass.
                    await(()->(Boolean)field(signal,"compact")&&signal.getHeight()>0&&signal.getHeight()<=120
                            &&signal.getWidth()>0&&signal.getWidth()<=160);
                    if(!reduced&&hidden==View.GONE)shot("06-voice-without-sidebar");runOnMainSync(()->rail.setVisibility(View.VISIBLE));await(()->!(Boolean)field(field(field(voice,"panel"),"signal"),"compact"));
                }
                phase="voice transparent reduced="+reduced;runOnMainSync(()->{rail.setAlpha(0);rail.invalidate();});await(()->(Boolean)field(field(field(voice,"panel"),"signal"),"compact"));runOnMainSync(()->rail.setAlpha(alpha));
                phase="voice modal reduced="+reduced;runOnMainSync(()->{((ViewGroup)rail).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);rail.invalidate();});await(()->(Boolean)field(field(field(voice,"panel"),"signal"),"compact"));runOnMainSync(()->((ViewGroup)rail).setDescendantFocusability(focusability));
                phase="voice expanded navigation reduced="+reduced;
                VelaNavigation.Capsule capsule=(VelaNavigation.Capsule)rail;
                runOnMainSync(()->capsule.expand(true));
                await(()->{
                    View signal=(View)field(field(voice,"panel"),"signal");
                    Rect nav=new Rect(),border=new Rect();
                    return !(Boolean)field(signal,"compact")&&rail.getWidth()==VelaNavigation.DRAWER
                            &&rail.getGlobalVisibleRect(nav)&&signal.getGlobalVisibleRect(border)
                            &&border.left<=nav.left&&border.right>=nav.right;
                });
                runOnMainSync(()->capsule.expand(width==VelaNavigation.DRAWER));
            }
            Object lastPanel=field(voice,"panel"),lastSignal=field(lastPanel,"signal");runOnMainSync(voice::cancel);check(!voice.active()&&destroyed.get()==2,"Voice surface change retained a recogniser");check(field(lastPanel,"observer")==null&&field(lastSignal,"pulse")==null,"Closing voice retained a window observer or animation");
        }finally{runOnMainSync(()->{voice.cancel();Visuals.prefs(context).edit().putBoolean("reducedMotion",false).commit();rail.setVisibility(visibility);rail.setAlpha(alpha);((ViewGroup)rail).setDescendantFocusability(focusability);ViewGroup.LayoutParams p=rail.getLayoutParams();p.width=width;rail.setLayoutParams(p);});}
    }
    void sources()throws Exception{
        VelaToolsData isolated=new VelaToolsData(activity){
            List<VelaHub.Hit> channels(String q,int p,CancellationSignal c)throws Exception{throw new IOException("Unavailable channels");}
            List<VelaShows.Airing> airings(VelaGuideSearch.Titles titles,CancellationSignal c)throws Exception{throw new IOException("Unavailable guide");}
            List<VelaHub.Hit> media(String q,int p,CancellationSignal c){return Collections.singletonList(new VelaHub.Hit("Plex","Alien","Demo",new Object()));}
            public void activate(VelaHub.Hit h){}public void repair(){}public void closed(boolean changed){}
        };
        List<VelaHub.Hit> found=isolated.search("Alien",0,new CancellationSignal());check(found.size()==1&&found.get(0).title.equals("Alien")&&((VelaHub.Hits)found).partial,"Guide failure hid library results");
        CancellationSignal cancelled=new CancellationSignal();cancelled.cancel();try{isolated.search("Alien",0,cancelled);throw new AssertionError("Cancellation swallowed");}catch(OperationCanceledException expected){}
        if(VelaEdition.lite(context))return;
        providerFixture=true;providerCalls=0;PlexClient plex=new PlexClient(context);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverToken","emulator-fixture").putString("serverId","owned-fixture").commit();
        try{LibraryClient library=new LibraryClient(context).home("plex");LibraryClient.Search page=library.search("Alien",0,new CancellationSignal());check(page.films.size()==2&&page.more&&!page.partial&&providerCalls==2,"Global search missed movie/series libraries");library.search("Alien",1,new CancellationSignal());check(providerCalls==4,"Provider paging requested sections");failMovies=true;LibraryClient.Search partial=library.search("Alien",0,new CancellationSignal());check(partial.films.size()==1&&partial.partial,"One failed type hid another type");}
        finally{providerFixture=failMovies=false;plex.prefs.edit().clear().commit();}
        final long[] clock={0};InputStream wire=new ByteArrayInputStream(new byte[12]){public synchronized int read(byte[] b,int o,int l){clock[0]+=10;return super.read(b,o,Math.min(l,2));}};
        XtreamClient.NetworkBudget budget=new XtreamClient.NetworkBudget(wire,12,100,()->clock[0]);byte[] buffer=new byte[2];check(budget.read(buffer)==2,"Initial wire read failed");clock[0]+=1000000;check(budget.read(buffer)==2,"Indexing CPU time consumed wire budget");
        XtreamClient.NetworkBudget slow=new XtreamClient.NetworkBudget(wire,12,5,()->clock[0]);try{slow.read(buffer);throw new AssertionError("Slow wire escaped budget");}catch(InterruptedIOException expected){}
        XtreamClient.NetworkBudget large=new XtreamClient.NetworkBudget(new ByteArrayInputStream(new byte[4]),1,100,()->0);try{large.read(buffer);throw new AssertionError("Byte limit escaped");}catch(IOException expected){}
    }
    void emptySearch()throws Exception{
        fixture();
        VelaSearchView searchView=view();
        View[] filters=(View[])field(searchView,"filters");
        TextView empty=(TextView)field(searchView,"empty");
        TextView count=(TextView)field(searchView,"count");
        View back=(View)field(searchView,"back");
        View next=(View)field(searchView,"next");
        boolean lite=VelaEdition.lite(context);
        int category=lite?2:1;
        check(filters[1].isShown()!=lite,"Library tab must follow the edition");
        ui(filters[category]::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        shot("07-before-query");
        check(requests.get()==0&&(lite?L10n.text("Search channels, programmes, apps and inputs."):L10n.text("Search your library, channels, apps and inputs.")).contentEquals(empty.getText())&&count.length()==0,"Selecting a category described a search that never ran");
        check(filters[category].isSelected()&&!filters[0].isSelected(),"Accessibility did not expose the selected category");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(back.hasFocus(),"Down from an empty category skipped Back");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(filters[category].hasFocus(),"Up from Back did not return to the selected category");

        failSearch=true;
        try{
            search("Offline");
            await(()->L10n.text("Could not search. Try again.").contentEquals(empty.getText()));
            check(filters[category].isSelected(),"Submitting the first query discarded the chosen category");
            ui(filters[2]::requestFocus);
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            check(L10n.text("Could not search. Try again.").contentEquals(empty.getText()),"Changing category erased a search error");
        }finally{failSearch=false;}

        VelaHub.Hits matches=new VelaHub.Hits();
        matches.add(new VelaHub.Hit("App","Demo player","",new Intent(Intent.ACTION_MAIN)));
        matches.more=true;
        values=matches;
        search("Demo");
        await(()->tiles().size()==1);
        ui(filters[category]::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(L10n.text("No matches in this category.").contentEquals(empty.getText()),"Missing empty category message");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(next.hasFocus(),"Down did not reach the next provider page in an empty category");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(filters[category].hasFocus(),"Up from Next did not return to the selected category");

        values=Collections.emptyList();
        search("Nothing");
        await(()->L10n.text("No matches. Try another name.").contentEquals(empty.getText()));
        ui(filters[category]::performClick);
        search("");
        check(filters[0].isSelected(),"Clearing the previous search kept its category");
        ui(filters[2]::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(L10n.text("Enter a name to search.").contentEquals(count.getText()),"Changing category erased the empty query prompt");
    }
    void guideWords(){
        CancellationSignal signal=new CancellationSignal();
        Map<String,String> channels=Collections.singletonMap("demo","Demo");
        try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            db.execSQL("CREATE TABLE aliases(alias TEXT,channel TEXT)");
            db.execSQL("CREATE TABLE programmes(channel TEXT,start INTEGER,end INTEGER,title TEXT)");
            db.execSQL("INSERT INTO aliases VALUES ('demo','one')");
            for(int i=0;i<25;i++){
                db.execSQL("INSERT INTO programmes VALUES ('one',?,?,?)",new Object[]{2*i,2*i+1,"Unrelated"});
                db.execSQL("INSERT INTO programmes VALUES ('one',?,?,?)",new Object[]{2*i+1,2*i+2,"Spider-Man T1 E"+i});
            }
            List<VelaShows.Airing> first=VelaGuideSearch.readWindow(db,channels,"alias","spider man",0,signal,0,50,0);
            List<VelaShows.Airing> second=VelaGuideSearch.readWindow(db,channels,"alias","spider man",1,signal,0,50,0);
            check(first.size()==24&&second.size()==1&&second.get(0).start==49,"Spoken XMLTV titles were filtered after paging or omitted");
        }
        check(VelaGuideSearch.Titles.page("informativo 24h",0).matches("Informativo · 24 h"),"Spacing in guide titles blocked a match");
        check(!VelaGuideSearch.Titles.page("Canal+",0).matches("Canal de noticias"),"A literal symbol was discarded");
        check(!VelaGuideSearch.Titles.page("%",0).matches("Canal"),"A symbol-only query matched every title");
        check(!VelaGuideSearch.Titles.followed(Collections.singleton("spider man")).matches("Spider-Man T1 E1"),"Fuzzy search broadened series reminders");
    }
    void partialGrid()throws Exception{
        VelaHub.Hits matches=new VelaHub.Hits();
        for(int i=0;i<5;i++)matches.add(new VelaHub.Hit("App","Demo "+i,"",new Intent(Intent.ACTION_MAIN)));
        for(int i=0;i<2;i++)matches.add(new VelaHub.Hit("Plex","Demo "+i,"",new Object()));
        matches.partial=true;
        values=matches;
        fixture();
        search("Demo");
        await(()->tiles().size()==6);
        TextView count=(TextView)field(view(),"count");
        String warning=L10n.text("Some sources are unavailable. Try again.");
        View next=(View)field(view(),"next");
        ui(next::performClick);
        check(tiles().size()==1&&count.getText().toString().contains(warning),"Local paging dropped the incomplete source warning");
        View apps=((View[])field(view(),"filters"))[3];
        ui(apps::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(tiles().size()==5&&count.getText().toString().contains(warning),"Filtering dropped the incomplete source warning");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(3).hasFocus(),"Down failed to preserve the second column");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(4).hasFocus(),"Down skipped the lone result in the final row");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)field(view(),"back")).hasFocus()&&requests.get()==1,"The bottom result did not reach Back locally");
        values=Collections.singletonList(matches.get(0));
        search("Demo");
        await(()->requests.get()==2&&tiles().size()==1);
        check(!count.getText().toString().contains(warning),"A healthy search kept a stale source warning");
    }
    void pagingKeys()throws Exception{
        phase="remote paging, focus retention and late results";
        List<VelaHub.Hit> group=new ArrayList<>();
        for(int i=0;i<8;i++)group.add(new VelaHub.Hit("App","Player "+i,"",new Intent(Intent.ACTION_MAIN)));
        values=group;fixture();
        gate=new CountDownLatch(1);
        search("Player");await(()->requests.get()==1);
        View[] tabs=(View[])field(view(),"filters");
        ui(tabs[0]::requestFocus);
        gate.countDown();gate=null;
        await(()->tiles().size()==6);
        check(tabs[0].hasFocus(),"Arriving results stole the filter focus");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(tabs[0].hasFocus(),"Up missed the active filter");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(1).hasFocus(),"Returning from the tabs lost the column");
        key(KeyEvent.KEYCODE_DPAD_DOWN);check(tiles().get(3).hasFocus(),"Grid lost column");
        key(KeyEvent.KEYCODE_DPAD_DOWN);check(tiles().get(5).hasFocus(),"Grid skipped last row");
        key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_UP);
        check(tiles().get(5).hasFocus(),"Returning from the footer lost selection");
        key(KeyEvent.KEYCODE_CHANNEL_UP);
        check(tiles().size()==2&&tiles().get(0).hasFocus(),"CH+ did not advance");
        key(KeyEvent.KEYCODE_PAGE_UP);
        check(tiles().size()==6&&tiles().get(0).hasFocus()&&requests.get()==1,"Page Up repeated a query");
        ui(tabs[2]::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(((View)field(view(),"resetFilter")).hasFocus(),"No escape from empty category");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(tiles().size()==6&&tiles().get(0).hasFocus()&&requests.get()==1,"Reset reloaded results");
        phase="resume on a filter or the unchanged query";
        key(KeyEvent.KEYCODE_CHANNEL_UP);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(tabs[0].hasFocus()&&tiles().size()==2,"Did not reach the filter from the second page");
        ui(hub::resumeSearch);
        await(()->requests.get()==2&&!(Boolean)field(view(),"loading"));
        check(tabs[0].hasFocus()&&tiles().size()==2,"Refreshing on a tab lost the local result page");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(1).hasFocus(),"Returning from the refreshed tab lost the selected column");
        EditText editor=view().input;
        ui(()->{editor.requestFocus();editor.setSelection(2);hub.resumeSearch();});
        await(()->requests.get()==3&&!(Boolean)field(view(),"loading"));
        check(editor.hasFocus()&&editor.getSelectionStart()==2&&tiles().size()==2,"Refreshing an unchanged query interrupted editing");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(1).hasFocus(),"Leaving the editor lost the selected result");
        ui(()->{hub.resumeSearch();editor.requestFocus();editor.setSelection(4);});
        await(()->requests.get()==4&&!(Boolean)field(view(),"loading"));
        check(editor.hasFocus()&&editor.getSelectionStart()==4,"A late refresh took the cursor away from the editor");
        ui(()->editor.onEditorAction(EditorInfo.IME_ACTION_SEARCH));
        await(()->requests.get()==5&&tiles().size()==6&&tiles().get(0).hasFocus());
        group.remove(7);group.remove(6);group.remove(5);
        search("Players");await(()->tiles().size()==5);
        ui(tiles().get(1)::requestFocus);key(KeyEvent.KEYCODE_DPAD_DOWN);key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(tiles().get(4).hasFocus(),"Down skipped the lone result in the final row");
    }
    void pendingQuery()throws Exception{
        VelaHub.Hits first=new VelaHub.Hits();
        first.add(new VelaHub.Hit("Plex","Alien","",new Object()));
        first.more=true;
        values=first;
        secondPage=Collections.singletonList(new VelaHub.Hit("Plex","Aliens","",new Object()));
        fixture();
        search("Alien");
        await(()->tiles().size()==1);
        EditText editor=view().input;
        View next=(View)field(view(),"next");
        ui(()->{editor.setText("Arrival");next.performClick();});
        await(()->requests.get()==2&&!(Boolean)field(view(),"loading"));
        check("Alien".equals(requestedQuery)&&requestedPage==1,"Paging submitted the unfinished text instead of paging the displayed results");
        check("Arrival".contentEquals(editor.getText()),"Paging erased the unfinished text");
        gate=new CountDownLatch(1);
        ui(()->{editor.requestFocus();editor.setSelection(3);hub.resumeSearch();});
        await(()->requests.get()==3);
        gate.countDown();gate=null;
        await(()->!(Boolean)field(view(),"loading"));
        check("Alien".equals(requestedQuery)&&requestedPage==1,"Resuming submitted the unfinished text");
        check(editor.hasFocus()&&"Arrival".contentEquals(editor.getText())&&editor.getSelectionStart()==3,"A background refresh interrupted editing");
        ui(()->editor.onEditorAction(EditorInfo.IME_ACTION_SEARCH));
        await(()->requests.get()==4&&!(Boolean)field(view(),"loading"));
        check("Arrival".equals(requestedQuery)&&requestedPage==0,"Submitting the edited text did not start a new search");
        secondPage=Collections.emptyList();
    }
    void providerPages(List<VelaHub.Hit> movies,View next)throws Exception{
        String lastTitle=tiles().get(0).getContentDescription().toString();
        secondPage=Collections.singletonList(new VelaHub.Hit("App","Next block","Demo",new Intent(Intent.ACTION_MAIN)));
        ui(next::performClick);await(()->tiles().size()==1&&tiles().get(0).getContentDescription().toString().startsWith("Next block"));
        View previousPage=(View)field(view(),"previous");ui(previousPage::performClick);await(()->requests.get()==3&&!((Boolean)field(view(),"loading")));
        check(tiles().size()==1&&lastTitle.contentEquals(tiles().get(0).getContentDescription()),"Previous skipped the final screen of the preceding provider page");
        ui(next::performClick);await(()->requests.get()==4&&tiles().size()==1);
        search("Alien");await(()->requests.get()==5&&tiles().size()==6);
        check(tiles().get(0).getContentDescription().toString().startsWith("Alien,"),"Submitting the same query did not start at the first match");
        ui(next::performClick);ui(next::performClick);failSearch=true;ui(next::performClick);
        await(()->requests.get()==6&&!((Boolean)field(view(),"loading")));
        check(previousPage.isEnabled()&&!next.isEnabled(),"Failed provider page offered the wrong navigation");
        failSearch=false;ui(previousPage::performClick);await(()->tiles().size()==1);
        check(lastTitle.contentEquals(tiles().get(0).getContentDescription()),"Could not return from a failed provider page");
        values=secondPage;search("Next block");await(()->requests.get()==8&&tiles().size()==1);
        View onlyResult=tiles().get(0);ui(onlyResult::requestFocus);key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(text(view(),L10n.text("Back")).hasFocus(),"Down from a single result did not focus Back");
        phase="filtered-provider-pages";
        List<VelaHub.Hit> mixed=new ArrayList<>();
        for(int i=0;i<12;i++)mixed.add(new VelaHub.Hit("App","Alien app "+i,"Demo",new Intent(Intent.ACTION_MAIN)));
        mixed.add(movies.get(0));
        values=mixed;search("Alien");await(()->tiles().size()==6);
        View apps=((View[])field(view(),"filters"))[3];ui(apps::performClick);ui(next::performClick);
        String lastFilteredScreen=tiles().get(0).getContentDescription().toString();
        ui(next::performClick);await(()->tiles().size()==1);ui(previousPage::performClick);
        await(()->tiles().size()==6);
        check(lastFilteredScreen.contentEquals(tiles().get(0).getContentDescription()),"Previous used the unfiltered page size");
        values=movies;
    }
    public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}
        RefinementHttp.install(this::providerReply);previous=VelaWorkspace.active(context);language=L10n.choice();mode=VelaEdition.prefs(context).getString("mode","");VelaEdition.select(context,Build.VERSION.SDK_INT<30||args.getString("fixture","").equals("unified-lite")?"lite":"full");profile=VelaWorkspace.create(context,"Search demo");VelaWorkspace.select(context,profile);L10n.choose(context,args.getString("language","en"));Ui.init(context);
        context.getSharedPreferences("updates",0).edit().putBoolean("automatic",false).commit();LiteUpdateManager.prefs(context).edit().putBoolean("automatic",false).commit();activity=startActivitySync(new Intent().setClassName(context.getPackageName(),VelaEdition.home(context)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));ui(()->((VelaHub.Owner)activity).tools(0));anchor=(VelaHub)field(activity,"hub");ui(()->{anchor.pause();anchor.setVisibility(View.GONE);});
        phase="empty-search";emptySearch();
        phase="guide-spoken-separators";guideWords();
        phase="partial-grid";partialGrid();
        pagingKeys();phase="pending-query";pendingQuery();
        phase="source-isolation-and-global-search";sources();
        searchFromRail();if(!VelaEdition.lite(context))posterGallery();artwork();voiceSurfaces();
        phase="defaults-and-ranking";check(!VelaVoice.firstResult(context),"Fresh profile auto-opens voice matches");
        ArrayList<VelaHub.Hit> movies=new ArrayList<>();String[] titles={"Alien: Romulus","Aliens","Alien","Alien³","Alien: Resurrection","Alien: Covenant","Alien vs. Predator","Alien: Earth","Aliens vs. Predator: Requiem","Alien anthology","Alien collection","Alien extras","Alien restored"};for(int i=0;i<titles.length;i++)movies.add(new VelaHub.Hit(i%2==0?"Plex":"Jellyfin",titles[i],i==2?"1979 · 1 h 57 min":L10n.text("Library")+" · Demo",new Object()));values=movies;fixture();voice("busca Alien");await(()->tiles().size()==6);check(requests.get()==1&&opened.get()==0,"Default result policy or query count failed");check(((java.util.List<VelaHub.Hit>)field(view(),"visible")).get(0).title.equals("Alien"),"Exact title was not ranked first");
        check(((FrameLayout)field(hub,"panel")).getVisibility()==View.GONE,"Search still shows the settings panel");shot("01-results");
        phase="remote-and-local-pages";ui(()->{try{tiles().get(0).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});key(KeyEvent.KEYCODE_DPAD_RIGHT);check(tiles().get(1).hasFocus(),"Right did not move across result cards");key(KeyEvent.KEYCODE_DPAD_DOWN);check(tiles().get(3).hasFocus(),"Down did not preserve result column");View next=(View)field(view(),"next");ui(next::performClick);check(requests.get()==1&&tiles().size()==6,"Local paging repeated a provider query");ui(next::performClick);check(requests.get()==1&&tiles().size()==1,"Last local page lost a result");
        providerPages(movies,next);
        phase="profile-and-portability";VelaVoice.firstResult(context,true);JSONObject copy=VelaWorkspace.snapshot(context);check(copy.getJSONObject("settings").getJSONObject("vela-search").getBoolean("voice_first"),"Preference excluded from portable settings");String other=VelaWorkspace.create(context,"Other search");VelaWorkspace.select(context,other);check(!VelaVoice.firstResult(context),"Launch policy leaked between profiles");VelaWorkspace.apply(context,copy,true);check(VelaVoice.firstResult(context),"Search preference was not restored");VelaWorkspace.undo(context);check(!VelaVoice.firstResult(context),"Undo did not restore the prior search policy");JSONObject invalid=new JSONObject(copy.toString());invalid.getJSONObject("settings").getJSONObject("vela-search").put("voice_first","true");boolean rejected=false;try{VelaWorkspace.apply(context,invalid,true);}catch(Exception expected){rejected=true;}check(rejected&&!VelaVoice.firstResult(context),"Malformed launch policy changed settings");VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);
        phase="voice-first";fixture();voice("busca Alien");await(()->opened.get()==1);check(selected.title.equals("Alien")&&requests.get()==1,"First match did not use the displayed ranking exactly once");
        phase="literal-search-stays-selectable";fixture();ui(()->hub.voiceQuery(new VelaVoice.Request("Alien","Alien",VelaVoice.ANY,false,0,false,false)));await(()->tiles().size()==6);check(opened.get()==0,"Literal ACTION_SEARCH auto-launched");search("Aliens");await(()->requests.get()==2&&tiles().size()==6);check(opened.get()==0,"Keyboard search auto-launched");
        phase="scoped-and-offline";VelaHub.Hit app=new VelaHub.Hit("App","La 1","Demo",new Intent(Intent.ACTION_MAIN).setClassName("com.android.settings","com.android.settings.Settings"));VelaHub.Hit tv=new VelaHub.Hit("Channel","La 1","Demo",new LiveTvData.Channel("fixture","La 1","Demo","",Collections.singletonList("http://127.0.0.1:9/never-play")));values=Arrays.asList(app,tv);fixture();voice("pon el canal La 1");await(()->opened.get()==1);check(selected==tv,"Channel voice request selected an app");values=Collections.singletonList(new VelaHub.Hit("HDMI","HDMI 2","Demo",new TvInputs.Entry("fixture","fixture","HDMI 2","HDMI 2","hdmi",TvInputs.DISCONNECTED,false)));fixture();voice("abre HDMI 2");await(()->requests.get()==1&&!((Boolean)field(view(),"loading")));check(opened.get()==0&&tiles().isEmpty(),"Disconnected input auto-opened");shot("02-empty");
        phase="stale-scope";values=movies;gate=new CountDownLatch(1);fixture();voice("busca Alien");await(()->requests.get()==1);scope="changed-fixture";gate.countDown();await(()->!((Boolean)field(view(),"loading")));check(opened.get()==0&&tiles().isEmpty(),"Stale source displayed or opened a result");gate=null;
        search("Alien");await(()->tiles().size()==6);check(opened.get()==0,"Retry after a source change auto-opened a result");
        phase="settings-and-reading";VelaVoice.firstResult(context,false);fixture();press(L10n.text("Voice and search"));check(hub.page()==VelaHub.SEARCH_SETTINGS,"Search settings cannot survive recreation");check(((View)((java.util.List<?>)field(hub,"controls")).get(0)).hasFocus(),"Opening voice preferences lost remote focus");shot("03-preference");press(L10n.text("Open first match"));check(VelaVoice.firstResult(context),"Settings did not persist first match");press(L10n.text("Show results"));check(!VelaVoice.firstResult(context),"Settings did not persist chooser");press(L10n.text("Back to search"));
        VelaReading.prefs(context).edit().putInt("text",2).commit();fixture();voice("busca Alien");await(()->tiles().size()==4);for(View tile:tiles()){Rect r=new Rect();check(tile.getGlobalVisibleRect(r)&&r.height()>0,"Large text result escaped the viewport");}shot("04-large-reading");
        if(!VelaEdition.lite(context))posterGallery();
        result.putString("result","PASS native Plex/Jellyfin posters, channel logos and programme images, page-scoped artwork release; visible/hidden/transparent/modal/expanded rail geometry with normal and reduced motion, compact voice surface and observer/animator/recogniser teardown; native dedicated search, bounded six/four-card pages, exact-first ranking, remote columns, round-trip provider paging with filters and failures, single-page footer focus, no provider calls for local paging, per-profile launch policy and portable settings, one-use first voice result, literal/keyboard chooser, typed target isolation, disconnected-input refusal, stale-source guard and integrated settings. Synthetic emulator data only.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{shot("failure");}catch(Exception ignored){}}
    finally{try{if(gate!=null)gate.countDown();if(hub!=null)ui(hub::close);if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(language!=null)L10n.choose(context,language);if(mode!=null){if(mode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,mode);}}catch(Exception ignored){}}
    finish(result.containsKey("error")?1:-1,result);}
}
