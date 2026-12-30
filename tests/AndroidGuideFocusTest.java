package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Native painted guide: focus must not move text or resize the programme footprint. */
public final class AndroidGuideFocusTest extends Instrumentation {
    private Activity activity;private Context context;private String profile,previous,phase="setup";
    private TvTimelineView timeline;private LiveTvData.Channel channel;private LiveTvData.Programme current,next;
    private Map<String,List<LiveTvData.Programme>> schedule;private long from,now;
    private boolean archive;private int earlierWindows,categoryRequests;
    private final Bundle result=new Bundle();private LiveTvData.Programme described;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    void ui(Runnable action){
        Throwable[] failure={null};
        runOnMainSync(()->{try{action.run();}catch(Throwable t){failure[0]=t;}});
        waitForIdleSync();
        if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    static final class Text {
        final String value;final float x,y,top,bottom;
        Text(String v,float left,float baseline,Paint paint){value=v;x=left;y=baseline;top=baseline+paint.ascent();bottom=baseline+paint.descent();}
    }
    static final class RecordingCanvas extends Canvas {
        final List<Text> text=new ArrayList<>();final List<RectF> blocks=new ArrayList<>();
        RecordingCanvas(Bitmap target){super(target);}
        @Override public void drawText(String value,float x,float y,Paint paint){text.add(new Text(value,x,y,paint));super.drawText(value,x,y,paint);}
        @Override public void drawRoundRect(float left,float top,float right,float bottom,float rx,float ry,Paint paint){if(left>222&&top==TvTimelineView.HEADER)blocks.add(new RectF(left,top,right,bottom));super.drawRoundRect(left,top,right,bottom,rx,ry,paint);}
        Text title(String value){for(Text t:text)if(t.value.equals(value))return t;throw new AssertionError("Painted title missing: "+value);}
        Text cell(String value){
            for(Text t:text)if(t.y>TvTimelineView.HEADER&&t.x>260){
                if(t.value.equals(value))return t;
                if(t.value.endsWith("…")&&t.value.length()>8&&value.startsWith(t.value.substring(0,t.value.length()-1)))return t;
            }
            throw new AssertionError("Missing or unreadable programme cell "+value);
        }
        Text timing(float x){for(Text t:text)if(Math.abs(t.x-x)<1&&t.y>100&&t.value.contains("–"))return t;throw new AssertionError("Painted schedule missing");}
    }
    RecordingCanvas draw()throws Exception{final RecordingCanvas[] captured={null};ui(()->{Bitmap bitmap=Bitmap.createBitmap(1332,710,Bitmap.Config.ARGB_8888);RecordingCanvas canvas=new RecordingCanvas(bitmap);timeline.draw(canvas);captured[0]=canvas;bitmap.recycle();});return captured[0];}
    void same(RecordingCanvas before,RecordingCanvas after,String title)throws Exception{
        Text a=before.title(title),b=after.title(title);check(a.x==b.x&&a.y==b.y,"Focus moved the title baseline: "+a.y+" -> "+b.y);
        Text ta=before.timing(a.x),tb=after.timing(b.x);check(ta.x==tb.x&&ta.y==tb.y,"Focus moved the schedule baseline: "+ta.y+" -> "+tb.y);
        check(before.blocks.equals(after.blocks),"Focus resized the programme footprint");
    }
    public static final class AntennaHome extends LiteHomeActivity {
        @Override protected LiteAntennaData createAntennaData(){
            return new LiteAntennaData(this){
                boolean permitted(){return true;}
                boolean refreshGuide(List<LiveTvData.Channel> all,CancellationSignal cancel){return false;}
                List<LiveTvData.Channel> channels(CancellationSignal cancel){
                    List<LiveTvData.Channel> list=new ArrayList<>();
                    int count=VelaReading.rows(AntennaHome.this)+1;
                    for(int i=1;i<=count;i++)list.add(new LiveTvData.Channel(i,"test-input",""+i,
                            i==2?"Channel without listings":"Test channel "+i,false,true,false,"dvb:"+i));
                    return list;
                }
                Map<String,List<LiveTvData.Programme>> programmes(List<LiveTvData.Channel> page,long from,long to,CancellationSignal cancel){
                    List<LiveTvData.Programme> items=new ArrayList<>();
                    for(long t=from;t<to;t+=1800)items.add(new LiveTvData.Programme(t,t+1800,"Programme "+t,""));
                    return Collections.singletonMap(page.get(0).id,items);
                }
            };
        }
    }
    @Override public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{
        return name.equals(LiteHomeActivity.class.getName())?new AntennaHome():super.newActivity(loader,name,intent);
    }
    void liteHeaderPlacement()throws Exception{
        Method show=LiteHomeActivity.class.getDeclaredMethod("show",int.class,boolean.class);
        show.setAccessible(true);
        Field sceneField=LiteHomeActivity.class.getDeclaredField("scene");sceneField.setAccessible(true);
        FrameLayout scene=(FrameLayout)sceneField.get(activity);
        ui(()->{try{show.invoke(activity,1,false);}catch(Exception e){throw new RuntimeException(e);}});
        View art=scene.getChildAt(0);
        check(art instanceof VelaGuideBackdrop&&art.getWidth()==scene.getWidth()&&art.getHeight()==VelaGuideHeader.RULER+TvTimelineView.HEADER
            &&art.getTop()==0,"Lite guide header is inset or above its controls");
        Field guideField=LiteHomeActivity.class.getDeclaredField("guide");guideField.setAccessible(true);
        LiteAntennaGuide page=(LiteAntennaGuide)guideField.get(activity);
        // This fixture supplies programmes directly on emulators without a TV provider.
        Field observing=LiteAntennaGuide.class.getDeclaredField("observing");observing.setAccessible(true);
        if(!observing.getBoolean(page)){
            ui(()->{
                try{
                    observing.setBoolean(page,true);
                    try{page.reload(true);}finally{observing.setBoolean(page,false);}
                }catch(IllegalAccessException e){throw new AssertionError(e);}
            });
        }
        Field gridField=page.getClass().getDeclaredField("timeline");gridField.setAccessible(true);
        TvTimelineView grid=null;
        for(int n=0;n<100;n++){
            waitForIdleSync();grid=(TvTimelineView)gridField.get(page);
            if(grid!=null&&grid.isShown()&&activity.hasWindowFocus()&&grid.programme()!=null)break;
            SystemClock.sleep(50);
        }
        check(grid!=null&&grid.programme()!=null,"Lite antenna fixture did not load");
        TvTimelineView ready=grid;long start=ready.programme().start;
        ui(()->check(ready.requestFocus()&&ready.hasWindowFocus(),"Antenna guide is not ready for remote input"));
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(ready.programme().start>start&&!ready.followsNow(),"Right did not browse future antenna programmes");
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
        check(ready.hasFocus()&&ready.programme().start==start&&ready.followsNow(),"Back did not return Lite to live");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
        check(ready.hasFocus()&&ready.programme()==null,"Down did not reach the channel without listings");
        String liveGap=ready.getContentDescription().toString();
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(!liveGap.equals(ready.getContentDescription().toString()),"Right did not describe the new time on the empty channel");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(ready.followsNow()&&ready.programme()==null,"Left did not rejoin the live time in the gap");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(!ready.followsNow(),"Could not browse away from an empty live slot");
        phase="Lite guide page keys";
        long browsed=ready.cursorTime();
        Field index=page.getClass().getDeclaredField("page");index.setAccessible(true);
        ui(()->{
            long at=SystemClock.uptimeMillis();
            check(activity.dispatchKeyEvent(new KeyEvent(at,at,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_CHANNEL_UP,0)),
                    "CH+ did not reach the antenna guide");
            check(activity.dispatchKeyEvent(new KeyEvent(at,at+500,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_CHANNEL_UP,1)),
                    "The antenna guide lost a repeat");
            check(activity.dispatchKeyEvent(new KeyEvent(at,at+700,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_CHANNEL_UP,0)),
                    "The antenna guide lost key-up");
        });
        TvTimelineView last=(TvTimelineView)gridField.get(page);
        check(last==ready&&index.getInt(page)==1&&last.getChildCount()==1&&last.hasFocus()&&last.cursorTime()==browsed&&!last.followsNow(),
                "Antenna paging lost the selected time or focus");
        sendKeyDownUpSync(KeyEvent.KEYCODE_PAGE_DOWN);waitForIdleSync();
        check(last.hasFocus()&&last==gridField.get(page)&&index.getInt(page)==1,"Page Down wrapped past the final channel");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
        check(last.hasFocus(),"Down escaped from the last channel into the footer");
        sendKeyDownUpSync(KeyEvent.KEYCODE_PAGE_UP);waitForIdleSync();
        TvTimelineView first=(TvTimelineView)gridField.get(page);
        check(first==last&&index.getInt(page)==0&&first.getChildCount()==VelaReading.rows(context)
                &&first.hasFocus()&&first.cursorTime()==browsed&&!first.followsNow(),
                "Page Up did not return to the same time");
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
        check(first.hasFocus()&&first.followsNow(),"Back after antenna paging lost the live cursor");
        result.putString("antenna_page_keys","PASS");
        ui(()->{try{show.invoke(activity,0,false);}catch(Exception e){throw new RuntimeException(e);}});
        check(art.getParent()==null,"Leaving Lite TV retained its backdrop");
    }
    void checkMidnightHeader(){
        long midnight=java.time.LocalDate.of(2026,10,26).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond();
        long begin=midnight-1800,live=midnight-600,browsed=midnight+1200;
        java.text.SimpleDateFormat day=new java.text.SimpleDateFormat("EEE d MMM",Ui.locale());
        java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("HH:mm",Ui.locale());
        String time=clock.format(new Date(browsed*1000));
        String station=channel.name+"  ·  "+day.format(new Date(browsed*1000))+"  ·  "+time;
        timeline.data(Collections.singletonList(channel),Collections.emptyMap(),begin,channel,true);
        timeline.minute(live);timeline.followNow(live);
        check(timeline.waiting()&&timeline.gapLabel().equals(L10n.text("Loading…")),"Loading was presented as a completed gap");
        check(timeline.stationLine(channel.name,null).equals(channel.name),"Live gap showed a browsing time");
        timeline.cursor(browsed);
        check(timeline.stationLine(channel.name,null).equals(station),"Loading lost the browsed date or time");

        LiveTvData.Programme overnight=new LiveTvData.Programme(midnight-900,midnight+900,"Overnight","");
        timeline.data(Collections.singletonList(channel),Collections.singletonMap(channel.id,Collections.singletonList(overnight)),begin,channel,false);
        timeline.minute(live);
        check(!timeline.waiting()&&timeline.programme()==null&&timeline.gapLabel().equals(L10n.text("No programme information")),"Completed gap still showed loading");
        check(timeline.stationLine(channel.name,null).equals(station)&&timeline.getContentDescription().toString().endsWith(timeline.gapLabel()+" · "+time),"Gap lost the browsed date or time");
        timeline.followNow(live);
        String range=clock.format(new Date(overnight.start*1000))+"–"+clock.format(new Date(overnight.end*1000));
        check(timeline.stationLine(channel.name,timeline.programme()).equals(channel.name+"  ·  "+range),"Same-day programme used its end date");
        timeline.minute(midnight+300);
        String startDay=day.format(new Date(overnight.start*1000));
        check(timeline.stationLine(channel.name,timeline.programme()).equals(channel.name+"  ·  "+startDay+"  ·  "+range),"Overnight programme lost its start date after midnight");
    }
    void checkBackdrop(int sw,int sh,int h){
        int w=1920;
        VelaGuideBackdrop banner=new VelaGuideBackdrop(context);
        banner.layout(0,0,w,h);
        Bitmap source=Bitmap.createBitmap(sw,sh,Bitmap.Config.ARGB_8888);
        source.eraseColor(Color.WHITE);
        boolean portrait=sw<sh;
        Paint marker=new Paint();marker.setColor(Color.GREEN);
        int x=portrait?sw/2:sw*4/5,y=sh/10;
        new Canvas(source).drawRect(x-12,y-12,x+12,y+12,marker);
        banner.setImageBitmap(source);
        Bitmap rendered=Bitmap.createBitmap(w,h+80,Bitmap.Config.ARGB_8888);
        banner.draw(new Canvas(rendered));
        check(rendered.getPixel(w/2,h+30)==Color.TRANSPARENT,"Programme still spilled over the timetable");
        int left=Color.red(rendered.getPixel(w/5,h/2)),right=Color.red(rendered.getPixel(w*78/100,h/2));
        check(left<55&&right>190,"Header text or programme picture lost contrast");
        check(Color.red(rendered.getPixel(w*74/100,h/3))<125,"White guide photo washed out the antenna toolbar");
        for(int col:new int[]{0,w/4,w/2,3*w/4,w-1}){
            check(Color.alpha(rendered.getPixel(col,h-1))==0,"Opaque seam above the first channel");
            check(Color.alpha(rendered.getPixel(col,h-8))<12,"Abrupt end to the header fade");
        }
        Rect shape=new Rect();int[] scan=new int[w];
        for(int row=1;row<h-1;row++){
            rendered.getPixels(scan,0,w,0,row,w,1);
            for(int col=w/2;col<w;col++)if(Color.alpha(scan[col])>128&&Color.green(scan[col])-Color.red(scan[col])>50)shape.union(col,row,col+1,row+1);
        }
        check(shape.width()>7&&Math.abs(shape.width()-shape.height())<3&&shape.centerY()<h/4,"Programme picture stretched or lost its focal point: "+shape);
        // An intrinsic-size-free drawable also exercises the bounded-layer fallback.
        banner.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xff303642));
        Canvas themed=new Canvas(rendered);
        themed.drawColor(0xff273348);
        banner.draw(themed);
        check(rendered.getPixel(w/2,h/2)!=0xff273348,"Fallback drawable did not render");
        check(rendered.getPixel(w/2,h-1)==0xff273348,"Fallback left a seam on a coloured theme");
        banner.release();rendered.eraseColor(Color.TRANSPARENT);banner.draw(new Canvas(rendered));
        check(rendered.getPixel(w/2,h/2)==Color.TRANSPARENT,"Missing EPG image left a stale backdrop");
        rendered.recycle();source.recycle();
    }
    LiveTvData.Channel demo(boolean lite)throws Exception{return demo(lite,"Demo");}
    LiveTvData.Channel demo(boolean lite,String name)throws Exception{return demo(lite,name,1);}
    LiveTvData.Channel demo(boolean lite,String name,long id)throws Exception{
        Constructor<?> constructor;
        if(lite){constructor=LiveTvData.Channel.class.getDeclaredConstructor(long.class,String.class,String.class,String.class,boolean.class,boolean.class,boolean.class);constructor.setAccessible(true);return (LiveTvData.Channel)constructor.newInstance(id,"fixture.input",Long.toString(id),name,false,true,false);}
        constructor=LiveTvData.Channel.class.getDeclaredConstructor(String.class,String.class,String.class,String.class,List.class);constructor.setAccessible(true);return (LiveTvData.Channel)constructor.newInstance(id==1?"demo":"demo"+id,name,"Demo","",Collections.emptyList());
    }
    void labelReuse(boolean lite)throws Exception{
        List<LiveTvData.Channel> stations=new ArrayList<>();
        Map<String,List<LiveTvData.Programme>> listings=new HashMap<>();
        stations.add(channel);
        listings.put(channel.id,Collections.singletonList(new LiveTvData.Programme(from+5400,from+10800,"Late news","")));
        for(int i=1;i<VelaReading.rows(context);i++){
            LiveTvData.Channel station=demo(lite,"Station "+i,i+1);
            stations.add(station);
            List<LiveTvData.Programme> shows=new ArrayList<>();
            for(int j=0;j<6;j++)shows.add(new LiveTvData.Programme(from+1800*j,from+1800*(j+1),
                    "Show "+i+"-"+j+" with a title that always needs shortening",""));
            listings.put(station.id,shows);
        }
        // The focused gap in the top row adds a line. No subsequent row changed.
        ui(()->{timeline.data(stations,listings,from,channel,false);timeline.cursor(from+6000);timeline.requestFocus();});
        RecordingCanvas before=draw();
        ui(()->timeline.cursor(from+600));
        RecordingCanvas after=draw();
        int expected=0,reused=0;
        for(Text title:before.text)if(title.value.startsWith("Show ")){
            check(title.value.endsWith("…"),"Fixture title was not shortened");
            expected++;
            for(Text t:after.text)if(t.x==title.x&&t.y==title.y&&t.value==title.value){reused++;break;}
        }
        result.putString("guide_label_reused",reused+"/"+expected);
        check(expected==6*(stations.size()-1)&&reused==expected,"Moving into a gap rebuilt unchanged titles in other channels");
    }
    private boolean unifiedLite;private String priorMode;public void onCreate(Bundle args){super.onCreate(args);unifiedLite="unified-lite".equals(args.getString("fixture"));start();}
    public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        boolean lite=unifiedLite||context.getPackageName().endsWith(".lite");priorMode=VelaEdition.mode(context);previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Guide "+SystemClock.elapsedRealtime());VelaWorkspace.select(context,profile);VelaEdition.select(context,lite?"lite":"full");
        if(!lite){Class<?> setup=Class.forName("tv.vela.launcher.Personalization");for(String name:new String[]{"prepare","complete"}){Method method=setup.getDeclaredMethod(name,Context.class);method.setAccessible(true);method.invoke(null,context);}}
        L10n.choose(context,"en");Ui.init(context);context.getSharedPreferences("updates",0).edit().putBoolean("automatic",false).commit();
        activity=startActivitySync(new Intent().setClassName(context.getPackageName(),"tv.vela.launcher."+(lite?"LiteHomeActivity":"HomeActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        setInTouchMode(false);
        phase="header contrast and aspect ratios";
        if(lite)liteHeaderPlacement();
        ui(()->{int height=VelaGuideHeader.RULER+TvTimelineView.HEADER;checkBackdrop(960,540,height);checkBackdrop(800,600,height);checkBackdrop(180,300,height);checkBackdrop(1800,400,height);});
        channel=demo(lite);now=System.currentTimeMillis()/1000;from=TvTimelineView.present(now);current=new LiveTvData.Programme(from-3600,from+3600,"Current programme","");next=new LiveTvData.Programme(from+3600,from+7200,"Next programme","");schedule=Collections.singletonMap(channel.id,Arrays.asList(current,next));
        FrameLayout root=new FrameLayout(activity);TextView parking=new TextView(activity);parking.setFocusable(true);parking.setFocusableInTouchMode(true);
        ui(()->{timeline=new TvTimelineView(activity,new TvTimelineView.Actions(){public void selected(LiveTvData.Channel c,LiveTvData.Programme p){described=p;}public void activate(LiveTvData.Channel c,LiveTvData.Programme p){}public void options(LiveTvData.Channel c){}public boolean channels(int n){return false;}
            public boolean history(){return archive;}
            public boolean categories(){categoryRequests++;return true;}
            public void time(int n,long cursor){if(n<0)earlierWindows++;}});timeline.rowHeight(106);root.addView(parking,new FrameLayout.LayoutParams(100,40));FrameLayout.LayoutParams placement=new FrameLayout.LayoutParams(1332,710);placement.topMargin=80;root.addView(timeline,placement);activity.setContentView(root);timeline.data(Collections.singletonList(channel),schedule,from,channel,false);parking.requestFocus();});
        phase="current focus geometry";RecordingCanvas idle=draw();ui(timeline::requestFocus);same(idle,draw(),current.title);
        phase="next focus geometry";ui(()->timeline.cursor(next.start));RecordingCanvas focused=draw();ui(parking::requestFocus);same(focused,draw(),next.title);ui(timeline::requestFocus);
        phase="idle redraw";RecordingCanvas stable=draw();for(int i=0;i<8;i++){ui(()->{timeline.minute(now+60);timeline.invalidate();});same(stable,draw(),next.title);check(timeline.programme()==next,"Idle tick moved the selected programme");}
        phase="refresh retains selection";ui(()->timeline.data(Collections.singletonList(channel),Collections.emptyMap(),from,channel,true));check(timeline.programme()==next&&described==next,"Refreshing the same guide cleared the selected programme");same(stable,draw(),next.title);
        ui(()->timeline.data(Collections.singletonList(channel),schedule,from,channel,false));same(stable,draw(),next.title);
        phase="long titles and reading sizes";
        LiveTvData.Programme longTitle=new LiveTvData.Programme(from-3600,from+5400,"A long programme title about journeys through spectacular landscapes and distant cities around the world","");
        Map<String,List<LiveTvData.Programme>> longSchedule=Collections.singletonMap(channel.id,Arrays.asList(longTitle,new LiveTvData.Programme(from+5400,from+10800,"Next programme","")));
        for(int size=0;size<3;size++){
            final int reading=size;ui(()->{VelaReading.prefs(context).edit().putInt("text",reading).commit();timeline.rowHeight(636/VelaReading.rows(context));timeline.data(Collections.singletonList(channel),longSchedule,from,channel,false);timeline.cursor(now);timeline.requestFocus();});
            RecordingCanvas painted=draw();Text timing=painted.timing(239);int lines=0;
            for(Text text:painted.text)if(text.x==239&&text.y>TvTimelineView.HEADER&&text.y<timing.y){lines++;check(text.top>=TvTimelineView.HEADER&&text.bottom<=timing.top-3,"Long title overlaps the schedule at reading size "+size);}
            check(lines>=1&&lines<=2,"Long title escaped its bounded line area");
            ui(parking::requestFocus);Text unfocused=draw().timing(239);check(timing.y==unfocused.y,"Reading preference reintroduced a focus jump");
        }
        ui(()->{VelaReading.prefs(context).edit().putInt("text",0).commit();timeline.rowHeight(106);timeline.requestFocus();});
        phase="guide row label reuse";labelReuse(lite);
        phase="short listings and starred station reflow";
        LiveTvData.Channel coast=demo(lite,"Costa Norte");
        LiveTvData.Programme arts=new LiveTvData.Programme(from+3600,from+4500,"Arte","");
        LiveTvData.Programme news=new LiveTvData.Programme(from+4500,from+5400,"A full-length title in a short slot","");
        ui(()->{
            timeline.data(Collections.singletonList(coast),Collections.singletonMap(coast.id,Arrays.asList(arts,news)),from,coast,false);
            timeline.cursor(arts.start);
        });
        RecordingCanvas shortSlots=draw();
        shortSlots.title("Arte");
        shortSlots.title(timeline.time(news.start));
        shortSlots.title(coast.name);
        ui(()->{timeline.favorites(Collections.singleton(coast.id));timeline.cursor(news.start);});
        RecordingCanvas starred=draw();
        starred.title("Costa");
        boolean tail=false;
        for(Text text:starred.text)if(text.value.startsWith("Norte"))tail=true;
        check(tail,"Star clipped the station name");
        check(shortSlots.blocks.equals(starred.blocks),"Favouriting changed programme bounds");
        check(shortSlots.title("Arte").y==starred.title("Arte").y,"Short title jumped on focus");
        check(timeline.getContentDescription().toString().contains(news.title),"Compact cell lost accessible title");
        ui(()->timeline.favorites(Collections.emptySet()));
        draw().title(coast.name);
        phase="live rollover versus manual browsing";
        ui(()->{timeline.data(Collections.singletonList(channel),schedule,from,channel,false);timeline.followNow(current.end-1);timeline.minute(current.end);});
        check(timeline.programme()==next,"Live selection did not follow the programme boundary");
        ui(()->{timeline.cursor(current.end-1);timeline.minute(current.end);});
        check(timeline.programme()==current,"Clock tick stole a manual selection");
        phase="late guide response crosses a programme boundary";
        LiveTvData.Programme previousShow=new LiveTvData.Programme(from-1800,from,"Earlier show","");
        LiveTvData.Programme liveShow=new LiveTvData.Programme(from,from+3600,"Live show","");
        Map<String,List<LiveTvData.Programme>> rollover=Collections.singletonMap(channel.id,Arrays.asList(previousShow,liveShow));
        ui(()->{
            timeline.data(Collections.singletonList(channel),Collections.emptyMap(),from-1800,channel,true);
            timeline.followNow(from-60);
            timeline.data(Collections.singletonList(channel),rollover,from-1800,channel,false);
        });
        check(timeline.programme()==liveShow&&described==liveShow&&timeline.followsNow(),
                "Late response left the focus or detail on a finished show");
        ui(()->{
            timeline.cursor(from-60);
            timeline.data(Collections.singletonList(channel),rollover,from-1800,channel,false);
        });
        check(timeline.programme()==previousShow&&described==previousShow&&!timeline.followsNow(),
                "Refreshing the EPG moved a manually selected show");
        result.putString("late_response","PASS live rollover and manual selection");
        phase="overlapping broadcasts and remote navigation";
        LiveTvData.Programme magazine=new LiveTvData.Programme(from,from+9000,"Magazine","");
        LiveTvData.Programme bulletin=new LiveTvData.Programme(from+2700,from+5400,"Bulletin","");
        Map<String,List<LiveTvData.Programme>> overlaps=Collections.singletonMap(channel.id,Arrays.asList(magazine,bulletin));
        ui(()->{timeline.data(Collections.singletonList(channel),overlaps,from,channel,false);timeline.cursor(from+100);check(timeline.requestFocus()&&timeline.hasWindowFocus(),"Test guide focus: attached="+timeline.isAttachedToWindow()+", focusable="+timeline.isFocusable()+", window="+timeline.hasWindowFocus()+", touch="+timeline.isInTouchMode());});
        check(timeline.following(magazine).programme==bulletin&&timeline.following(magazine).start==bulletin.start,"Upcoming did not show the intervening bulletin");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.programme()==bulletin&&described==bulletin,"Right skipped the bulletin inside the magazine");
        check(timeline.following(bulletin).programme==magazine&&timeline.following(bulletin).start==bulletin.end,"Upcoming lost the time the magazine resumes");
        check(LiteTvUi.current(overlaps,channel,bulletin.start)==bulletin,"Antenna playback showed the interrupted magazine");
        RecordingCanvas interrupted=draw();
        interrupted.title("Bulletin");
        for(int i=1;i<interrupted.blocks.size();i++)check(interrupted.blocks.get(i-1).right<=interrupted.blocks.get(i).left,"Guide painted overlapping blocks");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.programme()==magazine&&timeline.cursorTime()==bulletin.end,"Magazine did not resume at the end of the bulletin");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==bulletin,"Left skipped the bulletin from the resumed magazine");
        phase="short programmes between gaps";
        LiveTvData.Programme shortNews=new LiveTvData.Programme(from+300,from+600,"Five-minute bulletin","");
        ui(()->{timeline.data(Collections.singletonList(channel),Collections.singletonMap(channel.id,Collections.singletonList(shortNews)),from,channel,false);timeline.cursor(from+120);});
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.programme()==shortNews&&timeline.cursorTime()==shortNews.start,"Right skipped a five-minute bulletin across a gap");
        ui(()->timeline.cursor(from+900));
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==shortNews&&timeline.cursorTime()==shortNews.end-1,"Left skipped a five-minute bulletin across a gap");
        ui(()->timeline.cursor(from+3600));
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.cursorTime()==from+5400,"An empty half hour could not be browsed");
        phase="partial empty half-hours";
        LiveTvData.Programme firstPart=new LiveTvData.Programme(from,from+1500,"Part one","");
        LiveTvData.Programme secondPart=new LiveTvData.Programme(from+2220,from+3600,"Part two","");
        ui(()->{
            timeline.data(Collections.singletonList(channel),Collections.singletonMap(channel.id,Arrays.asList(firstPart,secondPart)),from,channel,false);
            timeline.cursor(firstPart.end);
        });
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.programme()==null&&timeline.cursorTime()==from+1800,"Right skipped the partial gap after the half-hour");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        check(timeline.programme()==secondPart,"Right got stuck just before the second show");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==null&&timeline.cursorTime()==secondPart.start-1,"Left missed the gap next to the second show");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==null&&timeline.cursorTime()==firstPart.end,"Left skipped the partial gap before the half-hour");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==firstPart,"Left did not return to the first show");
        result.putString("partial_gap","PASS both directions across a split gap");
        phase="local half hours and guide clock changes";
        TimeZone previousZone=TimeZone.getDefault();
        try{
            long fold=java.time.Instant.parse("2026-10-25T01:21:00Z").getEpochSecond();
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
            check(TvTimelineView.present(fold)==fold-21*60&&TvTimelineView.present(fold-3600)==fold-3600-21*60,"Autumn clock change lost the selected occurrence");
            long begin=fold-21*60;
            LiveTvData.Programme localNews=new LiveTvData.Programme(begin,begin+1800,"Local news","");
            ui(()->{timeline.data(Collections.singletonList(channel),Collections.singletonMap(channel.id,Collections.singletonList(localNews)),begin,channel,false);timeline.followNow(fold);});
            check(timeline.getContentDescription().toString().contains("02:00–02:30"),"Guide did not use Madrid time");
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kathmandu"));
            ui(()->timeline.minute(fold));
            check(TvTimelineView.present(fold)==fold-6*60,"Quarter-hour time zone used UTC grid lines");
            check(timeline.getContentDescription().toString().contains("06:45–07:15"),"Guide retained cached times from the previous zone");
            phase="midnight station line and browsed gaps";ui(this::checkMidnightHeader);
        }finally{TimeZone.setDefault(previousZone);}
        phase="honest empty guide";ui(()->timeline.data(Collections.singletonList(channel),Collections.emptyMap(),from,channel,false));check(timeline.programme()==null&&described==null,"Completed empty guide retained stale listings");
        phase="visible focus in a gap";
        ui(()->{timeline.cursor(from+600);timeline.requestFocus();});
        RectF early=draw().blocks.get(0);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
        RectF later=draw().blocks.get(0);
        check(early.width()>0&&early.width()<(timeline.getWidth()-222)/5f&&later.left>early.right,
                "Empty half-hours shared the same painted focus");
        phase="live return across empty half-hours";
        ui(()->{
            timeline.categoryLabel("All channels");
            timeline.minute(from+720);
        });
        check(!timeline.followsNow()&&timeline.cursorTime()==from+2400,"Minute tick moved the browsed gap");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.followsNow()&&timeline.cursorTime()==from+720&&timeline.getWidth()==1332,
                "Returning to the live gap kept an old cursor or moved the time scale");
        ui(()->timeline.minute(from+780));
        check(timeline.cursorTime()==from+780,"Live gap stopped following the clock");
        ui(()->{
            timeline.data(Collections.singletonList(channel),Collections.singletonMap(channel.id,Collections.singletonList(shortNews)),from,channel,false);
            timeline.cursor(from+2400);
            timeline.minute(from+120);
        });
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(!timeline.followsNow()&&timeline.cursorTime()==shortNews.end,
                "A later gap in the same half hour jumped over a short programme");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.programme()==shortNews,"Could not reach the short programme between gaps");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(timeline.followsNow()&&timeline.cursorTime()==from+120,"The correct live gap did not track the clock");
        result.putString("live_gap","PASS clock, categories and short programmes across gaps");
        phase="integrated programme cells";
        for(int size=0;size<3;size++){
            final int choice=size;
            ui(()->{
                VelaReading.prefs(context).edit().putInt("text",choice).commit();
                timeline.rowHeight(TvTimelineView.GUIDE_ROWS_HEIGHT/VelaReading.rows(context));
                timeline.data(Collections.singletonList(channel),schedule,from,channel,false);
                timeline.followNow(now);
                timeline.requestFocus();
            });
            RecordingCanvas live=draw();
            ui(()->timeline.cursor(next.start));
            RecordingCanvas future=draw();
            check(live.blocks.size()==3&&live.blocks.equals(future.blocks),"Integrated slots moved on Right");
            for(String title:new String[]{current.title,next.title}){
                Text a=live.cell(title),b=future.cell(title);
                check(a.x==b.x&&a.y==b.y&&a.value.equals(b.value),"Moving the remote displaced "+title);
                check(a.top>live.blocks.get(0).top&&a.bottom<live.blocks.get(0).bottom,"Title outside programme bounds");
            }
            for(Text t:future.text)if(t.y>TvTimelineView.HEADER)
                check(!t.value.contains("–"),"Duplicated programme times in the integrated guide");
            check(timeline.getContentDescription().toString().contains(timeline.time(next.start)+"–"+timeline.time(next.end)),
                    "Programme times are missing from the accessibility description");
        }
        result.putString("integrated_geometry","PASS fixed title baselines and schedules accessible at three reading sizes");
        phase="new time window";ui(()->timeline.data(Collections.singletonList(channel),Collections.emptyMap(),from+5400,channel,true));check(timeline.programme()==null,"New window borrowed old guide data");
        phase="rebound channel isolation";LiveTvData.Channel rebound=demo(lite);ui(()->{timeline.data(Collections.singletonList(channel),schedule,from,channel,false);timeline.data(Collections.singletonList(rebound),Collections.emptyMap(),from,rebound,true);});check(timeline.programme()==null,"Rebound channel records borrowed the previous guide");
        phase="category handoff at the archive limit";
        ui(()->{
            archive=true;earlierWindows=categoryRequests=0;
            timeline.minute(now);timeline.cursor(from);timeline.requestFocus();
        });
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(earlierWindows==1&&categoryRequests==0,"Categories intercepted a supported archive window");
        ui(()->{
            long oldest=from-24*3600;
            timeline.data(Collections.singletonList(channel),Collections.emptyMap(),oldest,channel,false);
            timeline.minute(now);timeline.cursor(oldest);
        });
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();
        check(earlierWindows==1&&categoryRequests==1,"Left at the 24-hour limit reloaded the same archive page");
        phase="aligned antenna channel numbers";
        LiveTvData.Channel shortName=new LiveTvData.Channel(7,"test-input","7","Cuatro",false,true,false);
        LiveTvData.Channel longName=new LiveTvData.Channel(101,"test-input","101","UnbrokenInternationalStation",false,true,false);
        ui(()->timeline.data(Arrays.asList(shortName,longName),Collections.emptyMap(),from,shortName,false));
        RecordingCanvas dials=draw();
        Text seven=dials.title("7"),cuatro=dials.title("Cuatro"),longNumber=dials.title("101");
        check(seven.x>cuatro.x+80&&Math.abs(seven.y-cuatro.y)<=3,"A short dial was not aligned with its station");
        check(longNumber.x==cuatro.x&&longNumber.y>cuatro.y,"A long name lost the normal two-line channel layout");
        result.putString("result","PASS current/next focus geometry, unchanged programme footprint, idle minute/redraw stability, retained selection during same-window refresh, short programmes browsed from both sides of a gap, interrupted and resumed programme details, half-hour grid across time-zone changes, honest completed gaps and new-window isolation. Shared native guide, synthetic metadata, no stream or tuner opened.");
    }catch(Throwable error){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(error));}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);if(priorMode!=null&&!priorMode.isEmpty())VelaEdition.select(context,priorMode);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
}
