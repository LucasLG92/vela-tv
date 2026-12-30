package tv.vela.launcher;
import android.app.*;import android.content.*;import android.database.*;import android.os.*;import android.view.*;import android.widget.*;import java.util.*;
public final class LiteDiscoveryUiTest extends DiscoveryUiContract {
    public static final class Provider extends ContentProvider {public boolean onCreate(){return true;}public Cursor query(android.net.Uri u,String[] p,String s,String[] a,String o){return new MatrixCursor(new String[]{"_id"});}public String getType(android.net.Uri u){return "vnd.android.cursor.dir/channel";}public android.net.Uri insert(android.net.Uri u,ContentValues v){throw new UnsupportedOperationException();}public int update(android.net.Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}public int delete(android.net.Uri u,String s,String[] a){throw new UnsupportedOperationException();}}
    static final class Data extends LiteAntennaData {final java.util.concurrent.CountDownLatch catalogReady=new java.util.concurrent.CountDownLatch(1);final List<LiveTvData.Channel> values=new ArrayList<>();Data(Context c){super(c);for(int i=0;i<CHANNELS.length;i++)values.add(new LiveTvData.Channel(101+i,"owned-input",""+(i+1),CHANNELS[i],false,true,false));}boolean permitted(){return true;}List<LiveTvData.Channel> channels(CancellationSignal s)throws Exception{if(!catalogReady.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("Catalog gate timed out");return values;}boolean refreshGuide(List<LiveTvData.Channel> all,CancellationSignal s){return false;}Map<String,List<LiveTvData.Programme>> programmes(List<LiveTvData.Channel> page,long from,long to,CancellationSignal s){
            String[][] programmes={{"Sintel","La tarde en 24h","Noticias 24h"},{"La ruleta de la suerte","Antena 3 Noticias","Deportes"},
                    {"Callejeros viajeros","Todo es mentira","Noticias Cuatro"},{"Al rojo vivo","laSexta Noticias","Zapeando"},
                    {"Vamos a ver","Informativos Telecinco","El tiempo"},{"Ciudad Real Madrid","Conecta informativo","Historias del Real Madrid"}};
            Map<String,List<LiveTvData.Programme>> result=new HashMap<>();
            for(LiveTvData.Channel c:page){
                s.throwIfCanceled();
                int i=(int)c.providerId-101;
                if(i==6)continue; // Last-page channel without an EPG.
                long at=from-1200;
                List<LiveTvData.Programme> shows=new ArrayList<>();
                for(int j=0;j<3;j++){
                    long end=at+(j==0?5100-i*320:3600+i*120);
                    shows.add(new LiveTvData.Programme(at,end,programmes[i][j],"",i==0&&j==0?"https://vela-fixture.invalid/art/feature.jpg":""));
                    at=end;
                }
                result.put(c.id,shows);
            }
            return result;
        }
    }
    @Override protected void captureGuideViews(View entry)throws Exception{
        VelaWidgets.State state=new VelaWidgets.State();state.items.add("clock");state.format=1;
        ui(()->VelaWidgets.save(context,state));
        TvTimelineView guide=(TvTimelineView)timeline();
        View pane=(View)field(home,"content");
        await(()->guide.programme()!=null&&pane.getTranslationX()==0f&&pane.getTranslationY()==0f);
        ui(entry::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        List<View> categories=(List<View>)field(field(home,"guide"),"categoryViews");
        check(categories.get((Integer)field(field(home,"guide"),"category")).hasFocus(),"Down missed the loaded antenna category");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(guide::hasFocus);
        await(()->((ImageView)field(field(home,"guide"),"guideBackdrop")).getDrawable()!=null);
        TextView coming=(TextView)field(field(home,"guide"),"nextWhen");
        TextView secondary=(TextView)field(field(home,"guide"),"nextTitle");
        TextView command=(TextView)field(field(field(home,"guide"),"guideHeader"),"command");
        check(L10n.text("Coming up").contentEquals(coming.getText()),"Repeated the end of the current show");
        shot("guia");
        int width=guide.getWidth();
        android.graphics.Rect bounds=rect(guide);
        View drawer=(View)field(field(home,"guide"),"drawer");
        check(width==1658&&drawer.getAlpha()==0f,"Guide does not use all available space");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->!guide.followsNow()&&bounds.equals(rect(guide)));
        check(secondary.getTop()==command.getTop()&&secondary.getLeft()>command.getRight()&&
                L10n.text("Back · Return to live TV").contentEquals(secondary.getContentDescription()),
                "Future antenna programme does not show both keys together");
        shot("guia-despues");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->guide.hasFocus()&&guide.getWidth()==width&&guide.followsNow());
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->!guide.followsNow()&&bounds.equals(rect(guide)));
        key(KeyEvent.KEYCODE_BACK);
        await(()->guide.hasFocus()&&guide.getWidth()==width&&guide.followsNow());
        ui(entry::requestFocus);key(KeyEvent.KEYCODE_DPAD_RIGHT);
        View options=home.getCurrentFocus();
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(field(home,"guide"),"modal")!=null);
        View modal=(View)field(field(home,"guide"),"modal");
        check(modal.hasFocus(),"Antenna actions opened without remote focus");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(modal.hasFocus(),"Antenna options lost focus while changing actions");
        shot("lite-options");key(KeyEvent.KEYCODE_BACK);
        await(()->field(field(home,"guide"),"modal")==null&&options.hasFocus());
        checkPicker();
        ui(entry::requestFocus);
    }
    private void checkPicker()throws Exception{
        phase="antenna picker over a simulated tuner";
        FrameLayout surface=home.findViewById(android.R.id.content);
        LiteAntennaPlayer[] holder=new LiteAntennaPlayer[1];
        try{
            ui(()->{
                List<LiveTvData.Channel> extended=new ArrayList<>(home.data.values);
                extended.add(new LiveTvData.Channel(107,"owned-input","7","Canal 7",false,true,false));
                LiteAntennaPlayer p=holder[0]=new LiteAntennaPlayer(home,home.data,extended.get(0),extended,
                        new LiteAntennaPlayer.Host(){public void exit(){}public void nativeTv(LiveTvData.Channel c){}});
                surface.addView(p,new FrameLayout.LayoutParams(-1,-1));
                p.remote(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
                p.remote(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
            });
            LiteAntennaPlayer p=holder[0];
            List<View> rows=(List<View>)field(p,"pickerRows");
            await(()->rows.size()==6&&rows.get(0).hasFocus());
            View first=rows.get(0),last=rows.get(5);
            ViewGroup picker=(ViewGroup)field(p,"picker");
            View active=picker.findViewWithTag("@list");
            key(KeyEvent.KEYCODE_DPAD_UP);
            await(active::hasFocus);
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(first::hasFocus);
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(()->rows.get(1).hasFocus());
            await(()->((TextView)field(p,"pickerCaption")).getText().toString().contains("Antena 3 Noticias"));
            TextView counter=(TextView)field(p,"pickerCaption");
            await(()->counter.getLineCount()==2);
            check(counter.getText().toString().contains("1–6 / 7")&&counter.getLayout().getEllipsisCount(1)==0,"Next programme displaced the antenna count");
            check(((TextView)rows.get(1).findViewWithTag("show")).getText().toString().equals("La ruleta de la suerte"),"Antenna picker title mismatch");
            check(((ViewGroup)first).getChildCount()==4&&(Boolean)field(first,"playing")&&!(Boolean)field(rows.get(1),"playing"),
                    "Antenna progress or playback marker inflated extra views or followed focus");
            check(((TextView)rows.get(1).findViewWithTag("name")).getText().toString().contains("2 · Antena 3")
                    &&((TextView)rows.get(1).findViewWithTag("left")).length()>0,"Antenna dial or time missing");
            shot("antena-selector");
            TextView notice=(TextView)field(p,"message");
            check(Math.abs(notice.getPaddingRight()-notice.getPaddingLeft()-696*notice.getWidth()/1920f)<=1,"Tuner message is not centered in the uncovered picture");
            ui(()->call(p,"failure",new Class<?>[]{String.class},L10n.text("No antenna signal. Check the antenna cable.")));
            shot("antena-senal");
            check(notice.getLayout().getHeight()<notice.getHeight()&&notice.getLayout().getEllipsisCount(notice.getLineCount()-1)==0,
                    "Signal and recovery keys must fit beside the channel list");
            ui(rows.get(5)::requestFocus);
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(()->rows.size()==1&&rows.get(0).hasFocus()&&"7–7 / 7".contentEquals(((TextView)field(p,"pickerCaption")).getText()));
            check(rows.get(0)==first&&field(p,"pickerCaption")==counter&&last.getVisibility()==View.GONE
                    &&!(Boolean)field(first,"playing")&&((TextView)first.findViewWithTag("left")).length()==0,
                    "Paging rebuilt the shell or kept the previous channel's playback state");
            key(KeyEvent.KEYCODE_DPAD_UP);
            await(()->rows.size()==6&&rows.get(5).hasFocus());
            check(rows.get(5)==last&&picker.findViewWithTag("@list")==active&&(Boolean)field(first,"playing"),
                    "Returning to the first page rebuilt the row slots or lost the tuned channel");
            ui(rows.get(1)::requestFocus);
            await(()->((TextView)field(p,"pickerCaption")).getText().toString().contains("Antena 3 Noticias"));
            ui(()->{
                p.remote(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));
                p.remote(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));
            });
            check(notice.getPaddingRight()==notice.getPaddingLeft(),"Tuner notice stayed off centre after closing the list");
            check(rows.isEmpty()&&field(p,"pickerCaption")==null&&field(p,"pickerSlots")==null&&picker.getChildCount()==0
                    &&((Map<?,?>)field(p,"programmes")).size()<=1,"Antenna drawer retained off-screen rows or programmes");
        }finally{
            ui(()->{if(holder[0]!=null){holder[0].close();surface.removeView(holder[0]);}});
        }
    }
    public static final class Home extends LiteHomeActivity {Data data;protected boolean allowAutomaticChecks(){return false;}protected LiteAntennaData createAntennaData(){if(data==null)data=new Data(this);return data;}}
    public Activity newActivity(ClassLoader l,String n,Intent i)throws InstantiationException,IllegalAccessException,ClassNotFoundException{return n.equals(LiteHomeActivity.class.getName())?new Home():super.newActivity(l,n,i);}
    private String priorMode;
    @Override public void finish(int code,Bundle results){
        if("full".equals(priorMode))VelaEdition.select(context,"full");
        super.finish(code,results);
    }
    private Home home;protected Activity launch(){
        priorMode=VelaEdition.mode(context);
        if(VelaEdition.unified(context))VelaEdition.select(context,"lite");
        home=(Home)startActivitySync(new Intent(context,LiteHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return home;}
    protected void television(){call(home,"show",new Class[]{int.class,boolean.class},1,false);}
    protected View discoverButton()throws Exception{Object g=field(home,"guide");return g==null||((Boolean)field(g,"loading"))?null:text((View)g,L10n.text("What to watch"));}
    protected void verifyLoadingNavigation()throws Exception{
        List<View> categories=(List<View>)field(field(home,"guide"),"categoryViews");
        try{
            check(categories.get(2).hasFocus(),"No category focus while tuner is loading");
            key(KeyEvent.KEYCODE_DPAD_DOWN);check(categories.get(3).hasFocus(),"Cannot move while tuner is loading");
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check((Integer)field(field(home,"guide"),"category")==3,"Category selection ignored before channel data");
            key(KeyEvent.KEYCODE_DPAD_UP);key(KeyEvent.KEYCODE_DPAD_RIGHT);
        }finally{home.data.catalogReady.countDown();}
    }
    protected void verifyGuideEntry()throws Exception{
        VelaHub.Host provider=new LiteToolsData(home){public void activate(VelaHub.Hit hit){}public void closed(boolean changed){}};
        LiveTvData.Channel ch=home.data.values.get(0);
        VelaShows.Airing airing=new VelaShows.Airing("Movie",ch.name,12345,23456).onChannel("lite-antenna",ch.identity);
        VelaAutoTune.Plan plan=provider.switchPlan(airing,new CancellationSignal());
        check(plan!=null&&plan.scope.equals("antenna")&&plan.key.equals(ch.alias)
                &&LiteChannelPersonal.resolveActivity(home,plan.key,home.data.values)==ch,
                "Scheduled switch did not use the tuner's current station key");
        List<View> categories=(List<View>)field(field(home,"guide"),"categoryViews");
        boolean focused=false;for(View v:categories)if(v!=null&&v.hasFocus())focused=true;
        check(focused,"Loaded antenna guide stole focus from categories");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(timeline().hasFocus(),"Right did not enter the antenna guide");
    }
    protected View timeline()throws Exception{return (View)field(field(home,"guide"),"timeline");}
    protected VelaWidgets.Strip widgets()throws Exception{return (VelaWidgets.Strip)field(home,"headerWidgets");}
    protected VelaHub currentHub()throws Exception{return (VelaHub)field(home,"hub");}
    protected void installFixture(VelaHub hub){call(home,"closeTelevision",new Class[]{});set(home,"hub",hub);try{((View)field(home,"content")).setVisibility(View.INVISIBLE);FrameLayout shell=(FrameLayout)field(home,"shell");FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(1790,940);p.leftMargin=112;p.topMargin=116;shell.addView(hub,p);((View)field(home,"rail")).bringToFront();call(home,"styleNavigation",new Class[]{});}catch(Exception e){throw new RuntimeException(e);}}
    protected void removeFixture(){set(home,"hub",null);television();}
    protected List<VelaHub.Hit> channels(String query){List<VelaHub.Hit> out=new ArrayList<>();for(LiveTvData.Channel c:home.data.values)if(c.name.equals(query))out.add(new VelaHub.Hit("Channel",c.name,"Demo",c));return out;}
}
