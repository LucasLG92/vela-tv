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
        await(()->guide.programme()!=null);
        ui(entry::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        List<View> categories=(List<View>)field(field(home,"guide"),"categoryViews");
        check(categories.get((Integer)field(field(home,"guide"),"category")).hasFocus(),"Down missed the loaded antenna category");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(guide::hasFocus);
        shot("guia");
        int width=guide.getWidth();
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->guide.getWidth()>width);
        shot("guia-despues");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->guide.hasFocus()&&guide.getWidth()==width&&guide.followsNow());
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->guide.getWidth()>width);
        key(KeyEvent.KEYCODE_BACK);
        await(()->guide.hasFocus()&&guide.getWidth()==width&&guide.followsNow());
        ui(entry::requestFocus);key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(field(home,"guide"),"modal")!=null);
        shot("lite-options");key(KeyEvent.KEYCODE_BACK);
        await(()->field(field(home,"guide"),"modal")==null);
        ui(entry::requestFocus);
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
