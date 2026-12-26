package tv.vela.launcher;

import android.app.*;import android.content.*;import android.graphics.Bitmap;import android.os.*;import android.speech.*;import android.view.*;import android.widget.*;import java.io.*;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.atomic.AtomicInteger;

/** Shared production key/result routing, real Activity pause/resume and bounded themed voice results. */
public final class AndroidVoiceTest extends Instrumentation {
    /** An external recognizer result fixture, never part of either production APK. */
    public static final class Recognizer extends Activity {
        public void onCreate(Bundle state){super.onCreate(state);new Handler(Looper.getMainLooper()).postDelayed(()->{setResult(RESULT_OK,new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,new ArrayList<>(Collections.singletonList(getIntent().getStringExtra("words")))));finish();},200);}
    }
    static Intent reply(String text){return new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,new ArrayList<>(Collections.singletonList(text)));}
    private Bundle arguments;private String previousMode;
    private Context context;private Activity activity;private String previous,profile,language,phase="setup";private boolean lite;private VelaHub fixture;private ActivityMonitor monitor,launch;
    private final AtomicInteger calls=new AtomicInteger(),activated=new AtomicInteger(),discoveries=new AtomicInteger();private volatile List<VelaHub.Hit> values=Collections.emptyList();private volatile String searched="";private int mode,genre;
    interface Ready{boolean ready()throws Exception;}
    void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{for(Class<?> t=o.getClass();t!=null;t=t.getSuperclass())try{Field f=t.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(name);}
    // An active listening animation can keep the UI busy past the recognizer timeout.
    void ui(Runnable job){Throwable[] error={null};runOnMainSync(()->{try{job.run();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new AssertionError(error[0]);}
    void await(Ready ready)throws Exception{long end=SystemClock.elapsedRealtime()+15000;while(SystemClock.elapsedRealtime()<end){
        boolean[] done={false};
        ui(()->{try{done[0]=ready.ready();}catch(Exception failure){throw new RuntimeException(failure);}});
        if(done[0])return;Thread.sleep(50);
    }throw new AssertionError("Timeout: "+phase);}
    VelaHub actual()throws Exception{return (VelaHub)field(activity,"hub");}
    void key(int code,int action){ui(()->activity.dispatchKeyEvent(new KeyEvent(action,code)));}
    void parse(String words,String query,int target,boolean open){VelaVoice.Request r=VelaVoice.parse(words);check(r.query.equals(query)&&r.target==target&&r.open==open,"Wrong command: "+words+" -> "+r.query+" / "+r.target);}
    LiveTvData.Channel channel(String id,String name)throws Exception{
        Constructor<?> ctor=lite?LiveTvData.Channel.class.getDeclaredConstructor(long.class,String.class,String.class,String.class,boolean.class,boolean.class,boolean.class):LiveTvData.Channel.class.getDeclaredConstructor(String.class,String.class,String.class,String.class,List.class);ctor.setAccessible(true);
        return (LiveTvData.Channel)(lite?ctor.newInstance(Long.parseLong(id),"owned-fixture","1",name,false,true,false):ctor.newInstance(id,name,"Demo","",Collections.singletonList("http://127.0.0.1:9/never-play.ts")));
    }
    void relevance(){
        VelaVoice.Term prime=new VelaVoice.Term("Amazon Prime Video"),shortPrime=new VelaVoice.Term("Prime Video");
        VelaVoice.Term disney=new VelaVoice.Term("Disney Plus"),brand=new VelaVoice.Term("Disney+");
        check(prime.matchesApp(shortPrime)&&disney.matchesApp(brand),"An exact spoken app alias was filtered out");
        check(!prime.matchesApp(new VelaVoice.Term("Prime"))&&!disney.matches(brand),"App aliases affected unrelated searches");
        check(!new VelaVoice.Term("+").matchesApp(new VelaVoice.Term("-")),"Empty app keys were treated as aliases");
        VelaHub.Hit app=new VelaHub.Hit("App","Prime Video","",new Intent(Intent.ACTION_MAIN));
        VelaHub.Hit extra=new VelaHub.Hit("App","Amazon Prime Video Help","",new Intent(Intent.ACTION_MAIN));
        VelaVoice.Request spoken=VelaVoice.parse("Abre Amazon Prime Video");
        check(VelaVoice.ordered(spoken.query,spoken,Arrays.asList(extra,app)).get(0)==app,"An app alias lost to a partial title");
        long now=System.currentTimeMillis()/1000;
        VelaHub.Hit first=new VelaHub.Hit("Programme","Alien","",new VelaShows.Airing("Alien","Demo",now+600,now+1200));
        VelaHub.Hit later=new VelaHub.Hit("Programme","Alien","",new VelaShows.Airing("Alien","Demo",now+1200,now+1800));
        VelaHub.Hit live=new VelaHub.Hit("Programme","Alien","",new VelaShows.Airing("Alien","Demo",now-600,now+600));
        VelaHub.Hit copy=new VelaHub.Hit("Plex","Alien","",new Object());
        VelaHub.Hit prefix=new VelaHub.Hit("Plex","Aliens","",new Object());
        List<VelaHub.Hit> hits=Arrays.asList(first,later,live,prefix,copy);
        check(VelaVoice.ordered("Alien",null,hits).equals(Arrays.asList(live,copy,first,later,prefix)),
                "Future repeats displaced a watchable title or lost their schedule order");
        check(VelaVoice.ordered("Alien",VelaVoice.parse("Busca la película Alien"),hits).equals(Arrays.asList(copy,prefix)),
                "A scoped movie query included television listings");
    }
    void grammar()throws Exception{
        relevance();
        parse("Busca el canal Deportes","Deportes",VelaVoice.CHANNEL,false);
        parse("Busca la aplicación HDMI Control","HDMI Control",VelaVoice.APP,false);
        parse("Cambia a la entrada 2","HDMI 2",VelaVoice.INPUT,true);
        VelaVoice.Request library=VelaVoice.parse("Busca deportes en Jellyfin");
        check(library.target==VelaVoice.MEDIA&&library.query.equals("deportes")&&library.provider.equals("jellyfin"),"An explicit library was replaced by guide discovery");
        parse("Por favor, pon el canal La Uno.","La 1",VelaVoice.CHANNEL,true);parse("Abre la aplicación YouTube, por favor","YouTube",VelaVoice.APP,true);parse("Cambia a HDMI dos","HDMI 2",VelaVoice.INPUT,true);parse("Busca la película Dune","Dune",VelaVoice.MEDIA,false);
        parse("open the app Plex","Plex",VelaVoice.APP,true);parse("ouvre la chaîne La Uno","La 1",VelaVoice.CHANNEL,true);parse("öffne die App Plex","Plex",VelaVoice.APP,true);parse("apri il canale La Uno","La 1",VelaVoice.CHANNEL,true);parse("abrir o canal La Uno","La 1",VelaVoice.CHANNEL,true);
        parse("Búscame la película \"Alien\" en Plex","Alien",VelaVoice.MEDIA,false);check(VelaVoice.parse("busca Alien en Jellyfin").provider.equals("jellyfin"),"Provider name polluted title");
        parse("Dune","Dune",VelaVoice.ANY,false);parse("busca YouTube","YouTube",VelaVoice.APP,false);VelaVoice.Request sports=VelaVoice.parse("Busca documentales esta noche");check(sports.target==VelaVoice.DISCOVERY&&sports.genre==3&&sports.tonight,"Tonight command lost its genre or time");
        check(VelaVoice.result(Activity.RESULT_CANCELED,reply("Open Plex")).isEmpty(),"Cancellation executed speech");Intent empty=new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,new ArrayList<>(Arrays.asList("",null,"Dune")));check(VelaVoice.result(Activity.RESULT_OK,empty).equals("Dune"),"Empty recognition alternative hid a valid result");
    }
    void session()throws Exception{
        monitor=addMonitor(new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),null,true);VelaVoice.Session s=new VelaVoice.Session();ui(()->{check(s.start(activity),"Recognizer launch failed");check(s.start(activity),"Duplicate press rejected its current request");});check(monitor.getHits()==1,"Repeated press opened multiple recognizers");Bundle state=new Bundle();s.save(state);VelaVoice.Session restored=new VelaVoice.Session();restored.restore(state);restored.result(context,Activity.RESULT_OK,reply("pon La Uno"));check(restored.take(context).query.equals("La 1")&&restored.take(context)==null,"Saved result was lost or replayed");
        String other=VelaWorkspace.create(context,"Other voice demo");try{VelaWorkspace.select(context,other);s.result(context,Activity.RESULT_OK,reply("open Plex"));check(s.take(context)==null,"Voice crossed local profiles");}finally{VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);}removeMonitor(monitor);monitor=null;
        Intent intent=VelaVoice.recognizer(activity);check(!intent.hasExtra(RecognizerIntent.EXTRA_LANGUAGE)&&intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS,0)==3,"Menu language overrides Google speech language or results are unbounded");
    }
    private VelaVoiceSearch integrated;private final List<FakeSpeech> engines=new ArrayList<>();
    private static final class FakeSpeech implements VelaVoiceSearch.Engine {
        RecognitionListener listener;int destroyed,stopped;
        public void start(Intent intent,RecognitionListener listener){this.listener=listener;if(!intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)||intent.hasExtra(RecognizerIntent.EXTRA_LANGUAGE))throw new AssertionError("Wrong integrated recognizer request");}
        public void stop(){stopped++;}public void cancel(){}public void destroy(){destroyed++;}
    }
    Bundle words(String text){Bundle b=new Bundle();b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,new ArrayList<>(Arrays.asList(text)));return b;}
    void armLegacy()throws Exception{monitor=addMonitor(new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),null,true);ui(()->{try{check(((VelaVoice.Session)field(activity,"voice")).start(activity),"Legacy compatibility session failed");}catch(Exception e){throw new RuntimeException(e);}});check(monitor.getHits()==1,"Legacy session did not launch its explicit intent");removeMonitor(monitor);monitor=null;}
    void contourPixels(Object signal)throws Exception{
        final Bitmap[] image={null};final android.graphics.RectF[] bar={null};ui(()->{try{View view=(View)signal;image[0]=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new android.graphics.Canvas(image[0]));bar[0]=new android.graphics.RectF((android.graphics.RectF)field(signal,"bar"));}catch(Exception e){throw new RuntimeException(e);}});
        try{android.graphics.RectF b=bar[0];int samples=0;for(int y=(int)b.top+40;y<b.bottom-40;y+=19)for(int x=(int)b.left+8;x<b.right-8;x+=17){if(Math.abs(x-(b.left+38))<25&&Math.abs(y-(b.top+64))<25)continue;check((image[0].getPixel(x,y)>>>24)==0,"Voice light leaked inside the sidebar");samples++;}check(samples>50,"Contour pixel check sampled too little");check((image[0].getPixel((int)b.left-1,(int)b.centerY())>>>24)>0,"The exterior voice contour is missing");}
        finally{if(image[0]!=null)image[0].recycle();}
    }
    void chooseKeyboardAfterSpeechError(){
        ui(integrated::start);
        FakeSpeech engine=engines.get(engines.size()-1);
        ui(()->engine.listener.onError(SpeechRecognizer.ERROR_NO_MATCH));
        key(KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.ACTION_DOWN);
        key(KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.ACTION_UP);
        key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN);
        key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP);
        check(!integrated.active(),"Use keyboard kept the voice prompt open");
    }
    void productionKeys()throws Exception{
        try(ParcelFileDescriptor grant=getUiAutomation().executeShellCommand("pm grant "+context.getPackageName()+" android.permission.RECORD_AUDIO");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(grant)){while(in.read()!=-1){}}
        ui(()->{
            ((VelaHub.Owner)activity).requestVoice();
            try{
                Field controller=activity.getClass().getDeclaredField("voiceSearchUI");
                controller.setAccessible(true);
                VelaVoiceSearch original=(VelaVoiceSearch)controller.get(activity);
                original.cancel();
                VelaVoiceSearch.Host host=(VelaVoiceSearch.Host)field(original,"host");
                integrated=new VelaVoiceSearch(activity,host,owner->{
                    FakeSpeech engine=new FakeSpeech();engines.add(engine);return engine;
                });
                controller.set(activity,integrated);
            }catch(Exception failure){throw new AssertionError(failure);}
        });
        monitor=addMonitor(new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),null,true);
        for(int code:new int[]{KeyEvent.KEYCODE_SEARCH,KeyEvent.KEYCODE_PROG_RED,KeyEvent.KEYCODE_F6}){
            if(code!=KeyEvent.KEYCODE_SEARCH)VelaRemote.assign(context,"voice_key",code);
            int before=engines.size();key(code,KeyEvent.ACTION_DOWN);check(engines.size()==before,"Voice started before key release");key(code,KeyEvent.ACTION_UP);await(()->engines.size()==before+1&&integrated.active());
            FakeSpeech engine=engines.get(before);runOnMainSync(()->{engine.listener.onReadyForSpeech(new Bundle());engine.listener.onRmsChanged(5);engine.listener.onPartialResults(words("busca la película Dune"));});
            if(code==KeyEvent.KEYCODE_F6){check(integrated.active(),"Listening UI closed before capture");Thread.sleep(300);Bitmap image=getUiAutomation().takeScreenshot();try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"voice-integrated-"+(lite?"lite":"full")+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}}
            ui(()->engine.listener.onResults(words("busca la película Dune")));await(()->!integrated.active()&&field(integrated,"closing")==null&&actual()!=null&&((EditText)field(actual(),"input")).getText().toString().equals("Dune"));check(engine.destroyed==1&&monitor.getHits()==0,"Vela launched an external voice window or retained a recognizer");
        }
        phase="keyboard fallback preserves current search";
        VelaHub current=actual();
        VelaSearchView search=(VelaSearchView)field(current,"searchView");
        ui(()->{search.input.requestFocus();search.input.setText("Arrival");search.input.setSelection(3);});
        chooseKeyboardAfterSpeechError();
        check(actual()==current&&search.input.hasFocus()&&"Arrival".contentEquals(search.input.getText())&&search.input.getSelectionStart()==3,"Use keyboard discarded the draft or moved its cursor");
        check("Dune".equals(field(current,"query")),"Use keyboard replaced the submitted search with its draft");
        ui(()->((VelaHub.Owner)activity).tools(4));
        chooseKeyboardAfterSpeechError();
        VelaSearchView fresh=(VelaSearchView)field(actual(),"searchView");
        check(fresh!=null&&fresh.input.hasFocus()&&fresh.input.length()==0,"Keyboard from Profiles reused a closed draft or failed to focus the new editor");
        phase="production-keys";
        // The sole listening surface is the rail; capture and processing never create a prompt or dim Home.
        ui(integrated::start);FakeSpeech motion=engines.get(engines.size()-1);ui(()->{motion.listener.onReadyForSpeech(new Bundle());motion.listener.onRmsChanged(9);});
        Object panel=field(integrated,"panel"),signal=field(panel,"signal");check(field(panel,"strip")==null&&((View)panel).getBackground()==null,"Listening created a transcript panel or darkened Home");
        View sidebar=activity.findViewById(android.R.id.content).findViewWithTag("vela-sidebar");
        if(sidebar!=null){
            android.view.ViewGroup.LayoutParams original=sidebar.getLayoutParams();
            int width=original.width;
            ui(()->{original.width=332;sidebar.setLayoutParams(original);});
            await(()->((View)signal).getWidth()>=350);
            contourPixels(signal);
            ui(()->{original.width=width;sidebar.setLayoutParams(original);});
        }
        float[] phaseBefore={0};
        ui(()->{try{phaseBefore[0]=(Float)field(signal,"phase");}catch(Exception e){throw new RuntimeException(e);}motion.listener.onRmsChanged(9);});
        await(()->(Float)field(signal,"phase")!=phaseBefore[0]&&(Float)field(signal,"energy")>0);
        contourPixels(signal);key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP);check(motion.stopped==1,"OK did not finish quiet listening");check(field(panel,"strip")==null&&((View)panel).getBackground()==null,"Processing displayed a bottom panel");check(!(Boolean)field(signal,"ready")&&(Boolean)field(signal,"processing")&&field(signal,"pulse")!=null,"Processing lost its quieter indicator");ui(integrated::cancel);check(field(signal,"pulse")==null&&motion.destroyed==1,"Closing voice retained an animation clock");
        String namespace=lite?"lite_home":"visuals",motionKey=lite?"reduce_motion":"reducedMotion";VelaWorkspace.prefs(context,namespace).edit().putBoolean(motionKey,true).commit();
        ui(integrated::start);FakeSpeech reduced=engines.get(engines.size()-1);ui(()->reduced.listener.onReadyForSpeech(new Bundle()));Object staticSignal=field(field(integrated,"panel"),"signal");check(field(staticSignal,"pulse")==null&&(Boolean)field(staticSignal,"ready"),"Reduced motion started a voice animation");ui(integrated::cancel);VelaWorkspace.prefs(context,namespace).edit().putBoolean(motionKey,false).commit();
        check(!VelaVoice.key(KeyEvent.KEYCODE_ASSIST)&&!VelaVoice.key(KeyEvent.KEYCODE_VOICE_ASSIST),"Google buttons were claimed by Vela");
        int before=engines.size();ui(()->activity.dispatchKeyEvent(new KeyEvent(0,0,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_F6,0,0,0,0,KeyEvent.FLAG_CANCELED)));check(engines.size()==before,"Cancelled shortcut captured audio");
        ui(integrated::start);FakeSpeech stale=engines.get(engines.size()-1);runOnMainSync(()->stale.listener.onReadyForSpeech(new Bundle()));ui(integrated::pause);ui(()->stale.listener.onResults(words("Open Plex")));check(!integrated.active()&&stale.destroyed==1,"Paused voice delivered a result or kept the engine");ui(integrated::resume);check(engines.size()==before+1,"Voice restarted automatically after foreground restoration");
        ui(integrated::start);FakeSpeech cross=engines.get(engines.size()-1);String other=VelaWorkspace.create(context,"Other voice profile");VelaWorkspace.select(context,other);ui(()->cross.listener.onResults(words("Open Plex")));check(!integrated.active()&&cross.destroyed==1,"Integrated speech crossed profiles");VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);
        ui(integrated::start);FakeSpeech error=engines.get(engines.size()-1);ui(()->error.listener.onError(SpeechRecognizer.ERROR_NO_MATCH));check(integrated.active()&&error.destroyed==1,"Speech error kept the microphone active or lost retry UI");Object failurePanel=field(integrated,"panel");check(((View)field(failurePanel,"strip")).isShown()&&((View)field(failurePanel,"retry")).hasFocus(),"Speech error did not expose focused recovery controls");key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_DOWN);key(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.ACTION_UP);FakeSpeech retried=engines.get(engines.size()-1);ui(()->retried.listener.onReadyForSpeech(new Bundle()));check(!((View)field(failurePanel,"strip")).isShown()&&((View)failurePanel).getBackground()==null,"Retry did not return to quiet listening");key(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_DOWN);key(KeyEvent.KEYCODE_BACK,KeyEvent.ACTION_UP);check(!integrated.active(),"Back did not dismiss voice retry");
        ui(integrated::start);FakeSpeech systemBack=engines.get(engines.size()-1);ui(activity::onBackPressed);check(!integrated.active()&&systemBack.destroyed==1&&!activity.isFinishing(),"System Back did not cancel only the active voice session");
        check(monitor.getHits()==0,"Integrated speech opened the Google recognizer Activity");removeMonitor(monitor);monitor=null;
    }
    void roundTrip()throws Exception{
        armLegacy();
        Intent external=new Intent().setClassName(getContext().getPackageName(),Recognizer.class.getName()).putExtra("words","busca la película Arrival");ui(()->activity.startActivityForResult(external,VelaVoice.REQUEST));
        await(()->activity.hasWindowFocus()&&actual()!=null&&((EditText)field(actual(),"input")).getText().toString().equals("Arrival"));
        Intent query=new Intent(Intent.ACTION_SEARCH).setClassName(context.getPackageName(),activity.getClass().getName()).putExtra(SearchManager.QUERY,"Open Water").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);context.startActivity(query);
        await(()->actual()!=null&&((EditText)field(actual(),"input")).getText().toString().equals("Open Water"));check(activity.getIntent().getAction()==null,"Consumed Android search will replay after recreation");
        SearchManager search=(SearchManager)activity.getSystemService(Context.SEARCH_SERVICE);check(search.getSearchableInfo(new ComponentName(activity,activity.getClass()))!=null,"Android cannot discover the searchable Activity");
    }
    void appAliases()throws Exception{
        VelaHub.Host host=(VelaHub.Host)field(actual(),"host");
        VelaVoice.Request exact=VelaVoice.parse("Busca la aplicación Voice test alternate");
        List<VelaHub.Hit> alternate=host.voiceSearch(exact,0,new CancellationSignal());
        ComponentName alias=new ComponentName(getContext().getPackageName(),"tv.vela.launcher.VoiceTestAlternate");
        check(alternate.size()==1&&alias.equals(((Intent)alternate.get(0).value).getComponent()),"An unmatched TV entry hid a matching launcher alias from the same package");
        List<VelaHub.Hit> common=host.voiceSearch(VelaVoice.parse("Busca la aplicación Voice test"),0,new CancellationSignal());
        ComponentName tvEntry=new ComponentName(getContext().getPackageName(),Recognizer.class.getName());
        check(common.size()==1&&tvEntry.equals(((Intent)common.get(0).value).getComponent()),"Matching both entries duplicated the app or lost the TV entry");
    }
    void openInstalledApp()throws Exception{
        VelaVoice.firstResult(context,true);
        ComponentName testApp=new ComponentName(getContext().getPackageName(),Recognizer.class.getName());
        android.content.pm.PackageManager pm=context.getPackageManager();
        String label=pm.getActivityInfo(testApp,0).loadLabel(pm).toString();
        armLegacy();
        launch=addMonitor(new IntentFilter(Intent.ACTION_MAIN),new ActivityResult(Activity.RESULT_CANCELED,null),true);
        Intent external=new Intent("tv.vela.tests.RECOGNIZE").setClassName(getContext().getPackageName(),Recognizer.class.getName()).putExtra("words","abre la aplicación "+label);ui(()->activity.startActivityForResult(external,VelaVoice.REQUEST));
        await(()->launch.getHits()==1&&actual()==null&&activity.hasWindowFocus());check((Boolean)field(activity,lite?"visible":"foreground"),"Application command executed without restoring the launcher");removeMonitor(launch);launch=null;
    }
    void createFixture(){calls.set(0);activated.set(0);discoveries.set(0);ui(()->{fixture=new VelaHub(activity,new VelaHub.Host(){public List<VelaHub.Hit> search(String q,int p,CancellationSignal signal){signal.throwIfCanceled();searched=q;calls.incrementAndGet();return values;}public List<VelaShows.Airing> airings(String q,int p,CancellationSignal signal){return Collections.emptyList();}public List<VelaShows.Airing> discover(int m,int g,int p,CancellationSignal signal){mode=m;genre=g;discoveries.incrementAndGet();return Collections.emptyList();}public void activate(VelaHub.Hit hit){activated.incrementAndGet();}public VelaToolsData.Report diagnosis(CancellationSignal s){return new VelaToolsData.Report("");}public void repair(){}public void closed(boolean changed){}public String scope(){return "owned-voice-fixture";}},0);activity.addContentView(fixture,new android.view.ViewGroup.LayoutParams(-1,-1));});}
    void submit(String words){ui(()->fixture.voiceResult(Activity.RESULT_OK,reply(words)));}
    void fixtures()throws Exception{
        if(actual()!=null)ui(()->{try{actual().close();}catch(Exception e){throw new RuntimeException(e);}});
        VelaHub.Hit app=new VelaHub.Hit("App","YouTube","Demo",new Intent(Intent.ACTION_MAIN).setPackage("org.example.video")),tv=new VelaHub.Hit("Channel","YouTube","Demo",channel("41","YouTube"));values=Arrays.asList(app,tv);VelaVoice.firstResult(context,true);createFixture();submit("abre la aplicación YouTube");await(()->activated.get()==1);check(calls.get()==1,"Open command launched duplicate searches");
        VelaVoice.firstResult(context,false);values=Arrays.asList(new VelaHub.Hit("Channel","La 1","Demo",channel("41","La 1")),new VelaHub.Hit("Channel","La 1","Demo",channel("42","La 1")));createFixture();submit("pon el canal La Uno");await(()->field(fixture,"searchView")!=null&&((List<?>)field(field(fixture,"searchView"),"tiles")).size()>0);check(activated.get()==0&&calls.get()==1&&searched.equals("La 1"),"Ambiguous channel was guessed or voice query duplicated");
        ui(fixture::close);values=Collections.singletonList(app);createFixture();submit("busca YouTube");await(()->field(fixture,"searchView")!=null&&((List<?>)field(field(fixture,"searchView"),"tiles")).size()>0);check(activated.get()==0&&calls.get()==1,"Search command opened an app instead of showing results");
        Bitmap b=getUiAutomation().takeScreenshot();if(b!=null){try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"voice-results.png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}ui(fixture::close);
        values=Collections.emptyList();createFixture();submit("busca documentales esta noche");await(()->discoveries.get()==1);check(calls.get()==0&&mode==1&&genre==3&&fixture.page()==8,"Discovery wasted a text lookup or lost Tonight");ui(fixture::close);
        values=Collections.singletonList(new VelaHub.Hit("Channel","Deportes","Demo",channel("43","Deportes")));
        createFixture();submit("Busca el canal Deportes");
        await(()->calls.get()==1&&((List<?>)field(field(fixture,"searchView"),"tiles")).size()==1);
        check(fixture.page()==0&&discoveries.get()==0&&searched.equals("Deportes"),"An explicitly requested channel opened the programme guide");
        ui(fixture::close);
        TvInputs.Entry off=new TvInputs.Entry("demo","owned-fixture","HDMI 2","HDMI 2","hdmi",TvInputs.DISCONNECTED,false);check(!VelaVoice.exact(VelaVoice.parse("abre HDMI dos"),new VelaHub.Hit("HDMI","HDMI 2","",off)),"Disconnected HDMI auto-opened");
    }
    public void onCreate(Bundle b){super.onCreate(b);arguments=b;start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();try{
        try(ParcelFileDescriptor f=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(f)){check(in.read()=='1',"Owned emulator required");}RefinementHttp.install(url->null);previousMode=VelaEdition.prefs(context).getString("mode","");String requested=arguments.getString("fixture","");if(requested.equals("unified-lite"))VelaEdition.select(context,"lite");if(requested.equals("unified-full"))VelaEdition.select(context,"full");lite=context.getPackageName().endsWith(".lite")||context.getSharedPreferences("vela-edition",0).getString("mode","").equals("lite");previous=VelaWorkspace.active(context);language=L10n.choice();profile=VelaWorkspace.create(context,"Voice Demo");VelaWorkspace.select(context,profile);L10n.choose(context,"en");Ui.init(context);context.getSharedPreferences("personalization",0).edit().putBoolean("initialized",true).putBoolean("complete",true).commit();VelaWorkspace.prefs(context,lite?"lite_updates":"updates").edit().putBoolean("automatic",false).commit();
        phase="grammar";grammar();activity=startActivitySync(new Intent().setClassName(context.getPackageName(),"tv.vela.launcher."+(lite?"LiteHomeActivity":"HomeActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));phase="session";session();phase="production-keys";productionKeys();phase="real-recognizer-roundtrip";roundTrip();phase="app-aliases";appAliases();phase="actual-installed-app-command";openInstalledApp();phase="themed-results";fixtures();
        result.putString("result","PASS six-language commands, Google language independence, Vela-only Search/remote/F6 bindings, native listening UI, Google keys preserved, lifecycle cancellation, stale-profile refusal and cancelled release, single request, one-use saved results, profile isolation, keyboard fallback with the submitted query, draft and cursor preserved, actual external recognizer Activity pause/result/resume, literal Android ACTION_SEARCH, searchable manifest, one text lookup, ambiguous selection, app/channel intent separation, Tonight discovery and disconnected HDMI guard. Synthetic speech only; no physical microphone or account.");
    }catch(Throwable error){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(error));try{VelaHub h=actual();result.putString("diagnosis","appLaunches="+(launch==null?-1:launch.getHits())+" window="+activity.hasWindowFocus()+" foreground="+field(activity,lite?"visible":"foreground")+" hub="+(h!=null)+(h==null?"":" query="+field(h,"query")+" status="+((TextView)field(h,"status")).getText()+" rows="+((List<?>)field(h,"controls")).size()));}catch(Exception ignored){}}finally{try{if(integrated!=null)ui(integrated::cancel);if(monitor!=null)removeMonitor(monitor);if(launch!=null)removeMonitor(launch);if(fixture!=null)ui(fixture::close);if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(language!=null)L10n.choose(context,language);if(previousMode!=null){if(previousMode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,previousMode);}}catch(Exception ignored){}}
        finish(result.containsKey("error")?1:-1,result);
    }
}
