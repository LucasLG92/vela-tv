package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;

/** Owned-emulator composition checks. Real artwork stays in the disposable test APK. */
public final class AndroidHomeCompositionTest extends Instrumentation {
    private Context context; private HomeActivity activity; private CinemaHomeView home;
    private JSONArray catalog; private String profile,previous,phase="setup",fixture,captureLanguage="es";
    private final Bundle result=new Bundle();
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void set(Object o,String name,Object value)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);f.set(o,value);return;}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready{boolean ready()throws Exception;}
    void await(Ready r)throws Exception{long end=SystemClock.elapsedRealtime()+22000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(r.ready())return;Thread.sleep(80);}throw new AssertionError("Timeout: "+phase);}
    void call(String name,Class<?>[] types,Object...args){try{Method m=home.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(home,args);}catch(Exception e){throw new RuntimeException(e);}}
    void key(int k){sendKeyDownUpSync(k);waitForIdleSync();}
    TextView label(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=label(((ViewGroup)v).getChildAt(i),text);if(found!=null)return found;}return null;}
    void compositionChecks()throws Exception{
        List<View> cards=(List<View>)field(home,"cards");List<PlexClient.Film> films=(List<PlexClient.Film>)field(home,"posterFilms");List<ImageView> images=(List<ImageView>)field(home,"posterImages");
        ScrollView viewport=(ScrollView)field(home,"shelvesScroll");View play=(View)field(home,"play");check(play.getBottom()+16<viewport.getTop(),"Hero action overlaps the first heading");check(((View)field(home,"providerMark")).getTop()<170,"Home retains the empty header gap");
        TextView latest=label((View)field(home,"shelfList"),L10n.text("Recently added"));Rect visible=new Rect();check(latest!=null&&latest.getGlobalVisibleRect(visible)&&visible.height()>=latest.getHeight()*1.95f,"Latest uploads is not discoverable without scrolling");
        check(cards.get(3).getGlobalVisibleRect(visible)&&visible.height()>100,"The next row has no visible poster preview");
        for(int i=0;i<3;i++){View picture=(View)images.get(i).getParent();TextView time=label(cards.get(i),ContinueWatching.remaining(films.get(i)));check(time!=null&&time.getParent()==picture,"Playback time is outside the image");FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)time.getLayoutParams();check(p.bottomMargin>=8&&p.bottomMargin<=16,"Playback time is not adjacent to progress");check(cards.get(i).getHeight()-picture.getHeight()<=60,"Card retained the external provider/time spacer");}
    }
    // Count only the card bitmaps actually held by Home, once per allocation.
    void sampleCards()throws Exception{
        List<ImageView> images=(List<ImageView>)field(home,"posterImages");
        ui(()->{
            Set<Bitmap> seen=Collections.newSetFromMap(new IdentityHashMap<Bitmap,Boolean>());
            int bytes=0;
            for(ImageView image:images){
                if(!(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable))continue;
                Bitmap b=((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap();
                if(seen.add(b))bytes+=b.getAllocationByteCount();
            }
            result.putInt("card_count",seen.size());
            result.putInt("card_bytes",bytes);
        });
    }
    void scrollBurst()throws Exception{
        // Recreate repeated scroll callbacks while a visible card needs its artwork.
        // A trailing debounce alone leaves this tile empty until input stops.
        ImageView target=((List<ImageView>)field(home,"posterImages")).get(0);
        Handler handler=new Handler(Looper.getMainLooper());
        java.util.concurrent.CountDownLatch end=new java.util.concurrent.CountDownLatch(1);
        boolean[] loaded={false};
        ui(()->{
            target.setImageDrawable(null);
            Runnable burst=new Runnable(){
                int pass;
                @Override public void run(){
                    if(target.getDrawable()!=null||pass++==30){
                        loaded[0]=target.getDrawable()!=null;end.countDown();return;
                    }
                    call("schedulePosters",new Class[]{});
                    handler.postDelayed(this,12);
                }
            };
            burst.run();
        });
        check(end.await(4,java.util.concurrent.TimeUnit.SECONDS)&&loaded[0],"Continuous scroll starved a visible card");
    }
    void artworkReturn(PlexClient.Film hero)throws Exception{
        phase="shared episode artwork";
        ImageView mark=(ImageView)field(home,"titleLogo");
        ImageView card=((List<ImageView>)field(home,"posterImages")).get(0);
        await(()->card.getDrawable()!=null&&(!demoLogo||mark.getDrawable()!=null));
        Object bg=field(home,"heroBitmap"),logo=mark.getDrawable();
        ImageView service=(ImageView)field(home,"providerMark");
        Object initialBadge=service.getDrawable();
        PlexClient.Film episode=hero.withAlternative(null);
        episode.key="episode-next";episode.title="Episode four";
        episode.positionMs=hero.positionMs+180000;episode.episodeLabel="S1 E4";
        Class<?>[] arg={PlexClient.Film.class};
        ui(()->call("selectFilm",arg,episode));
        await(()->(episode.provider+episode.key).equals(field(home,"heroKey")));
        check(bg!=null&&field(home,"heroBitmap")==bg&&mark.getDrawable()==logo,
                "Selecting an episode with the same artwork decoded it again");
        check(initialBadge!=null&&initialBadge==service.getDrawable(),"Same service rebuilt its header icon");
        result.putString("provider_mark","PASS same-service drawable reuse");
        check(episode.title.contentEquals(mark.getContentDescription())&&
                ContinueWatching.remaining(episode).contentEquals(((TextView)field(home,"remainingTime")).getText()),
                "Reusing an episode backdrop left stale title or playback time");
        ui(()->call("selectFilm",arg,hero));
        phase="artwork after brief pause";
        ui(()->{
            home.pause();
            // Artwork that completed between onPause and onResume has no bound view.
            card.setImageDrawable(null);mark.setImageDrawable(null);
            home.resume();
            // Keep the synthetic mixed-provider list instead of the emulator's empty Watch Next.
            try{set(home,"watchGeneration",(Integer)field(home,"watchGeneration")+1);}
            catch(Exception e){throw new AssertionError(e);}
        });
        await(()->card.getDrawable()!=null&&(!demoLogo||mark.getDrawable()!=null));
        check(field(home,"heroBitmap")==bg,"Returning to the same episode replaced its still");
        result.putString("artwork_return","PASS shared episode backdrop and logo, refreshed progress, missing card and logo on resume");
        phase="night home";
    }
    void posterFootChecks(View poster)throws Exception{
        await(()->poster.hasFocus()&&(Float)field(poster,"emphasis")>.99f);
        List<View> cards=(List<View>)field(home,"cards");
        List<ImageView> pictures=(List<ImageView>)field(home,"posterImages");
        Object action=field(home,"posterAction");
        check(action!=null&&field(poster,"action")==action,"Focused poster is missing its action");
        for(int i=0;i<cards.size();i++){
            check(cards.get(i)==poster||field(cards.get(i),"action")==null,"Multiple poster actions");
            ImageView image=pictures.get(i);
            check(image.getScaleX()==1f&&image.getScaleY()==1f&&image.getScaleType()==ImageView.ScaleType.FIT_CENTER,
                    "Home cropped source artwork with clean library posters enabled");
        }
        TextView play=(TextView)field(home,"play"),hint=(TextView)field(home,"connection");
        String foot=(String)field(action,"label");
        check(!play.isShown()&&(foot.contentEquals(play.getText())||foot.equals(L10n.text("Play"))),
                "The poster must own the current primary action");
        Object row=((List<?>)field(home,"shelves")).get(0);
        TextView heading=(TextView)field(row,"headingLabel"),position=(TextView)field(row,"counter");
        check(position.getAlpha()>.95f&&field(row,"marker")==null
                &&Math.abs(heading.getTop()+heading.getBaseline()-position.getTop()-position.getBaseline())<=2,
                "The active row needs a single count on the title baseline");
        Rect counter=new Rect(),help=new Rect(),rail=new Rect();
        check(position.getGlobalVisibleRect(counter)&&hint.getGlobalVisibleRect(help)
                &&counter.right<help.left&&Math.abs(counter.centerY()-help.centerY())<=4
                &&hint.getLayout().getEllipsisCount(0)==0,"Long press hint overlaps the row or is truncated");
        check(((TextView)field(home,"pageTitle")).getText().toString().startsWith("↑")
                &&((View)field(row,"rail")).getGlobalVisibleRect(rail),"Missing route back to the queue");
        Matrix global=new Matrix();poster.transformMatrixToGlobal(global);
        RectF footer=new RectF(0,poster.getHeight(),poster.getWidth(),poster.getHeight()+VelaPosterCard.Action.HEIGHT);
        global.mapRect(footer);
        check(rail.left<=footer.left&&rail.right>=footer.right&&rail.bottom>=footer.bottom,
                "The viewport cuts off the selected action");
        // Verify actual GPU output outside the picture bounds, not only LayoutParams.
        Bitmap frame=getUiAutomation().takeScreenshot();
        try{
            int fill=frame.getPixel(Math.round(footer.left+footer.width()*.05f),Math.round(footer.centerY()));
            check(Color.red(fill)>165&&Color.green(fill)>165&&Color.blue(fill)>165,"The footer did not draw below the artwork");
        }finally{frame.recycle();}
        result.putString("poster_action","PASS single visible action, full covers, visible hint and footer");
    }
    void headerAlignment()throws Exception{
        View heading=(View)field(home,"pageTitle"),widgets=(View)field(home,"headerStatus");
        check(Math.abs(heading.getTop()+heading.getHeight()/2-widgets.getTop()-widgets.getHeight()/2)<=2,
                "Home title and clock are on different axes");
    }
    void nightChecks()throws Exception{
        phase="night home";
        List<View> cards=(List<View>)field(home,"cards");
        List<PlexClient.Film> films=(List<PlexClient.Film>)field(home,"posterFilms");
        TextView remaining=(TextView)field(home,"remainingTime");
        View play=(View)field(home,"play");
        ProgressBar progress=(ProgressBar)field(home,"heroProgress");
        ui(play::requestFocus);
        PlexClient.Film hero=(PlexClient.Film)field(home,"selected");
        check(hero.continuing&&remaining.isShown()&&progress.isShown(),"Resume lacks actual playback progress");
        check(remaining.getText().toString().equals(ContinueWatching.remaining(hero)),"Wrong remaining time");
        View service=(View)field(home,"providerMark");TextView info=(TextView)field(home,"meta");
        check(!info.getText().toString().contains("4K")&&!info.getText().toString().contains("★")&&info.getLayout().getEllipsisCount(0)==0,"Queue headline is crowded");
        check(service.getRight()<info.getLeft()&&info.getBottom()<play.getTop(),"Episode information overlaps the provider or action");
        check(play.getRight()<progress.getLeft()&&progress.getRight()<remaining.getLeft()&&Math.abs(remaining.getTop()+remaining.getHeight()/2-play.getTop()-play.getHeight()/2)<=2,"Progress is not beside Play");
        List<?> shelves=(List<?>)field(home,"shelves");
        List<PlexClient.Film> queue=(List<PlexClient.Film>)field(home,"resumeQueue");
        check(queue.size()==4&&queue.get(0)==hero,"Resume should lead the queue");
        check(((TextView)field(home,"pageTitle")).getText().toString().startsWith(L10n.text("Continue watching")),"Wrong heading");
        headerAlignment();
        Object recent=shelves.get(0);
        TextView recentTitle=(TextView)field(recent,"headingLabel");
        check(recentTitle.getText().toString().equals(L10n.text("Recently added"))&&recentTitle.getGlobalVisibleRect(new Rect()),"Recently added is not visible below Resume");
        List<View> recentCards=(List<View>)field(recent,"items");
        int expandedTop=((View)field(home,"shelvesScroll")).getTop();
        View poster=recentCards.get(0),strip=(View)field(home,"resumeStrip");
        check(!films.get(0).continuing&&Math.abs(poster.getHeight()/(float)poster.getWidth()-1.5f)<.02f,"Opening rows lost their card formats");
        check(play.getBottom()<expandedTop&&strip.getBottom()<expandedTop&&remaining.getRight()<strip.getLeft(),"Queue overlaps the gallery or time");
        check(!((View)field(home,"link")).isShown()&&!((View)field(home,"detailsButton")).isShown(),"Duplicate hero actions");
        if(demoLogo)await(()->((View)field(home,"titleLogo")).isShown()&&!((View)field(home,"title")).isShown());
        Object[] tiles=(Object[])field(strip,"tiles");
        Object retained=tiles[1];
        ImageView reused=(ImageView)field(retained,"art");
        await(()->reused.getDrawable()!=null);
        Object drawable=reused.getDrawable();
        check(field(retained,"film")==queue.get(2),"Unexpected preview order");
        shot("home");
        check((Boolean)field(home,"comfortable"),"Reading preference missing");
        await(()->(Boolean)field(home,"quiet")&&((View)field(home,"shelvesScroll")).getAlpha()==0f);
        shot("cinema");
        check(((View)field(home,"shelvesScroll")).getAlpha()==0f&&play.hasFocus(),"Cinema mode did not keep primary action");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(!(Boolean)field(home,"quiet")&&((View)field(home,"shelvesScroll")).getAlpha()==1f,"Remote did not wake Home");
        check(play.hasFocus()&&field(home,"selected")==queue.get(1),"Right must change the programme without dropping focus");
        check(field(retained,"film")==queue.get(2)&&reused.getDrawable()==drawable&&((FrameLayout.LayoutParams)((View)retained).getLayoutParams()).leftMargin==0,
                "The next preview was reloaded instead of moving in place");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->field(home,"heroKey").equals(hero.provider+hero.key)&&field(home,"heroBitmap")!=null);
        artworkReturn(hero);
        sampleCards();
        scrollBurst();
        Object initialArt=field(home,"heroBitmap");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        shot("home-sidebar");
        // The last physical line under the artwork used to shine through at 720p.
        Bitmap frame=getUiAutomation().takeScreenshot();
        try{
            int y=820*frame.getHeight()/1080;
            int x=frame.getWidth()*2/3;
            int excess=0;
            for(;x<frame.getWidth()-24;x++){
                int edge=Color.red(frame.getPixel(x,y));
                int neighbour=Math.max(Color.red(frame.getPixel(x,y-1)),Color.red(frame.getPixel(x,y+1)));
                if(edge>neighbour+3)excess++;
            }
            check(excess<8,"Bright line at the lower edge of the Home backdrop");
        }finally{frame.recycle();}
        ProgressBar sidebarProgress=(ProgressBar)field(home,"captionProgress");
        check(sidebarProgress.isShown()&&sidebarProgress.getProgress()==progress.getProgress(),"Drawer lost playback position");
        check(initialArt!=null&&field(home,"heroBitmap")==initialArt&&((View)field(home,"sidebarCaption")).isShown(),
                "Opening the sidebar should reuse the selected title's still");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(activity.getCurrentFocus()==play,"Closing the sidebar lost the primary action");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        PlexClient.Film video=(PlexClient.Film)field(home,"selected");
        check(play.hasFocus()&&video==queue.get(1)&&video.tvSource&&video.continuing,"The multi-service queue is not reachable");
        await(()->field(home,"heroKey").equals(video.provider+video.key));
        TextView title=(TextView)field(home,"title");
        check(title.getLayout().getHeight()<=title.getHeight()&&title.getBottom()+18<=((View)field(home,"providerMark")).getTop(),"Long title crowds the provider or clips a line");
        check(!title.getText().toString().contains(" · ")&&video.title.equals(title.getText()+" · "+((TextView)field(home,"meta")).getText()),"Video subtitle missing or split incorrectly");
        shot("continue");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(activity.getCurrentFocus()==recentCards.get(1)&&!remaining.isShown()&&!progress.isShown(),"Down skipped the matching Recently added column");
        for(Object tile:tiles)check(field(tile,"film")==null&&field(tile,"job")==null&&((ImageView)field(tile,"art")).getDrawable()==null,
                "A collapsed preview retained artwork or a pending request");
        check(!strip.isShown()&&((View)field(home,"shelvesScroll")).getTop()<expandedTop&&!play.isShown(),"Poster mode did not free room for the rows");
        PlexClient.Film latest=(PlexClient.Film)field(home,"selected");
        await(()->field(home,"heroKey").equals(latest.provider+latest.key)&&field(home,"heroBitmap")!=null);
        await(()->((View)field(home,"synopsis")).isShown());
        shot("latest");
        posterFootChecks(recentCards.get(1));
        headerAlignment();
        // Reverse in the same frame. Even on this single-shelf fixture, the
        // requested scroll must have no pending animation to a stale target.
        ui(()->{
            call("revealShelf",new Class[]{int.class},80);
            call("revealShelf",new Class[]{int.class},0);
        });
        android.animation.ValueAnimator movement=(android.animation.ValueAnimator)field(home,"shelfMotion");
        check((movement==null||!movement.isRunning())&&recentCards.get(1).hasFocus()
                &&((ScrollView)field(home,"shelvesScroll")).getScrollY()==0,"A reversed scroll left the current poster");
        result.putString("shelf_return","PASS immediate cancellation, title and widget alignment");
        check(((TextView)field(home,"synopsis")).getText().toString().contains("Drama"),"Cached genre missing");
        ui(()->home.onKey(new KeyEvent(1,2,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,16)));
        check(recentCards.get(4).hasFocus(),"Held Right should accelerate");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(play.hasFocus(),"Up lost the queue");
        headerAlignment();
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(recentCards.get(4).hasFocus(),"The detour to Resume reset the poster column");
        ui(()->home.onKey(new KeyEvent(1,2,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,16)));
        check(recentCards.get(1).hasFocus(),"Held Left should restore the column");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(play.hasFocus()&&field(home,"selected")==video&&strip.isShown(),"Up did not restore the queue selection");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(field(home,"selected")==queue.get(2),"Prime Video not reachable");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(recentCards.get(2).hasFocus(),"Changing the queue item retained a stale return column");
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(field(home,"selected")==hero,"Right should cycle through the queue");
        if(demoLogo)await(()->((View)field(home,"titleLogo")).isShown()&&!((View)field(home,"title")).isShown());
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        check((Boolean)field(home,"sidebarOpen"),"Sidebar is not reachable");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        List<View> sections=(List<View>)field(home,"sideButtons");
        check(sections.get(6).hasFocus(),"Down from Home did not select Live TV");
        shot("sidebar");
        View caption=(View)field(home,"sidebarCaption");
        View rail=(View)field(home,"sidebar"),foreground=(View)field(home,"surface");
        check(caption.isShown()&&caption.getLeft()>rail.getRight()&&caption.getBottom()<=1080,
                "Expanded menu should leave room for the film caption");
        check(foreground.getAlpha()==0f&&((View)field(home,"wallpaper")).getAlpha()==1f
                &&((TextView)field(home,"captionTitle")).getText().toString().equals(L10n.text("Live TV")),
                "Television must replace the previous video caption without loading a second backdrop");
        ui(sections.get(1)::requestFocus);shot("movie-preview");
        check(!((TextView)field(home,"captionDetail")).getText().toString().isEmpty(),"No local movies in preview");
        seriesSidebarChecks(sections,hero);
        ui(sections.get(6)::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(!caption.isShown()&&foreground.getAlpha()==1f&&((View)field(home,"sharedHeader")).getAlpha()==1f
                &&((View)field(home,"headerStatus")).isShown(),"Closing the menu lost the shelves or widgets");
        check(activity.getCurrentFocus()==play&&!((Boolean)field(home,"sidebarOpen")),"Right should restore Home without opening Live TV");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_BACK);
        check(activity.getCurrentFocus()==poster,"Back should restore the exact card");
        PlexClient.Film prior=(PlexClient.Film)field(home,"selected");
        await(()->(prior.provider+prior.key).equals(field(home,"heroKey"))&&field(home,"heroBitmap")!=null);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        ui(sections.get(2)::requestFocus);
        await(()->field(home,"seriesFilm")!=null&&(hero.provider+hero.key).equals(field(home,"heroKey"))
                &&field(home,"heroBitmap")!=null);
        check(field(home,"selected")==prior&&sections.get(2).hasFocus(),"Preview changed the selected poster");
        key(KeyEvent.KEYCODE_BACK);
        await(()->(prior.provider+prior.key).equals(field(home,"heroKey"))&&field(home,"heroBitmap")!=null);
        check(activity.getCurrentFocus()==poster&&field(home,"seriesFilm")==null
                &&field(home,"seriesLogo")==null&&field(field(home,"seriesPreview"),"logo")==null,
                "Back did not release the series artwork and restore the original poster");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->(Boolean)field(home,"livePage"));
    }
    void seriesSidebarChecks(List<View> sections,PlexClient.Film hero)throws Exception{
        phase="sidebar episode preview";
        Object before=field(home,"heroBitmap");
        VelaMoviePreview movies=(VelaMoviePreview)field(home,"moviePreview");
        check(movies!=null&&movies.isShown()&&!movies.isFocusable()&&sections.get(1).hasFocus(),
                "The movies preview must leave focus in the sidebar");
        Bitmap[] covers=(Bitmap[])field(movies,"covers");
        for(Bitmap cover:covers){
            if(cover==null)continue;
            boolean shared=false;
            for(ImageView image:(List<ImageView>)field(home,"posterImages"))
                if(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable
                        &&((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap()==cover)shared=true;
            check(shared,"Movie preview allocated a different bitmap");
        }
        int movieTop=((View)field(home,"sidebarCaption")).getTop();
        check(movieTop>0&&movies.getHeight()==CinemaHomeView.SidebarHeading.HEIGHT,"Movie caption is clipped");
        check(((String)field(field(movies,"heading"),"source")).contains("Plex"),"Movie preview lost its common service");
        List<PlexClient.Film> top=new ArrayList<>();
        for(PlexClient.Film f:(List<PlexClient.Film>)field(home,"posterFilms"))
            if("movie".equals(f.type)&&top.size()<3)top.add(f);
        check(top.size()==3,"Missing fixture movies");
        ui(()->{
            try{
                VelaMoviePreview partial=new VelaMoviePreview(activity);
                for(int n=0;n<=3;n++){
                    String description=partial.bind(top,n>2?covers[0]:null,n>1?covers[1]:null,n>0?covers[2]:null);
                    for(PlexClient.Film film:top)check(description.contains(film.title),"Missing artwork suppressed an available title");
                    if(n>0)check(((Bitmap[])field(partial,"covers"))[2]==covers[2],"A missing first poster discarded the third one");
                    partial.clear();
                    for(Bitmap b:(Bitmap[])field(partial,"covers"))check(b==null,"Partial preview retained a bitmap");
                }
            }catch(Exception e){throw new RuntimeException(e);}
        });
        Object original=field(home,"extraResume");
        PlexClient.Film one=hero.withAlternative(null),two=hero.withAlternative(null);
        one.title="The Mandalorian";one.seriesKey="preview-1";one.key="episode-preview-1";
        one.episodeLabel="S3 · E5";one.lastPlayedMs=hero.lastPlayedMs-1000;
        two.title="Breaking Bad";two.seriesKey="preview-2";two.key="episode-preview-2";
        two.episodeLabel="S4 · E7";two.lastPlayedMs=hero.lastPlayedMs-2000;
        PlexClient.Film next=hero.withAlternative(null);
        next.nextEpisode=true;next.key="preview-next";
        check(VelaSeriesPreview.episodes(Arrays.asList(next,hero,hero,one,two)).equals(Arrays.asList(hero,one,two)),
                "Series must choose distinct episodes with actual progress first");
        try{
            ui(()->{try{set(home,"extraResume",Arrays.asList(one,two));}catch(Exception e){throw new RuntimeException(e);}});
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(()->field(home,"seriesFilm")!=null);
            View scene=(View)field(home,"seriesPreview");
            check(scene.isShown()&&!scene.isFocusable()&&sections.get(2).hasFocus(),"Series took focus away from the capsule");
            check(before!=null&&before==field(home,"heroBitmap")&&field(home,"selected")==hero,
                    "Preview reloaded the current backdrop or changed the Home selection");
            for(Bitmap cover:(Bitmap[])field(movies,"covers"))
                check(cover==null,"The hidden movie preview retained a poster");
            check(((TextView)field(home,"captionDetail")).getCompoundDrawables()[0]==null,"A hidden preview retained a thumbnail");
            for(ImageView icon:(List<ImageView>)field(home,"appIcons")){
                if(((View)icon.getParent()).getVisibility()==View.VISIBLE)
                    check(icon.isShown()&&icon.getAlpha()>0&&icon.getDrawable()!=null,"Pinned app icon hidden by series preview");
            }
            check((Integer)field(scene,"count")==2&&Arrays.equals((String[])field(scene,"names"),new String[]{one.title,two.title})
                    &&(Float)field(scene,"progress")==hero.progress&&ContinueWatching.remaining(hero).equals(field(scene,"time")),
                    "Wrong pending programmes or playback position in the sidebar");
            if(demoLogo)await(()->field(scene,"logo")!=null);
            shot("series-preview");
            check(((View)field(home,"sidebarCaption")).getTop()==movieTop
                    &&((View)field(home,"sharedHeader")).getAlpha()==0f,"Preview headings or widget visibility drifted");
            if(demoLogo)check(((RectF)field(scene,"logoBounds")).height()<=286.1f,"Series logo enlarged beyond the Home title");
            result.putString("sidebar_preview","PASS shared artwork, episode timing and two pending titles, no extra focus target");
        }finally{
            ui(()->{try{set(home,"extraResume",original);}catch(Exception e){throw new RuntimeException(e);}});
        }
    }
    void shot(String name)throws Exception{Thread.sleep(500);Bitmap b=getUiAutomation().takeScreenshot();check(b!=null&&(b.getWidth()==3840||fixture.equals("night")&&b.getWidth()==1280
                ||tourSample&&b.getWidth()==1920&&b.getHeight()==1080),"Expected 4K, HD Night or Full HD tour");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"composition-"+fixture+"-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
    JSONObject item(int id,boolean resume)throws Exception{JSONObject art=catalog.getJSONObject((id-101)%catalog.length());JSONObject j=new JSONObject().put("ratingKey",""+id).put("type",art.optString("type","movie")).put("title",art.getString("title")).put("summary",art.optString("summary")).put("year",art.optInt("year",2025)).put("duration",art.optInt("duration",120)*60000L).put("thumb","/library/metadata/"+id+"/thumb").put("art","/library/metadata/"+id+"/art").put("addedAt",1000+id).put("Genre",new JSONArray().put(new JSONObject().put("tag","Drama"))).put("audienceRating",8.6).put("Media",new JSONArray().put(new JSONObject().put("videoResolution","4k").put("audioCodec","eac3").put("audioChannels",6)));if(resume)j.put("viewOffset",35*60000L).put("lastViewedAt",5000);
        if(resume&&id==107){
            j.put("type","episode").put("ratingKey","1107").put("grandparentRatingKey","107")
             .put("grandparentTitle",art.getString("title")).put("parentIndex",1).put("index",3)
             .put("title",captureLanguage.equals("es")?"Mucho, mucho tiempo":"Long, Long Time");
            if(demoLogo)j.put("Image",new JSONArray().put(new JSONObject().put("type","clearLogo").put("url","/library/metadata/107/clearLogo/1")));
        }
        return j;}
    byte[] container(JSONArray a)throws Exception{return RefinementHttp.text(new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",a)).toString());}
    byte[] reply(URL u)throws Exception{String path=u.getPath();if(path.startsWith("/image/"))return RefinementHttp.asset(getContext(),path.substring(7));if(path.startsWith("/photo/")){String q=URLDecoder.decode(u.getQuery(),"UTF-8");if(q.contains("/clearLogo/"))return RefinementHttp.asset(getContext(),"logo-demo.png");java.util.regex.Matcher m=java.util.regex.Pattern.compile("/metadata/([0-9]+)/").matcher(q);int id=m.find()?Integer.parseInt(m.group(1)):101;return RefinementHttp.asset(getContext(),(q.contains("/art")?"backdrop-":"poster-")+((id-101)%catalog.length()+1)+".jpg");}if(path.equals("/hubs"))return RefinementHttp.text("{\"MediaContainer\":{\"Hub\":[]}}");if(path.equals("/hubs/continueWatching")){
            JSONArray pending=new JSONArray().put(item(fixture.equals("night")?107:101,true));
            if(fixture.equals("night"))pending.put(item(101,true).put("lastViewedAt",2000));
            return container(pending);
        }if(path.equals("/library/recentlyAdded")){JSONArray a=new JSONArray();for(int i=102;i<113;i++)a.put(item(i,false));return container(a);}return null;}
    PlexClient.Film external(String title,String provider,String pkg,String image,long duration,long position,long played){PlexClient.Film f=new PlexClient.Film();f.key="demo-"+pkg;f.title=title;f.provider=provider;f.packageName=pkg;f.section=L10n.text("Continue watching");f.summary="";f.meta="";f.type="video";f.thumb=f.art="https://vela-fixture.invalid/image/"+image;f.durationMs=duration;f.positionMs=position;f.progress=(float)position/duration;f.lastPlayedMs=played;f.continuing=f.tvSource=f.landscape=true;f.thumbAspect=16f/9;return f;}
    private boolean memorySample,demoLogo,controlsSample,tourSample,recordSample;
    private static TextView findAction(View v,String action){
        if(v instanceof TextView&&v.isFocusable()&&((TextView)v).getText().toString().split("\\n")[0].equals(action))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=findAction(group.getChildAt(i),action);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void focusAction(View root,String key)throws Exception{
        TextView action=findAction(root,L10n.text(key));
        check(action!=null,"Missing action "+key);
        ui(action::requestFocus);
        check(action.hasFocus(),"Cannot focus "+key);
    }
    private void demoWeather(){
        ui(()->{try{
            HomeStatusView status=(HomeStatusView)field(home,"headerStatus");
            set(status,"snapshot",new AmbientWeather.Snapshot(captureLanguage.equals("en")?"Reykjavik · Demo":"Reikiavik · Demo","",4,3,true,System.currentTimeMillis()));
            status.updateClock();
        }catch(Exception e){throw new RuntimeException(e);}});
    }
    private void turn(String frame)throws Exception{
        if(recordSample)SystemClock.sleep(1150);
        else if(frame!=null)shot(frame);
        else SystemClock.sleep(250);
    }
    private void tourChecks()throws Exception{
        phase="queued previews";
        View play=(View)field(home,"play"),scroll=(View)field(home,"shelvesScroll");
        List<View> cards=(List<View>)field(home,"cards"),sections=(List<View>)field(home,"sideButtons");
        TextView heading=(TextView)field(home,"pageTitle");
        VelaResumeStrip strip=(VelaResumeStrip)field(home,"resumeStrip");
        View[] tiles=(View[])field(strip,"tiles");
        ui(play::requestFocus);
        await(()->((ImageView)field(tiles[0],"art")).getDrawable()!=null);
        List<PlexClient.Film> resume=(List<PlexClient.Film>)field(home,"resumeQueue");
        for(int i=0;i<tiles.length;i++){
            PlexClient.Film preview=resume.get(i+1);
            String expected=preview.remainingMs()>0&&!preview.nextEpisode?ContinueWatching.duration(preview.remainingMs()):null;
            check(Objects.equals(expected,field(tiles[i],"remaining")),"Preview time belongs to a different title");
        }
        check(heading.getText() instanceof android.text.Spanned&&((android.text.Spanned)heading.getText())
                .getSpans(0,heading.length(),VelaResumeStrip.Steps.class).length==1,"Missing queue position");
        SystemClock.sleep(500);
        View original;
        try(ParcelFileDescriptor recording=recordSample?getUiAutomation().executeShellCommand(
                "screenrecord --size 1280x720 --time-limit 20 --bit-rate 6500000 /sdcard/Movies/vela-tour.mp4"):null){
            turn("home");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);turn("continue");
            check(play.hasFocus()&&heading.getText().toString().contains("2 / 4"),"Queue indicator did not follow selection");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);turn("prime");
            for(View tile:tiles)check(tile.getTranslationX()==0,"Preview did not settle");
            key(KeyEvent.KEYCODE_DPAD_DOWN);turn("latest");
            check(cards.get(2).hasFocus()&&scroll.getTranslationY()==0,"Poster row did not settle on the matching card");
            TextView copy=(TextView)field(home,"synopsis"),hint=(TextView)field(home,"connection");
            TextView meta=(TextView)field(home,"meta");
            check(copy.isShown()&&copy.getTop()>meta.getBottom()&&copy.getBottom()<scroll.getTop(),
                    "Description, service and row must not overlap");
            posterFootChecks(cards.get(2));
            check(((View)field(home,"resumeStrip")).getBottom()-scroll.getTop()<130,"Excess movement on Down");
            List<ImageView> posters=(List<ImageView>)field(home,"posterImages");
            check(posters.get(2).getScaleX()==1f&&posters.get(2).getScaleY()==1f,"Focused artwork did not reveal its edges");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);turn(null);
            key(KeyEvent.KEYCODE_DPAD_RIGHT);turn("poster");
            phase="same section";
            original=cards.get(4);
            check(original.hasFocus(),"Wrong source card");
            check(posters.get(2).getScaleX()==1f&&posters.get(4).getScaleX()==1f,"Artwork frame lost after moving right");
            posterFootChecks(original);
            key(KeyEvent.KEYCODE_BACK);turn("rail");
            check(sections.get(0).hasFocus(),"Back did not open the Home rail");
            key(KeyEvent.KEYCODE_DPAD_CENTER);turn(null);
            check(original.hasFocus()&&cards.get(4)==original,"OK recreated the already selected section");
            key(KeyEvent.KEYCODE_DPAD_UP);turn("return");
            check(!copy.isShown()&&!hint.isShown(),"Poster details leaked into resume");
            check(play.hasFocus()&&scroll.getTranslationY()==0&&heading.getText().toString().contains("3 / 4"),
                    "Returning to the queue lost position or did not settle");
            key(KeyEvent.KEYCODE_DPAD_DOWN);turn(null);
            check(original.hasFocus(),"Lost poster after queue detour");
            phase="section roundtrip";
            key(KeyEvent.KEYCODE_BACK);
            ui(sections.get(4)::requestFocus);turn(null);
            key(KeyEvent.KEYCODE_DPAD_CENTER);demoWeather();turn("apps");
            check(field(home,"panels")!=null,"Apps not opened");
            if(recordSample){
                key(KeyEvent.KEYCODE_DPAD_RIGHT);SystemClock.sleep(400);
                key(KeyEvent.KEYCODE_DPAD_RIGHT);SystemClock.sleep(400);
                key(KeyEvent.KEYCODE_CHANNEL_UP);SystemClock.sleep(950);
                key(KeyEvent.KEYCODE_CHANNEL_DOWN);SystemClock.sleep(950);
            }
            ui(sections.get(0)::requestFocus);turn(null);
            key(KeyEvent.KEYCODE_DPAD_CENTER);demoWeather();turn("restored");
            check(cards.get(4).hasFocus()&&field(home,"panels")==null,"Home lost the previous poster");
            check(copy.isShown()&&hint.isShown(),"Details were not restored with the poster");
            if(recording!=null)try(InputStream pipe=new ParcelFileDescriptor.AutoCloseInputStream(recording)){
                while(pipe.read()!=-1){}
            }
        }
        if(!recordSample){
            phase="poster long press";
            long pressed=SystemClock.uptimeMillis();
            sendKeySync(new KeyEvent(pressed,pressed,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
            try{SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+200);}
            finally{sendKeySync(new KeyEvent(pressed,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));}
            await(()->field(home,"detailSheet")!=null);
            check(!((View)field(home,"synopsis")).isShown(),"Preview visible through detail sheet");
            shot("details");
            key(KeyEvent.KEYCODE_BACK);
            await(()->field(home,"detailSheet")==null&&cards.get(4).hasFocus()&&((View)field(home,"synopsis")).isShown());
        }
        phase="interrupted artwork";
        ImageView background=(ImageView)field(home,"backdrop");
        await(()->background.getDrawable()!=null&&background.getAlpha()==1);
        ui(()->call("retireBackdrop",new Class<?>[]{}));
        await(()->background.getDrawable()==null&&field(home,"heroBitmap")==null);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->background.getDrawable()!=null&&background.getAlpha()==1);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->cards.get(4).hasFocus()&&background.getDrawable()!=null&&background.getAlpha()==1);
        phase="section rebuild";
        ui(()->home.navigateSection(1));
        ui(()->home.navigateSection(0));
        check(cards.get(4).hasFocus()&&cards.get(4)!=original,"Did not restore title across library rebuild");
        View surface=(View)field(home,"surface");
        View header=(View)field(home,"sharedHeader");
        check(heading.getParent()==header&&((View)field(home,"headerStatus")).getParent()==header,
                "The title or clock travels with the library");
        ui(()->sections.get(0).requestFocus());
        check(surface.getTranslationX()==0&&surface.getTranslationY()==0&&scroll.getTranslationY()==0,
                "Opening rail left section in motion");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        phase="reduced motion";
        Visuals.prefs(context).edit().putBoolean("reducedMotion",true).commit();
        ui(()->VelaFocus.enter(surface));
        check(surface.getTranslationX()==0&&surface.getTranslationY()==0,"Reduced motion moved section");
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(scroll.getTranslationY()==0,"Reduced motion moved shelves");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        for(View tile:tiles)check(tile.getTranslationX()==0,"Reduced motion moved queue");
        result.putString("tour","PASS navigation, preserved identity, rail interruption and reduced motion");
        phase="resume-only feed received while away";
        await(()->!(Boolean)field(home,"loading"));
        VelaLayout.save(context,VelaLayout.read(context).put("hidden",new JSONArray(VelaLayout.EXTRA_ROWS).put("recent").put("library")));
        ui(()->{call("refresh",new Class<?>[0]);home.pause();});
        await(()->!(Boolean)field(home,"loading")&&(Boolean)field(home,"libraryDirty"));
        List<PlexClient.Film> fresh=(List<PlexClient.Film>)field(home,"films");
        check(!fresh.isEmpty(),"Empty resume fixture");
        for(PlexClient.Film f:fresh)check(f.continuing,"Expected a resume-only result");
        ui(home::resume);
        check(field(home,"films")==fresh&&!(Boolean)field(home,"libraryDirty"),
                "Resuming Home replaced the background result with the older poster cache");
        result.putString("resume_feed","PASS fresh resume results retained after pause");
    }
    private void controlChecks()throws Exception{
        phase="continue-controls";
        View play=(View)field(home,"play");
        ui(play::requestFocus);
        List<PlexClient.Film> queue=(List<PlexClient.Film>)field(home,"resumeQueue");
        check(queue.size()==4,"Expected mixed sources");
        PlexClient.Film first=queue.get(0),clip=queue.get(1),next=queue.get(2);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->play.hasFocus()&&field(home,"selected")==clip);
        await(()->field(home,"heroKey").equals(clip.provider+clip.key));
        key(KeyEvent.KEYCODE_MENU);
        await(()->field(home,"detailSheet")!=null);
        View sheet=(View)field(home,"detailSheet");
        focusAction(sheet,"Hide from Continue watching");
        ImageView cover=(ImageView)field(sheet,"image");
        await(()->cover.getWidth()>cover.getHeight()&&cover.getDrawable()!=null);
        check(Math.abs(cover.getWidth()/(float)cover.getHeight()-cover.getDrawable().getIntrinsicWidth()/(float)cover.getDrawable().getIntrinsicHeight())<.015f,
                "Video cover is stretched or letterboxed");
        check(!((TextView)field(sheet,"metadata")).getText().toString().trim().startsWith("·"),"Empty metadata prefix");
        shot("hide");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->queue.size()==3&&play.hasFocus());
        check(!queue.contains(clip)&&field(home,"selected")==next,"Wrong title after hiding");
        check(VelaResumeHidden.count(context)==1,"No local hide record");
        ui(()->call("showFilms",new Class[]{}));
        check(queue.size()==3&&!queue.contains(clip),"Reload lost hidden selection");
        List<PlexClient.Film> probe=new ArrayList<>(Arrays.asList(first,clip));
        long position=clip.positionMs;
        clip.positionMs=position+1;
        VelaResumeHidden.filter(context,probe);
        check(probe.size()==2&&VelaResumeHidden.count(context)==0,"Later playback failed to bring back the clip");
        clip.positionMs=position;
        check(VelaResumeHidden.hide(context,first)&&VelaResumeHidden.hide(context,clip),"Hide two items");
        String other=VelaWorkspace.create(context,"Other");
        try{
            VelaWorkspace.select(context,other);
            check(VelaResumeHidden.count(context)==0,"Another profile inherited hidden items");
            VelaResumeHidden.restore(context);
        }finally{VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);}
        check(VelaResumeHidden.count(context)==2,"Restoring affected another profile");
        ui(()->activity.tools(6));
        await(()->field(activity,"hub")!=null);
        View hub=(View)field(activity,"hub");
        focusAction(hub,"Restore hidden titles");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(findAction(hub,L10n.text("Cancel")).hasFocus(),"Restore should default to Cancel");
        key(KeyEvent.KEYCODE_BACK);
        check(VelaResumeHidden.count(context)==2,"Cancel should preserve hidden titles");
        focusAction(hub,"Restore hidden titles");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        key(KeyEvent.KEYCODE_DPAD_UP);
        // The confirmation should be readable after Android dismisses the previous toast.
        Thread.sleep(2200);
        check(findAction(hub,L10n.text("Restore hidden titles")).hasFocus(),"Restore lost focus");
        shot("restore");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->VelaResumeHidden.count(context)==0);
        check(findAction(hub,L10n.text("Restore hidden titles"))==null,"Stale restore action");
        check(ContinueWatching.personalized(context,Arrays.asList(first),Collections.emptyList(),Arrays.asList(clip)).size()==2,"Restored entries unavailable");
        result.putString("hidden","PASS local dismissal, retained queue focus, progress recovery, independent profiles, cancel and restore");
    }
    public void onCreate(Bundle b){super.onCreate(b);fixture=b.getString("fixture","after");
        memorySample=fixture.equals("night-memory");
        controlsSample=fixture.equals("night-controls");
        recordSample=fixture.equals("night-record");
        tourSample=recordSample||fixture.equals("night-tour");
        if(memorySample||controlsSample||tourSample)fixture="night";
        captureLanguage=b.getString("language","es");start();}
    public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        check(!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"No personal accounts allowed");
        demoLogo=Arrays.asList(getContext().getAssets().list("")).contains("logo-demo.png");
        catalog=new JSONArray(new String(RefinementHttp.asset(getContext(),"catalog.json"),java.nio.charset.StandardCharsets.UTF_8));RefinementHttp.install(this::reply);
        previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Demo");VelaWorkspace.select(context,profile);L10n.choose(context,captureLanguage);Ui.init(context);Personalization.prepare(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();VelaStyle.apply(context,VelaStyle.CINEMA);
        if(fixture.equals("night")&&!memorySample){
            Appearance.set(context,"size",1);
            Visuals.prefs(context).edit().putBoolean("comfortable",true).putBoolean("cleanPosters",true).putBoolean("cinemaIdle",true).commit();
        }
        if(!fixture.equals("night"))VelaLayout.save(context,VelaLayout.read(context).put("hero","cinema"));
        String eveningShow=captureLanguage.equals("en")?"Movie night":"Cine de noche";
        if(fixture.equals("widgets")){VelaWidgets.State widgets=VelaWidgets.read(context);widgets.items.clear();widgets.items.addAll(Arrays.asList("clock","weather","programme","shortcut"));widgets.format=1;widgets.shortcut="tv";VelaWidgets.save(context,widgets);long now=System.currentTimeMillis()/1000;VelaShows.prefs(context).edit().putString("rules",new JSONArray().put(eveningShow).toString()).putString("airings",new JSONArray().put(new JSONObject().put("title",eveningShow).put("channel","La 1").put("start",now+1800).put("end",now+7200)).toString()).commit();}
        PlexClient plex=new PlexClient(context);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverId","composition-"+SystemClock.elapsedRealtime()).putString("serverToken","fixture-session").putString("serverName",captureLanguage.equals("en")?"Demo Library":"Biblioteca Demo").commit();LibraryClient.activate(context,"Plex");
        phase="home";activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");await(()->((List<?>)field(home,"posterFilms")).size()>=10);await(()->field(home,"heroBitmap")!=null);
        PlexClient.Film youtube=external(captureLanguage.equals("en")?"Dune: Part Two · Official trailer":"Dune: Parte dos · Tráiler oficial","YouTube",TvSuggestions.YOUTUBE,"youtube-dune.jpg",180000,60000,4000000),prime=external("Reacher","Prime Video","com.amazon.amazonvideo.livingroom","prime-reacher.jpg",3000000,1020000,3000000);prime.episodeLabel=captureLanguage.equals("en")?"S1 · E2":"T1 · E2";
        ui(()->{try{set(home,"watchGeneration",(Integer)field(home,"watchGeneration")+1);set(home,"watchNext",Arrays.asList(youtube,prime));call("showFilms",new Class[]{});}catch(Exception e){throw new RuntimeException(e);}});
        demoWeather();
        if(fixture.equals("widgets")){long now=System.currentTimeMillis()/1000;ui(()->VelaShows.replace(context,Collections.singletonList(new VelaShows.Airing(eveningShow,"La 1",now+1800,now+7200))));}
        await(()->{for(ImageView v:(List<ImageView>)field(home,"posterImages"))if(v.getGlobalVisibleRect(new Rect())&&v.getDrawable()==null)return false;return true;});
        if(memorySample){
            // A stable scene before taking screenshots or starting D-pad animations.
            SystemClock.sleep(650);
            sampleCards();
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("loaded_home_pss_kib",Debug.getPss());
            List<View> posters=(List<View>)field(((List<?>)field(home,"shelves")).get(0),"items");
            List<ImageView> pictures=(List<ImageView>)field(home,"posterImages");
            List<View> cards=(List<View>)field(home,"cards");
            android.util.LruCache<?,?> cache=(android.util.LruCache<?,?>)field(field(home,"images"),"images");
            result.putInt("before_cache_kib",cache.size());
            ui(posters.get(0)::requestFocus);
            for(int i=1;i<posters.size();i++){
                key(KeyEvent.KEYCODE_DPAD_RIGHT);
                check(activity.getCurrentFocus()==posters.get(i),"Focus skipped a poster");
            }
            int last=cards.indexOf(posters.get(posters.size()-1));
            await(()->pictures.get(last).getDrawable()!=null);
            SystemClock.sleep(650);
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("end_pss_kib",Debug.getPss());
            result.putInt("end_cache_kib",cache.size());
            int misses=cache.missCount();
            for(int i=posters.size()-2;i>=0;i--)key(KeyEvent.KEYCODE_DPAD_LEFT);
            check(activity.getCurrentFocus()==posters.get(0),"First card not restored");
            int first=cards.indexOf(posters.get(0));
            await(()->pictures.get(first).getDrawable()!=null);
            SystemClock.sleep(650);
            result.putInt("return_cache_misses",cache.missCount()-misses);
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("return_pss_kib",Debug.getPss());
            // Isolate synchronous focus work from display timing and network latency.
            // Warm up both cards, then measure identical changes in one UI turn.
            ui(()->{
                for(int n=0;n<6;n++)check(posters.get(1-n%2).requestFocus(),"Focus warm-up failed");
                long before=Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated"));
                long start=Debug.threadCpuTimeNanos();
                for(int n=0;n<32;n++)check(posters.get(1-n%2).requestFocus(),"Focus move failed");
                result.putLong("focus_cpu_ns",(Debug.threadCpuTimeNanos()-start)/32);
                result.putLong("focus_allocated_bytes",(Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated"))-before)/32);
            });
            // Exercise a longer browsing session without changing the visible shelf.
            // Use 12 fixture files with 40 distinct URLs, five at a time. This
            // measures cache saturation separately from the real D-pad route.
            SystemClock.sleep(500);
            CinemaImages loader=(CinemaImages)field(home,"images");
            for(int page=0;page<8;page++){
                int startIndex=page*5;
                java.util.concurrent.CountDownLatch batch=new java.util.concurrent.CountDownLatch(5);
                ui(()->{
                    for(int i=startIndex;i<startIndex+5;i++){
                        String url="https://vela-fixture.invalid/image/poster-"+(i%12+1)+".jpg?entry="+i;
                        loader.loadTv(url,168,252,b->batch.countDown());
                    }
                });
                check(batch.await(6,java.util.concurrent.TimeUnit.SECONDS),"Poster batch did not finish");
            }
            System.gc();System.runFinalization();SystemClock.sleep(350);
            result.putLong("saturated_pss_kib",Debug.getPss());
            result.putInt("saturated_cache_kib",cache.size());
            check(cache.size()<=cache.maxSize(),"Artwork cache exceeded budget");
            // Simulate failed image deliveries followed by a successful, unchanged
            // metadata refresh. Keep this after the memory and CPU samples.
            phase="missing artwork after a library refresh";
            await(()->field(home,"heroBitmap")!=null&&field(home,"heroLoad")==null);
            View focused=posters.get(0);
            ImageView photo=pictures.get(first),background=(ImageView)field(home,"backdrop");
            List<PlexClient.Film> same=new ArrayList<>((List<PlexClient.Film>)field(home,"films"));
            ui(()->{
                try{set(home,"heroBitmap",null);}catch(Exception e){throw new RuntimeException(e);}
                photo.setImageDrawable(null);
                background.setImageDrawable(null);
                call("applyLibrary",new Class<?>[]{List.class},same);
            });
            await(()->photo.getDrawable()!=null&&background.getDrawable()!=null);
            check(focused==activity.getCurrentFocus()&&cards.get(first)==focused,"Image retry replaced the focused card");
            result.putString("image_recovery","PASS same card, restored poster and backdrop");
            result.putString("result","PASS populated Home memory sample");
        }else if(tourSample)tourChecks();else if(controlsSample)controlChecks();else if(fixture.equals("night"))nightChecks();else{
        ui(()->{try{((View)field(home,"play")).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});if(!fixture.equals("before"))compositionChecks();shot("home");
        List<View> cards=(List<View>)field(home,"cards");ui(cards.get(0)::requestFocus);shot("continue");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(activity.getCurrentFocus()==cards.get(1),"Right did not reach the next provider");if(!fixture.equals("before"))check(!((TextView)field(home,"meta")).getText().toString().trim().startsWith("·"),"Empty metadata left a leading separator");shot("youtube");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(activity.getCurrentFocus()==cards.get(2),"Right did not reach Prime Video");shot("prime");
        key(KeyEvent.KEYCODE_DPAD_DOWN);Thread.sleep(250);check(activity.getCurrentFocus()==cards.get(5),"Down skipped matching latest poster");shot("latest");
        key(KeyEvent.KEYCODE_DPAD_UP);check(activity.getCurrentFocus()==cards.get(2),"Up did not return to the resume row");
        ui(()->{try{((List<View>)field(home,"sideButtons")).get(0).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});shot("sidebar");
        }
        if(!memorySample)result.putString("result","PASS native mixed-provider home, original artwork, reserved HTTPS fixture, real D-pad traversal between providers and shelves, sidebar. No personal account or external network.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{shot("failure");}catch(Exception|AssertionError ignored){}}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
}
