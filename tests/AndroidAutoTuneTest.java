package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.Bitmap;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Real guide actions, single-player tuning and lifecycle/profile contracts on an owned emulator. */
public final class AndroidAutoTuneTest extends Instrumentation {
    private Context context;private HomeActivity activity;private LiveTvActivity legacy;private VelaAutoTune.Session session;
    private final java.util.concurrent.atomic.AtomicInteger artworkRequests=new java.util.concurrent.atomic.AtomicInteger();private boolean lockAdded;private String previous,profile,source,phase="setup";private final Bundle result=new Bundle();
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Field f=t.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    void call(Object o,String name,Class<?>[] types,Object... args){try{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(o,args);}catch(Exception e){throw new RuntimeException(e);}}
    void ui(Runnable r){Throwable[] error={null};runOnMainSync(()->{try{r.run();}catch(Throwable e){error[0]=e;}});waitForIdleSync();if(error[0]!=null)throw new AssertionError(error[0]);}
    interface Ready{boolean ready()throws Exception;}
    void await(Ready r)throws Exception{long until=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<until){waitForIdleSync();if(r.ready())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    VelaContentDetails card(View v){if(v instanceof VelaContentDetails)return (VelaContentDetails)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){VelaContentDetails found=card(((ViewGroup)v).getChildAt(i));if(found!=null)return found;}return null;}
    VelaContentDetails card(){return card(activity.getWindow().getDecorView());}
    void shot(String name)throws Exception{check(card()!=null&&card().isShown(),"Programme card is not visible");java.util.concurrent.CountDownLatch frame=new java.util.concurrent.CountDownLatch(1);ui(()->{View root=activity.getWindow().getDecorView();root.invalidate();root.postOnAnimation(()->root.postOnAnimation(frame::countDown));});check(frame.await(3,java.util.concurrent.TimeUnit.SECONDS),"Programme frame did not draw");Thread.sleep(300);File file=new File(context.getExternalFilesDir(null),"auto-tune-"+name+".png");Bitmap image=getUiAutomation().takeScreenshot();try(OutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}}
    void compactControls()throws Exception{waitForIdleSync();VelaContentDetails sheet=card();check(sheet.actions.getChildCount()==5,"Guide actions changed");View actions=sheet.actions;check(actions.getHeight()<=((View)actions.getParent()).getHeight(),"Programme controls require scrolling");for(int i=0;i<sheet.actions.getChildCount();i++){View v=sheet.actions.getChildAt(i);check(v.getBottom()<=actions.getHeight()&&v.getWidth()>0,"A programme control is clipped");if(v instanceof android.widget.TextView){android.text.Layout text=((android.widget.TextView)v).getLayout();check(text!=null,"Action text did not lay out");for(int row=0;row<text.getLineCount();row++)check(text.getEllipsisCount(row)==0,"Programme action label ellipsized");}}check(sheet.actions.getChildAt(0).getTop()==sheet.actions.getChildAt(1).getTop()&&sheet.actions.getChildAt(2).getTop()>sheet.actions.getChildAt(0).getTop(),"Primary and secondary controls did not group");}
    void remoteControls()throws Exception{for(int code:new int[]{KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_LEFT}){sendKeyDownUpSync(code);waitForIdleSync();check(activity.getCurrentFocus()!=null&&activity.getCurrentFocus().isShown(),"Remote focus escaped the programme sheet");}check(activity.getCurrentFocus()==card().actions.getChildAt(0),"Remote cannot return to the automatic-switch control");}
    private String previousMode;
    @Override public void finish(int code,Bundle result){
        if("lite".equals(previousMode))VelaEdition.select(context,"lite");
        super.finish(code,result);
    }
    private Bundle arguments;public void onCreate(Bundle args){super.onCreate(args);arguments=args;start();}
    public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}
        RefinementHttp.install(url->{if(url.getPath().equals("/programme-art.png")){artworkRequests.incrementAndGet();return RefinementHttp.asset(context,"symbols/live_tv.png");}return null;});previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Auto tune demo");VelaWorkspace.select(context,profile);L10n.choose(context,arguments.getString("language","es"));previousMode=VelaEdition.mode(context);VelaEdition.select(context,"full");Ui.init(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();
        new M3uClient(context).configure("https://vela-fixture.invalid/automatic.m3u","",false);source=LiveTvData.source(context);
        LiveTvData.Channel first=new LiveTvData.Channel("switch-first","La 1 Demo","Demo","",Collections.singletonList("http://127.0.0.1:9/owned-first.ts"));
        LiveTvData.Channel target=new LiveTvData.Channel("switch-target","La 2 Demo","Demo","",Collections.singletonList("http://127.0.0.1:9/owned-target.ts"));
        try(TvCatalogCache.Writer writer=new TvCatalogCache(context).writer(source)){writer.add(first,false);writer.add(target,false);writer.commit("{}");}
        activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));CinemaHomeView home=(CinemaHomeView)field(activity,"home");ui(()->home.searchChannel(first));await(()->field(home,"liveTv")!=null&&field(field(home,"liveTv"),"player")!=null);
        Object television=field(home,"liveTv");ui(()->call(television,"browse",new Class[]{}));await(()->!(Boolean)field(television,"loading"));
        long now=System.currentTimeMillis()/1000;LiveTvData.Programme programme=new LiveTvData.Programme(now+3600,now+7200,"en".equals(Ui.locale().getLanguage())?"Movie night":"Cine de noche","en".equals(Ui.locale().getLanguage())?"A selection of short films from independent animation studios.":"Programa de demostración. Vela cambiará a este canal al comenzar la emisión.","");
        if(!VelaSessions.configured(context)){VelaSessions.prefs(context).edit().putString("hash","owned-settings-lock").commit();lockAdded=true;}
        phase="guide-actions";ui(()->call(television,"upcoming",new Class[]{LiveTvData.Channel.class,LiveTvData.Programme.class},target,programme));await(()->card()!=null&&activity.hasWindowFocus());
        check(((TextView)card().actions.getChildAt(0)).getText().toString().contains(L10n.text("Switch when it starts")),"Future guide card did not offer automatic tuning first");shot("full-choice");compactControls();check(card().image.getDrawable()==null&&card().image.getBackground()==null,"Empty artwork well is still shown");remoteControls();VelaContentDetails originalCard=card();
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).size()==1&&card()!=null);check(((TextView)card().actions.getChildAt(0)).getText().toString().contains(L10n.text("Cancel switch")),"Scheduled card did not expose cancellation");check(card()==originalCard&&activity.getCurrentFocus()==card().actions.getChildAt(0),"Scheduling rebuilt the sheet or lost focus");check(((TextView)field(card(),"eventState")).getText().toString().contains(L10n.text("Switch scheduled")),"Scheduled time is not integrated into the programme header");shot("full-scheduled");compactControls();
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).isEmpty());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).size()==1);
        phase="artwork-and-stable-schedule";LiveTvData.Programme withArt=new LiveTvData.Programme(programme.start,programme.end,programme.title,programme.description,"https://vela-fixture.invalid/programme-art.png");ui(()->call(television,"upcoming",new Class[]{LiveTvData.Channel.class,LiveTvData.Programme.class},target,withArt));await(()->card()!=null&&card().image.getDrawable()!=null);VelaContentDetails artCard=card();Object imageOwner=field(television,"programmeArt");await(()->artCard.image.isShown()&&artCard.image.getWidth()>0&&artCard.heading.getWidth()>0
                &&artCard.heading.getRight()<=artCard.image.getLeft()&&artCard.image.getTop()<artCard.heading.getBottom()
                &&artCard.heading.getTop()<artCard.image.getBottom());int requests=artworkRequests.get();sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).isEmpty());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).size()==1);check(card()==artCard&&field(television,"programmeArt")==imageOwner&&artworkRequests.get()==requests,"Changing schedule restarted programme artwork");
        phase="large-type-and-language";ui(()->{VelaReading.prefs(context).edit().putInt("text",2).commit();L10n.choose(context,"de");call(television,"upcoming",new Class[]{LiveTvData.Channel.class,LiveTvData.Programme.class},target,programme);});await(()->card()!=null);shot("full-large-de");compactControls();ui(()->{VelaReading.prefs(context).edit().putInt("text",0).commit();L10n.choose(context,arguments.getString("language","es"));call(television,"upcoming",new Class[]{LiveTvData.Channel.class,LiveTvData.Programme.class},target,programme);});
        phase="library-detail-regression";ui(()->{VelaContentDetails library=new VelaContentDetails(activity,"Film","Library","Synopsis",.5f);int[] calls={0};for(int i=0;i<18;i++)library.action("Episode "+i,"Available",()->calls[0]++);library.measure(View.MeasureSpec.makeMeasureSpec(1390,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(790,View.MeasureSpec.EXACTLY));library.layout(0,0,1390,790);check(library.actions.getHeight()>((View)library.actions.getParent()).getHeight()&&library.image.getLayoutParams().height==480,"Library episode list or portrait layout changed");library.ready=()->false;library.actions.getChildAt(0).performClick();check(calls[0]==0,"Library guarded action executed");library.ready=()->true;library.actions.getChildAt(0).performClick();check(calls[0]==1,"Library action stopped working");});
        phase="actual-single-player-switch";ui(()->home.searchChannel(first));await(()->field(television,"player")!=null);Object oldPlayer=field(television,"player");
        VelaAutoTune.Session original=(VelaAutoTune.Session)field(activity,"autoTune");VelaAutoTune.Host host=(VelaAutoTune.Host)field(original,"host");AtomicLong clock=new AtomicLong(now*1000);
        VelaAutoTune.Plan later=new VelaAutoTune.Plan(source,first.id,first.name,"Later programme",programme.start+600,programme.end+600);
        VelaAutoTune.toggle(context,later,now);
        ui(()->{original.pause();session=new VelaAutoTune.Session(activity,host,clock::get);session.resume();});set(activity,"autoTune",session);
        phase="cancel-another-switch-at-deadline";
        ui(()->{
            clock.set((programme.start+1)*1000);
            try{check(!VelaAutoTune.toggle(context,later,clock.get()/1000),"Later switch was not cancelled");}
            catch(IOException failed){throw new AssertionError(failed);}
            check(VelaAutoTune.scheduled(context,source,target.id,programme.start),"Cancelling a later switch discarded the due channel switch");
            call(session,"deliver",new Class[]{});
        });
        await(()->((LiveTvData.Channel)field(field(television,"player"),"selected")).id.equals(target.id));check(field(television,"player")==oldPlayer,"Switch created a parallel player");check(VelaAutoTune.plans(context).isEmpty(),"Completed switch was not durably consumed");ui(session::pause);
        phase="lifecycle-storage-and-scope";contracts();
        phase="standalone-guide-entry";context.getSharedPreferences(VelaWorkspace.physical(context,VelaAutoTune.NAMESPACE),0).edit().clear().commit();legacy=(LiveTvActivity)startActivitySync(new Intent(context,LiveTvActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));await(()->legacy.hasWindowFocus()&&!(Boolean)field(legacy,"loading"));ui(()->call(legacy,"showUpcoming",new Class[]{LiveTvData.Channel.class,LiveTvData.Programme.class},target,programme));await(()->card(legacy.getWindow().getDecorView())!=null&&card(legacy.getWindow().getDecorView()).isShown());VelaContentDetails standalone=card(legacy.getWindow().getDecorView());sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->VelaAutoTune.plans(context).size()==1);check(card(legacy.getWindow().getDecorView())==standalone&&((TextView)field(standalone,"eventState")).getText().toString().contains(L10n.text("Switch scheduled")),"Standalone guide did not reuse the integrated schedule control");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);check(((View)field(legacy,"dialog")).getVisibility()==View.GONE,"Standalone guide did not close with Back");ui(legacy::finish);

        result.putString("result","PASS actual future guide card and remote schedule/cancel, real channel resolution and single-player switch, durable one-shot delivery, profile/source/visibility guards, conflicts, corrected starts, distinct titles in a replacement slot, clock rollback, missed-start cleanup and private backup exclusion. Owned fixtures only.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{if(activity!=null&&card()!=null&&card().isShown())shot("failure");}catch(Exception|AssertionError ignored){}}finally{try{if(lockAdded&&context!=null)VelaSessions.prefs(context).edit().remove("hash").commit();if(session!=null)ui(session::close);if(legacy!=null)ui(legacy::finish);if(activity!=null)ui(activity::finish);if(source!=null)new TvCatalogCache(context).remove(source);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
    void contracts()throws Exception{
        context.getSharedPreferences(VelaWorkspace.physical(context,VelaAutoTune.NAMESPACE),0).edit().clear().commit();
        int[] automatic={0};VelaAutoTune.Host actual=new VelaAutoTune.Host(){public String source(){return source;}public boolean allowed(){return true;}public void tune(VelaAutoTune.Plan p){automatic[0]++;}};
        ui(()->{session=new VelaAutoTune.Session(activity,actual);session.resume();});long soon=System.currentTimeMillis()/1000+3;
        VelaAutoTune.toggle(context,new VelaAutoTune.Plan(source,"real-timer","Channel","Real timer",soon,soon+120),System.currentTimeMillis()/1000);
        await(()->automatic[0]==1);check(VelaAutoTune.plans(context).isEmpty(),"Real foreground deadline did not consume its plan");ui(session::pause);
        long now=System.currentTimeMillis()/1000;AtomicLong clock=new AtomicLong(now*1000);int[] called={0};String[] scope={source};boolean[] allowed={true};
        VelaAutoTune.Host host=new VelaAutoTune.Host(){public String source(){return scope[0];}public boolean allowed(){return allowed[0];}public void tune(VelaAutoTune.Plan p){called[0]++;}};
        VelaAutoTune.Plan plan=new VelaAutoTune.Plan(source,"switch-target","La 2 Demo","Cine de noche",now+120,now+600);VelaAutoTune.toggle(context,plan,now);
        check(!VelaWorkspace.snapshot(context).toString().contains(VelaAutoTune.NAMESPACE),"Viewing plans leaked into portable preferences");String other=VelaWorkspace.create(context,"Other switch profile");VelaWorkspace.select(context,other);check(VelaAutoTune.plans(context).isEmpty(),"Plan crossed profiles");VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);
        boolean conflict=false;try{VelaAutoTune.toggle(context,new VelaAutoTune.Plan(source,"different","Other","News",now+125,now+500),now);}catch(IOException expected){conflict=true;}check(conflict&&VelaAutoTune.plans(context).size()==1,"Conflicting minute was accepted or original plan lost");
        ui(()->{session=new VelaAutoTune.Session(activity,host,clock::get);session.resume();});clock.set(plan.start*1000);ui(()->call(session,"deliver",new Class[]{}));ui(()->call(session,"deliver",new Class[]{}));check(called[0]==1&&VelaAutoTune.plans(context).isEmpty(),"One-shot fired twice");ui(session::pause);
        VelaAutoTune.toggle(context,plan,now);clock.set(now*1000);ui(session::resume);ui(session::pause);clock.set((now+130)*1000);ui(session::resume);check(called[0]==1&&VelaAutoTune.plans(context).isEmpty(),"Missed background start fired on return");ui(session::pause);
        clock.set(now*1000);VelaAutoTune.toggle(context,plan,now);scope[0]="another-source";ui(session::resume);clock.set(plan.start*1000);ui(()->call(session,"deliver",new Class[]{}));check(called[0]==1,"Switch crossed source");ui(session::pause);scope[0]=source;
        clock.set(now*1000);VelaAutoTune.toggle(context,plan,now);allowed[0]=false;ui(session::resume);clock.set(plan.start*1000);ui(()->call(session,"deliver",new Class[]{}));check(called[0]==1,"Blocked owner tuned a channel");ui(session::pause);
        phase="clock corrected while Vela stays visible";
        allowed[0]=true;clock.set(now*1000);ui(session::resume);
        long corrected=now-7200;
        clock.set(corrected*1000);
        VelaAutoTune.Plan earlier=new VelaAutoTune.Plan(source,"rewind","Channel","Clock bulletin",corrected+30,corrected+300);
        VelaAutoTune.toggle(context,earlier,corrected);
        ui(()->call(session,"arm",new Class[]{}));
        check(VelaAutoTune.scheduled(context,source,earlier.key,earlier.start),"Changing the TV clock discarded a newly scheduled future switch");
        clock.set(earlier.start*1000);ui(()->call(session,"deliver",new Class[]{}));
        check(called[0]==2,"A future switch did not fire after a backward clock correction");
        ui(session::pause);
        phase="guide corrections, conflicts and replacements";
        String prefix=String.join("",Collections.nCopies(240,"a"));
        LiveTvData.Programme chosen=new LiveTvData.Programme(now+300,now+1200,prefix+" final");
        LiveTvData.Programme replacement=new LiveTvData.Programme(chosen.start,chosen.end,prefix+" semifinal");
        VelaAutoTune.Plan original=new VelaAutoTune.Plan(source,"station","Station",chosen.title,chosen.start,chosen.end);
        VelaAutoTune.toggle(context,original,now);
        check(VelaAutoTune.scheduled(context,source,"station",chosen)&&!VelaAutoTune.scheduled(context,source,"station",replacement),"Another title inherited the switch");
        LiveTvData.Programme correctedShow=new LiveTvData.Programme(chosen.start-60,chosen.end,chosen.title);
        Map<String,List<LiveTvData.Programme>> revision=Collections.singletonMap("station",Collections.singletonList(correctedShow));
        VelaAutoTune.GuideRead read=new VelaAutoTune.GuideRead(context,source);
        read.apply("other",revision,null);
        check(VelaAutoTune.scheduled(context,source,"station",chosen),"Other source retimed a switch");
        read.apply(source,Collections.singletonMap("station",Arrays.asList(correctedShow,new LiveTvData.Programme(chosen.start+60,chosen.end,chosen.title))),null);
        check(VelaAutoTune.scheduled(context,source,"station",chosen),"Ambiguous overlap retimed a switch");
        VelaAutoTune.Plan collision=new VelaAutoTune.Plan(source,"other","Other","Reserved",chosen.start-90,chosen.end);
        VelaAutoTune.toggle(context,collision,now);
        read.apply(source,revision,null);
        check(VelaAutoTune.scheduled(context,source,"station",chosen)&&VelaAutoTune.plans(context).size()==2,"Guide correction overwrote a conflicting switch");
        VelaAutoTune.cancel(context,profile,collision);
        read.apply(source,revision,null);
        check(VelaAutoTune.scheduled(context,source,"station",correctedShow)&&!VelaAutoTune.cancel(context,profile,original),"Stale cancellation removed a corrected show");
        read.apply(source,Collections.singletonMap("station",Collections.singletonList(chosen)),null);
        check(VelaAutoTune.scheduled(context,source,"station",correctedShow),"A stale response put the old time back");
        VelaAutoTune.Plan currentChoice=VelaAutoTune.plans(context).get(0);
        check(VelaAutoTune.cancel(context,profile,currentChoice),"Pending corrected show could not be cancelled");
        VelaAutoTune.toggle(context,original,now);
        VelaAutoTune.toggle(context,new VelaAutoTune.Plan(source,"station","Station",replacement.title,replacement.start,replacement.end),now);
        check(VelaAutoTune.plans(context).size()==1&&VelaAutoTune.scheduled(context,source,"station",replacement)&&!VelaAutoTune.cancel(context,profile,original),"Explicit replacement kept or cancelled the wrong title");
        VelaAutoTune.cancel(context,profile,VelaAutoTune.plans(context).get(0));
        for(int i=0;i<VelaAutoTune.MAX_PLANS;i++)VelaAutoTune.toggle(context,new VelaAutoTune.Plan(source,"bounded-"+i,"Channel "+i,"Programme "+i,now+300+i*120,now+500+i*120),now);
        boolean limit=false;try{VelaAutoTune.toggle(context,new VelaAutoTune.Plan(source,"overflow","Overflow","Overflow",now+10000,now+11000),now);}catch(IOException expected){limit=true;}check(limit&&VelaAutoTune.plans(context).size()==16,"Plan bound failed");
        check(VelaAutoTune.decode("["+new VelaAutoTune.Plan("https://private.invalid","key","Channel","Title",now+60,now+500).json()+"]").isEmpty(),"A URL entered viewing plans");
        check(VelaAutoTune.decode(String.join("",Collections.nCopies(VelaAutoTune.MAX_DOCUMENT+1,"x"))).isEmpty(),"Oversized document accepted");
    }
}
