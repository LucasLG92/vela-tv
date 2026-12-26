package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** One shared, themed surface mounted in the existing Activity, with one disposable worker. */
final class VelaHub extends FrameLayout {
    interface Owner {void tools(int page);default void widgetProgramme(){tools(3);}default boolean requestVoice(){return false;}default void programmeDetails(VelaShows.Airing airing){tools(8);}default void toolsStyles(){tools(6);}default void toolsLayout(){tools(6);}default void toolsGuide(String name){tools(9);}default void channelOptions(String name,Runnable favorite,VelaShows.Airing airing){toolsGuide(name);}}
    static final int EXPORT=8301,IMPORT=8302,NOTIFICATIONS=8303,WIDGETS=10,WEATHER=11,REMOTE=12,SEARCH_SETTINGS=13,HDMI_LAYOUT=14,WIDGET_TARGET=15,WIDGET_APPS=16;
    static final class Hit {
        final String kind,title,detail;final Object value;final boolean hasPoster;
        Hit(String kind,String title,String detail,Object value){this(kind,title,detail,value,false);}
        Hit(String kind,String title,String detail,Object value,boolean hasPoster){
            this.kind=kind;this.title=title;this.detail=detail;this.value=value;this.hasPoster=hasPoster;
        }
    }
    static final class Hits extends ArrayList<Hit> {boolean more,partial;}
    static final class CollectionHits extends ArrayList<Hit> {int nextOffset=-1;}
    interface Host {
        List<Hit> search(String query,int page,CancellationSignal cancel)throws Exception;
        default List<Hit> voiceSearch(VelaVoice.Request request,int page,CancellationSignal cancel)throws Exception{return search(request.query,page,cancel);}
        List<VelaShows.Airing> airings(String query,int page,CancellationSignal cancel)throws Exception;
        default List<VelaShows.Airing> followedAirings(Set<String> series,CancellationSignal cancel)throws Exception{throw new IOException("Programme reminders unavailable");}
        void activate(Hit hit);
        VelaToolsData.Report diagnosis(CancellationSignal cancel)throws Exception;
        void repair();
        default JSONObject reference(Hit hit)throws Exception{return null;}
        default Hit resolve(JSONObject item,CancellationSignal signal)throws Exception{return null;}
        default void prepareBackup()throws Exception{}
        default String scope(){return "antenna";}
        default String broadcastSource(){return "";}
        default VelaAutoTune.Plan switchPlan(VelaShows.Airing p,CancellationSignal signal)throws Exception{
            if(p.channelKey.isEmpty()||!p.source.equals(broadcastSource()))return null;
            Hit hit=resolve(VelaWatchlist.airing(p),signal);
            if(hit==null||!(hit.value instanceof LiveTvData.Channel))return null;
            LiveTvData.Channel channel=(LiveTvData.Channel)hit.value;
            return new VelaAutoTune.Plan(p.source,channel.id,TvChannelNames.display(channel.name),p);
        }
        default JSONObject mobileState(int page)throws Exception{return new JSONObject();}
        default void mobileAction(JSONObject data)throws Exception{throw new IOException("Unavailable");}
        default List<VelaShows.Airing> discover(int mode,int genre,int page,CancellationSignal signal)throws Exception{return airings("",page,signal);}
        default boolean hasCollections(){return false;}
        default int hiddenResumeCount(){return 0;}
        default void restoreResume(){}
        default List<VelaLayout.Service> homeServices(){return Collections.emptyList();}
        default CollectionHits collections(String source,int offset,CancellationSignal signal)throws Exception{return new CollectionHits();}
        default boolean collectionPinned(Hit hit){return false;}
        default void pinCollection(Hit hit)throws Exception{throw new IOException("Unavailable");}
        default boolean navigation(){return false;}
        default void contentFocused(){}
        default Runnable artwork(Hit hit,ImageView target,int width,int height){return null;}
        default boolean header(View from){return false;}
        default void title(String label){}
        default void readingChanged(){}
        void closed(boolean changed);
    }
    private final Activity activity;private final Host host;private final FrameLayout canvas,panel;private final LinearLayout options;
    private final View[] categories=new View[10];private final TextView[] labels=new TextView[10];private final TextView heading,caption,status,profileName,profileCaption,exitButton;
    private final Handler main=new Handler(Looper.getMainLooper());private final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,5,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2),r->{Thread t=new Thread(r,"vela-tools");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private Future<?> task;private CancellationSignal cancel=new CancellationSignal();private int epoch,page=-1,resultPage;private final long revision;private volatile boolean closed;private boolean changed,building=true,testing;private String capture="",query="";private JSONObject pending;private String restoreOrigin;private EditText input;
    private final ConcurrentLinkedQueue<AutoCloseable> disposables=new ConcurrentLinkedQueue<>();private VelaConnect mobile;private String correction="",guideQuery="";private int guidePage,discoveryMode,discoveryGenre,discoveryPage;
    private VelaHomeEditor homeEditor;private boolean searchSettings,hdmiLayout;private VelaDiscoveryView discovery;private VelaSearchView searchView;private VelaVoice.Request searchRequest;
    private VelaProgrammeArt programmeArt;private VelaPerformance.Session performance;private boolean stylePreview;private int collectionOffset;private final Deque<Integer> previousCollectionOffsets=new ArrayDeque<>();private String collectionSource="",detailLookup="";
    private Runnable detailBack;
    private boolean pinEntry,rememberRows;private JSONObject layoutDraft;private String grabbed="";
    private final List<View> controls=new ArrayList<>();private final int[] focusMemory=new int[10];
    private VelaVoice.Request spokenRequest;private int widgetPage;private boolean widgetOrdering;private int remoteLevel,remoteKey,remoteScan,remoteGesture;
    private SharedPreferences switchPlans;
    private String switchProfile="";
    private final Runnable updateSwitches=this::refreshSwitches;
    private final SharedPreferences.OnSharedPreferenceChangeListener switchesChanged=(prefs,key)->{
        if(switchPlans!=null&&(prefs==switchPlans||"active".equals(key))){
            main.removeCallbacks(updateSwitches);
            main.post(updateSwitches);
        }
    };
    private final Runnable remoteTimeout=this::remoteExpired;
    private void remoteExpired(){if(!closed&&remoteLevel==5&&testing){remoteShortcuts();status.setText(L10n.text("No button received. Your television may reserve it for the system."));first();}}
    private static final String[] EN={"Search","Backups","Reading","Programmes","Profiles","Remote & diagnostics","Home design","Mobile & sync","What to watch","Guide corrections"},ES={"Buscar","Copias","Lectura","Programas","Perfiles","Mando y diagnóstico","Diseñar inicio","Móvil y sincronización","Qué ver","Corregir guía"};
    private static String t(String en,String es){return VelaWorkspace.t(en,es);}
    VelaHub(Activity a,Host host,int initial){this(a,host,initial,false);}
    VelaHub(Activity a,Host host,int initial,boolean embedded){super(a);activity=a;this.host=host;revision=VelaWorkspace.registry(a).getLong("revision",0);if(!embedded)setBackground(VelaTheme.canvas());Ui.init(a);VelaReading.Stage scaled=new VelaReading.Stage(a,1790,940,!embedded);addView(scaled,new LayoutParams(-1,-1));canvas=new FrameLayout(a);scaled.addView(canvas);
        String profile=VelaWorkspace.profiles(a).get(VelaWorkspace.active(a));
        int cue=VelaTheme.cue(VelaReading.accent(a));
        View avatar=new View(a);avatar.setBackground(new ProfileBadge(profile,cue));put(canvas,avatar,78,26,84,84);
        profileName=text(profile,30,VelaTheme.WHITE);profileName.setTypeface(Ui.displaySemibold);
        profileName.setSingleLine();profileName.setEllipsize(TextUtils.TruncateAt.END);put(canvas,profileName,184,20,316,52);
        profileCaption=text(L10n.text("Profiles"),21,cue);put(canvas,profileCaption,184,74,316,38);
        exitButton=button("‹  "+L10n.text("Back"),this::close);put(canvas,exitButton,78,840,422,68);
        for(int i=0;i<categories.length;i++){final int p=i;TextView row=button(t(EN[i],ES[i]),()->{select(p);first(true);});labels[i]=row;row.setBackground(VelaTheme.category(VelaReading.accent(activity)));row.setCompoundDrawablesWithIntrinsicBounds(new Symbol(i),null,null,null);row.setCompoundDrawablePadding(18);row.setGravity(Gravity.CENTER_VERTICAL);sizeCategory(row,VelaReading.scale(a));row.setId(View.generateViewId());row.setOnFocusChangeListener((v,f)->{if(f){host.contentFocused();if(!building)select(p);}skin();});row.setOnKeyListener((v,k,e)->{if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;if(k==KeyEvent.KEYCODE_DPAD_RIGHT){first(true);return true;}if(k==KeyEvent.KEYCODE_DPAD_LEFT){if(!host.navigation())close();return true;}if(k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_DOWN){int at=p+(k==KeyEvent.KEYCODE_DPAD_DOWN?1:-1);if(at<0)categories[0].requestFocus();else if(at>=categories.length)exitButton.requestFocus();else categories[at].requestFocus();return true;}return false;});put(canvas,row,78,144+i*66,422,62);categories[i]=row;}
        View divider=new View(a);divider.setBackgroundColor(VelaTheme.LINE);put(canvas,divider,536,32,2,872);
        panel=new FrameLayout(a);put(canvas,panel,574,12,1154,904);
        LinearLayout column=new LinearLayout(a);column.setOrientation(LinearLayout.VERTICAL);put(panel,column,0,8,1154,808);
        heading=text("",44,VelaTheme.WHITE);heading.setSingleLine(true);heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTypeface(Ui.displaySemibold);heading.setPadding(22,0,22,0);column.addView(heading,new LinearLayout.LayoutParams(-1,74));
        caption=text("",23,VelaTheme.SECONDARY);caption.setMaxLines(3);caption.setPadding(24,6,24,26);
        caption.setEllipsize(TextUtils.TruncateAt.END);column.addView(caption,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        options=new LinearLayout(a);options.setOrientation(LinearLayout.VERTICAL);options.setPadding(0,0,0,24);
        scroll.addView(options,new ScrollView.LayoutParams(-1,-2));scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        column.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));
        status=text("",20,VelaTheme.SECONDARY);status.setMaxLines(2);status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);put(panel,status,24,824,1106,72);
        building=false;select(initial==REMOTE?5:initial==WIDGETS||initial==WEATHER||initial==WIDGET_TARGET||initial==WIDGET_APPS||initial==HDMI_LAYOUT?6:Math.max(0,Math.min(categories.length-1,initial==SEARCH_SETTINGS?0:initial)));if(searchView!=null)searchView.focusFirst();else if(discovery!=null)discovery.focusFirst();else categories[page].requestFocus();if(initial==SEARCH_SETTINGS){searchPreferences();}if(initial==HDMI_LAYOUT&&page==6)hdmiLayouts();if(page==6){
            if(initial==WIDGET_APPS)widgetApps();
            else if(initial==WIDGET_TARGET)widgetTarget();
            else if(initial==WEATHER)widgetWeather();
            else if(initial==WIDGETS)widgetSettings();
        }if(page==5&&initial==REMOTE){remoteShortcuts();first();}}
    void upcoming(){VelaShows.Airing next=VelaWidgets.next(activity);if(next!=null)airing(next);}
    void focusNavigation(){if(closed)return;if(homeEditor!=null){homeEditor.focusFirst();return;}if(searchView!=null){searchView.focusFirst();return;}if(discovery!=null){if(!host.navigation())discovery.focusFirst();}else categories[page].requestFocus();}
    int page(){return hdmiLayout?HDMI_LAYOUT:searchSettings?SEARCH_SETTINGS:remoteLevel>0?REMOTE:widgetPage==0?page:widgetPage;}
    boolean testingRemote(){return testing;}
    private TextView text(String value,int size,int color){TextView v=new TextView(activity);v.setText(value);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(activity));v.setTextColor(readingColor(color));v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private int readingColor(int color){
        return (color==VelaTheme.SECONDARY||color==VelaTheme.MUTED) && VelaReading.prefs(activity).getBoolean("contrast",false)?0xFFE0E1E8:color;
    }
    private TextView button(String value,Runnable action){TextView v=text(value,24,VelaTheme.WHITE);v.setGravity(Gravity.CENTER);v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);v.setBackground(VelaTheme.pill(false,VelaReading.accent(activity)));v.setPadding(22,14,22,14);v.setOnClickListener(w->action.run());v.setOnFocusChangeListener((w,f)->{if(f)host.contentFocused();v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);v.setBackground(VelaTheme.pill(f,VelaReading.accent(activity)));});return v;}
    private static GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
    private TextView row(String title,String description,Runnable action){Runnable checked=()->{if(VelaSessions.blocked(activity)&&page!=0&&page!=3&&page!=8&&!pinEntry){page=4;unlockPage();return;}action.run();};TextView v=button(title,checked);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,26*VelaReading.scale(activity));v.setPadding(24,14,24,14);VelaTheme.rowText(v,title,description,false);v.setBackground(VelaTheme.option(VelaReading.accent(activity)));v.setOnFocusChangeListener((w,f)->{if(f){host.contentFocused();if(rememberRows)focusMemory[page]=Math.max(0,controls.indexOf(v));}VelaTheme.rowText(v,title,description,f);});v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight((int)(90*VelaReading.scale(activity)));v.setNextFocusLeftId(categories[page].getId());v.setOnKeyListener(this::controlKey);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=4;options.addView(v,p);controls.add(v);return v;}
    private void note(String message){TextView v=text(message,22,VelaTheme.SECONDARY);v.setPadding(24,20,24,24);options.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private EditText field(String hint){EditText v=new EditText(activity);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,27*VelaReading.scale(activity));v.setTextColor(VelaTheme.WHITE);v.setHintTextColor(VelaTheme.SECONDARY);v.setHint(hint);v.setOnFocusChangeListener((view,focused)->{if(focused&&rememberRows)focusMemory[page]=Math.max(0,controls.indexOf(view));v.setBackground(round(focused?VelaTheme.pearl(VelaReading.accent(activity)):VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));v.setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);v.setHintTextColor(focused?0xFF454545:VelaTheme.SECONDARY);});v.setSingleLine(true);v.setInputType(android.text.InputType.TYPE_CLASS_TEXT);v.setTypeface(Ui.medium);v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});v.setPadding(24,16,24,16);v.setBackground(round(VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));v.setNextFocusLeftId(categories[page].getId());v.setOnKeyListener(this::controlKey);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,88);p.bottomMargin=16;options.addView(v,p);controls.add(v);return v;}
    private boolean controlKey(View view,int key,KeyEvent event){
        if(key==KeyEvent.KEYCODE_DPAD_LEFT&&(!(view instanceof EditText)||((EditText)view).getSelectionStart()==0&&((EditText)view).getSelectionEnd()==0)){if(event.getAction()==KeyEvent.ACTION_DOWN)categories[page].requestFocus();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN&&!controls.isEmpty()){int index=controls.indexOf(view);if(index>=0)controls.get(Math.max(0,Math.min(controls.size()-1,index+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)))).requestFocus();}return true;}return false;
    }
    private void first(){first(false);}
    private void first(boolean remembered){if(homeEditor!=null){homeEditor.focusFirst();return;}if(searchView!=null){searchView.focusFirst();return;}if(discovery!=null){discovery.focusFirst();return;}if((!isAttachedToWindow()||hasFocus())&&!controls.isEmpty())controls.get(remembered?Math.min(focusMemory[page],controls.size()-1):0).requestFocus();}
    private void clear(){detailBack=null;stopSwitches();hdmiLayout=false;if(homeEditor!=null){homeEditor.close();canvas.removeView(homeEditor);homeEditor=null;for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(VISIBLE);}searchSettings=false;if(searchView!=null){searchView.close();canvas.removeView(searchView);searchView=null;for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(VISIBLE);}if(discovery!=null){discovery.close();canvas.removeView(discovery);discovery=null;for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(VISIBLE);}main.removeCallbacks(remoteTimeout);rememberRows=false;if(programmeArt!=null){programmeArt.close();programmeArt=null;}if(performance!=null){performance.close();performance=null;}stylePreview=false;pinEntry=false;stopMobile();cancelWork();
        // Removing the focused option otherwise lets Android select a widget outside this panel.
        if(options.hasFocus()&&page>=0)categories[page].requestFocus();
        options.removeAllViews();controls.clear();status.setText("");testing=false;capture="";input=null;}
    private void skin(){for(int i=0;i<categories.length;i++){boolean focused=categories[i].hasFocus();int color=focused?VelaTheme.INK:page==i?VelaTheme.WHITE:readingColor(VelaTheme.SECONDARY);labels[i].setActivated(page==i);labels[i].setTextColor(color);android.graphics.drawable.Drawable icon=labels[i].getCompoundDrawables()[0];if(icon instanceof Symbol)((Symbol)icon).color(color);}}
    private void select(int p){if(closed||p==page)return;if(page>=0){int focused=controls.indexOf(activity.getCurrentFocus());if(focused>=0)focusMemory[page]=focused;}if(VelaSessions.blocked(activity)&&p!=0&&p!=3&&p!=8)p=4;layoutDraft=null;grabbed="";page=p;resultPage=0;pending=null;render();skin();}
    private void render(){remoteLevel=0;widgetPage=0;clear();rememberRows=true;host.title(L10n.text(page==8?"What to watch":"Personalisation"));heading.setText(t(EN[page],ES[page]));caption.setText("");if(page==0)searchPage();else if(page==1)backups();else if(page==2)reading();else if(page==3)shows();else if(page==4)profiles();else if(page==5)diagnostics();else if(page==6)design();else if(page==7)connections();else if(page==8)discover();else corrections();}
    private void searchPage(){
        for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(GONE);
        searchView=new VelaSearchView(activity,new VelaSearchView.Host(){
            public void search(String text){hideSearchKeyboard();query=text;searchRequest=null;spokenRequest=null;resultPage=0;VelaHub.this.search(false);}
            public void navigation(){if(!host.navigation())VelaHub.this.close();}public boolean header(View from){return host.header(from);}public void voice(){VelaHub.this.voice();}public void settings(){searchPreferences();}public void close(){VelaHub.this.close();}
            public void open(Hit hit){openSearchHit(hit);}public void save(Hit hit){try{JSONObject ref=host.reference(hit);if(ref==null)return;VelaWatchlist.toggle(activity,ref);searchView.message(L10n.text("Watch later updated"));}catch(Exception bad){searchView.message(L10n.text("Could not save this item."));}}
            public void next(int direction){resultPage=Math.max(0,resultPage+direction);VelaHub.this.search(direction<0);}public void focused(){host.contentFocused();}
            public Runnable artwork(Hit hit,ImageView target,int width,int height){return host.artwork(hit,target,width,height);}
        },query);put(canvas,searchView,0,0,1790,940);input=searchView.input;host.title(L10n.text("Search"));
        if(!query.isEmpty())search(false);
    }
    private void searchPreferences(){
        clear();if(VelaSessions.blocked(activity)){page=4;unlockPage();if(!controls.isEmpty())controls.get(0).requestFocus();return;}
        host.title(L10n.text("Settings"));searchSettings=true;heading.setText(L10n.text("Voice and search"));caption.setText(L10n.text("Choose what happens after Vela recognises your voice. Keyboard searches always show results."));
        boolean first=VelaVoice.firstResult(activity);
        row((!first?"✓  ":"")+L10n.text("Show results"),L10n.text("Choose from matching films, channels, apps and inputs."),()->saveSearchPreference(false));
        row((first?"✓  ":"")+L10n.text("Open first match"),L10n.text("Open the top available result automatically. No match keeps the results on screen."),()->saveSearchPreference(true));
        row(L10n.text("Remote shortcuts"),L10n.text("Assign a button to Vela voice search"),()->{remoteShortcuts();first();});
        row(L10n.text("Back to search"),"",()->{render();first();});controls.get(first?1:0).requestFocus();
    }
    private void saveSearchPreference(boolean first){if(VelaSessions.blocked(activity)){page=4;unlockPage();return;}VelaVoice.firstResult(activity,first);changed=true;searchPreferences();}
    private void openSearchHit(Hit hit){if(hit.value instanceof VelaShows.Airing){airing((VelaShows.Airing)hit.value);return;}close();host.activate(hit);}
    void searchKeyboard(){
        if(closed)return;
        if(page!=0)select(0);
        else if(searchView==null)render();
        if(searchView==null||!searchView.input.requestFocus())return;
        InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.showSoftInput(searchView.input,InputMethodManager.SHOW_IMPLICIT);
    }
    private void hideSearchKeyboard(){
        if(input==null)return;
        InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    private void search(boolean returningToPreviousPage){search(returningToPreviousPage,false);}
    private void search(boolean returningToPreviousPage,boolean restoring){
        if(searchView==null)return;
        if(query.isEmpty()){cancelWork();spokenRequest=null;searchRequest=null;searchView.idle();searchView.message(L10n.text("Enter a name to search."));return;}
        searchView.loading(query,restoring);String q=query,scope=host.scope();int p=resultPage;VelaVoice.Request spoken=spokenRequest;spokenRequest=null;if(spoken!=null)searchRequest=spoken;VelaVoice.Request scoped=searchRequest;
        work(signal->scoped==null?host.search(q,p,signal):host.voiceSearch(scoped,p,signal),value->{
            if(searchView==null)return;
            if(!scope.equals(host.scope())){
                resultPage=0;
                searchView.error(resultPage);
                return;
            }
            List<Hit> raw=(List<Hit>)value;List<Hit> results=VelaVoice.ordered(q,scoped,raw);
            if(spoken!=null&&spoken.voice&&p==0&&VelaVoice.firstResult(activity)&&!results.isEmpty()){openSearchHit(results.get(0));return;}
            boolean hasMore=raw.size()>96||(raw instanceof Hits?((Hits)raw).more:raw.size()>=12);
            searchView.results(results,p,hasMore,returningToPreviousPage);
            searchView.partial(raw instanceof Hits&&((Hits)raw).partial);
        });
    }

    void voice(){if(!(activity instanceof Owner&&((Owner)activity).requestVoice()))status.setText(L10n.text("Voice search is not installed on this television. You can type or use your phone."));}
    void voiceResult(int result,Intent data){String spoken=VelaVoice.result(result,data);if(!spoken.isEmpty())voiceQuery(VelaVoice.parse(spoken));}
    void voiceQuery(VelaVoice.Request request){
        if(closed||request==null||request.query.isEmpty())return;
        hideSearchKeyboard();
        if(request.target==VelaVoice.DISCOVERY){spokenRequest=null;discoveryGenre=request.genre;discoveryMode=request.tonight?1:0;discoveryPage=0;if(page!=8)select(8);else render();focusNavigation();return;}
        query=request.query;resultPage=0;searchRequest=request;spokenRequest=request;if(page!=0)select(0);else render();focusNavigation();
    }
    void resumeSearch(){if(closed)return;if(switchPlans!=null){refreshSwitches();return;}if(discovery!=null)discovery.resume();else if(page==0&&!query.isEmpty())search(false,true);}
    private void backups(){
        File localCopy=local();
        caption.setText(t("Keep your layout, favourites and preferences. Accounts, URLs, tokens and passwords are excluded.","Guarda tu aspecto, favoritos y preferencias. Se excluyen cuentas, URLs, tokens y contraseñas."));
        row(t("Save a backup on this TV","Guardar una copia en esta TV"),t("Active profile only","Solo el perfil activo"),()->work(signal->{saveLocal(signal);return null;},v->{
            refreshBackupOptions();
            status.setText(t("Backup saved.","Copia guardada."));
        }));
        row(t("Export to a file or USB","Exportar a un archivo o USB"),"JSON · Vela",()->document(EXPORT));
        row(t("Import from a file","Importar desde un archivo"),t("Review before restoring","Revisar antes de restaurar"),()->document(IMPORT));
        if(localCopy.isFile())row(L10n.text("Restore this TV's backup"),backupDate(localCopy.lastModified()),()->work(signal->{try(InputStream in=new FileInputStream(local())){return VelaWorkspace.read(in);}},v->preview((JSONObject)v,"Restore this TV's backup")));
        if(VelaWorkspace.canUndo(activity))row(t("Undo last restore or reading change","Deshacer la última restauración o cambio de lectura"),"",()->mutate(signal->{VelaWorkspace.undo(activity);return null;},v->{changed=true;refreshReadingChrome();refreshBackupOptions();status.setText(t("Previous settings recovered.","Ajustes anteriores recuperados."));}));
        note(t("Between Full and Lite, only common reading, remote and input settings are restored. Input identities must match the destination TV.","Entre completa y Lite se restauran solo los ajustes comunes de lectura, mando y entradas. Las entradas deben coincidir con las de la TV de destino. La antena se recupera por identidad DVB o nombre único; no se adivinan coincidencias."));
    }
    private String backupDate(long timestamp){
        if(timestamp<=0)return "";
        String skeleton=android.text.format.DateFormat.is24HourFormat(activity)?"yMMMdHm":"yMMMdhm";
        String pattern=android.text.format.DateFormat.getBestDateTimePattern(L10n.locale(),skeleton);
        String date=new SimpleDateFormat(pattern,L10n.locale()).format(new Date(timestamp));
        return String.format(L10n.locale(),L10n.text("Saved %s"),date);
    }
    private String rowTitle(View view){
        return ((TextView)view).getText().toString().split("\n",2)[0];
    }
    private void refreshBackupOptions(){
        View current=activity.getCurrentFocus();
        String selected=controls.contains(current)?rowTitle(current):null;
        render();
        if(selected!=null)focusBackupRow(selected);
    }
    private void focusBackupRow(String title){
        for(View control:controls)if(title.equals(rowTitle(control))){control.requestFocus();return;}
        first();
    }
    private File local(){return new File(activity.getFilesDir(),"vela-settings-"+VelaWorkspace.active(activity)+".json");}
    private JSONObject backup(CancellationSignal signal)throws Exception{synchronized(VelaWorkspace.class){signal.throwIfCanceled();host.prepareBackup();signal.throwIfCanceled();return VelaWorkspace.snapshot(activity);}}
    private void saveLocal(CancellationSignal signal)throws Exception{
        String profile=VelaWorkspace.active(activity);File destination=local(),temp=File.createTempFile("vela-backup-",".part",activity.getFilesDir());
        try{JSONObject copy=backup(signal);try(FileOutputStream out=new FileOutputStream(temp)){VelaWorkspace.write(copy,out);out.getFD().sync();}synchronized(VelaWorkspace.class){signal.throwIfCanceled();if(!profile.equals(VelaWorkspace.active(activity)))throw new InterruptedIOException();if(!temp.renameTo(destination))throw new IOException("Could not save backup");}}finally{temp.delete();}
    }
    private void document(int request){VelaWorkspace.registry(activity).edit().putString("document-profile-"+request,VelaWorkspace.active(activity)).commit();Intent intent=new Intent(request==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");if(request==EXPORT)intent.putExtra(Intent.EXTRA_TITLE,"Vela-ajustes.json");try{activity.startActivityForResult(intent,request);}catch(ActivityNotFoundException unavailable){status.setText(t("This TV has no document picker. You can still keep a local backup; a compatible file manager is required for USB import/export.","Esta TV no tiene selector de documentos. Puedes guardar una copia local; para importar o exportar por USB necesitas un gestor de archivos compatible."));}}
    boolean result(int request,int result,Intent data){if(request!=EXPORT&&request!=IMPORT)return false;String expected=VelaWorkspace.registry(activity).getString("document-profile-"+request,VelaWorkspace.active(activity));VelaWorkspace.registry(activity).edit().remove("document-profile-"+request).commit();if(result!=Activity.RESULT_OK||data==null||data.getData()==null)return true;if(!expected.equals(VelaWorkspace.active(activity))){status.setText(t("The profile changed. Choose the file again in this profile.","El perfil ha cambiado. Elige de nuevo el archivo desde este perfil."));return true;}android.net.Uri uri=data.getData();if(!"content".equals(uri.getScheme())){status.setText(t("Choose a document from the file picker.","Elige un documento desde el selector de archivos."));return true;}work(signal->{if(request==EXPORT){
            // Opening an existing document in truncate mode immediately discards its contents.
            byte[] bytes=VelaWorkspace.serialized(backup(signal));
            signal.throwIfCanceled();
            try(OutputStream out=activity.getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException();
                out.write(bytes);
            }
            return null;
        }try(InputStream in=activity.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();return VelaWorkspace.read(in);}},v->{if(request==IMPORT)preview((JSONObject)v,"Import from a file");else status.setText(t("Backup exported without account credentials.","Copia exportada sin credenciales de cuentas."));});return true;}
    private void preview(JSONObject backup,String origin){
        clear();pending=backup;restoreOrigin=origin;
        heading.setText(L10n.text("Restore settings"));
        caption.setText(VelaWorkspace.description(backup));
        String date=backupDate(backup.optLong("created",0));
        if(!date.isEmpty())note(date);
        String name=VelaWorkspace.profiles(activity).get(VelaWorkspace.active(activity));
        note(String.format(L10n.locale(),L10n.text("Destination profile: %s"),name));
        row(L10n.text("Restore in this profile"),L10n.text("A recovery copy will be saved first"),()->{
            JSONObject selected=pending;
            mutate(signal->{VelaWorkspace.apply(activity,selected,true);return null;},v->{
                changed=true;refreshReadingChrome();returnFromRestore();
                status.setText(L10n.text("Settings restored. Close this panel to apply them."));
            });
        });
        row(L10n.text("Cancel"),"",this::returnFromRestore);
        if(!isAttachedToWindow() || hasFocus())controls.get(controls.size()-1).requestFocus();
    }
    private void returnFromRestore(){
        String origin=restoreOrigin;
        pending=null;restoreOrigin=null;render();
        if(!isAttachedToWindow() || hasFocus())focusBackupRow(L10n.text(origin));
    }
    private void reading(){
        caption.setText(L10n.text("Readable from your sofa, with space for every control."));
        int size=VelaReading.choice(activity,"text",2),density=VelaReading.choice(activity,"density",2),margin=VelaReading.choice(activity,"margin",3);
        row(L10n.text("Text size"),new String[]{"100 %","115 %","130 %"}[size],()->changeReading(()->VelaReading.cycle(activity,"text",3)));
        String[] densities={L10n.text("Compact guide"),L10n.text("Comfortable"),L10n.text("Spacious")};
        row(L10n.text("Guide density"),densities[density]+" · "+VelaReading.rows(activity)+L10n.text(" rows"),()->changeReading(()->VelaReading.cycle(activity,"density",3)));
        row(L10n.text("Screen margins"),new String[]{"0 %","1,5 %","3 %","4,5 %"}[margin],()->changeReading(()->VelaReading.cycle(activity,"margin",4)));
        SharedPreferences prefs=VelaReading.prefs(activity);
        row(L10n.text("Higher text contrast"),L10n.text(prefs.getBoolean("contrast",false)?"On":"Off"),
                ()->changeReading(()->prefs.edit().putBoolean("contrast",!prefs.getBoolean("contrast",false)).commit()));
        int accent=VelaReading.accent(activity);
        SettingsSample.reading((TextView)controls.get(0),0,size,accent);
        SettingsSample.reading((TextView)controls.get(1),1,VelaReading.rows(activity),accent);
        SettingsSample.reading((TextView)controls.get(2),2,margin,accent);
        SettingsSample.reading((TextView)controls.get(3),3,prefs.getBoolean("contrast",false)?1:0,accent);
        note(L10n.text("Larger text reduces guide rows when necessary. Margins are applied to Vela's controls; your TV's picture settings remain available in System."));
    }
    private void changeReading(Runnable change){
        mutate(signal->{VelaWorkspace.saveUndo(activity);change.run();return null;},v->{
            changed=true;
            int at=controls.indexOf(activity.getCurrentFocus());
            refreshReadingChrome();render();
            if(at>=0 && at<controls.size())controls.get(at).requestFocus();
        });
    }
    private void sizeCategory(TextView row,float scale){
        row.setPadding(20,0,14,0);row.setMaxLines(2);row.setEllipsize(TextUtils.TruncateAt.END);
        row.setAutoSizeTextTypeUniformWithConfiguration(21,Math.round(23*scale),1,TypedValue.COMPLEX_UNIT_PX);
    }
    private void refreshReadingChrome(){
        float scale=VelaReading.scale(activity);
        profileName.setTextSize(TypedValue.COMPLEX_UNIT_PX,30*scale);
        profileCaption.setTextSize(TypedValue.COMPLEX_UNIT_PX,21*scale);
        profileCaption.setTextColor(VelaTheme.cue(VelaReading.accent(activity)));
        exitButton.setTextSize(TypedValue.COMPLEX_UNIT_PX,24*scale);
        for(TextView label:labels)sizeCategory(label,scale);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_PX,44*scale);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_PX,23*scale);
        caption.setTextColor(readingColor(VelaTheme.SECONDARY));
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX,20*scale);
        status.setTextColor(readingColor(VelaTheme.SECONDARY));
        skin();requestLayout();host.readingChanged();
    }
    private void shows(){row(L10n.text("Watch later"),VelaEdition.lite(activity)?L10n.text("Your saved broadcasts"):L10n.text("Your saved films, episodes and broadcasts"),this::watchlist);
        row(L10n.text("Scheduled channel switches"),"",this::openSwitches);
        caption.setText(t("Follow a programme and find its next broadcasts in the available guide.","Sigue un programa y encuentra sus próximas emisiones en la guía disponible."));input=field(t("Programme name","Nombre del programa"));row(t("Follow this programme","Seguir este programa"),t("Up to 32 programmes per profile","Hasta 32 programas por perfil"),()->{String title=input.getText().toString().trim();if(title.isEmpty())return;if(!VelaShows.follows(activity,title))VelaShows.toggle(activity,title);changed=true;render();});row(t("Programme alerts","Avisos de programas"),VelaShows.enabled(activity)?VelaShows.permitted(activity)?t("On","Activados"):t("Permission needed","Permiso pendiente"):t("Off","Desactivados"),()->{boolean enabled=!VelaShows.enabled(activity);VelaShows.enabled(activity,enabled);changed=true;if(enabled&&Build.VERSION.SDK_INT>=33&&activity.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)activity.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},NOTIFICATIONS);render();});if(VelaShows.enabled(activity)&&!VelaShows.permitted(activity))row(t("Allow programme alerts in Android","Permitir avisos en Android"),"›",()->{try{activity.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,activity.getPackageName()));}catch(ActivityNotFoundException unavailable){status.setText(t("Open notification settings on your TV.","Abre los ajustes de notificaciones de la TV."));}});row(t("Refresh upcoming broadcasts","Actualizar próximas emisiones"),"",()->refreshShows(true));for(String rule:VelaShows.rules(activity))row(rule,t("OK · Stop following","OK · Dejar de seguir"),()->{VelaShows.toggle(activity,rule);changed=true;render();});for(VelaShows.Airing p:VelaShows.cached(activity))row(p.title,when(p),()->airing(p));note(t("Alerts use the cached guide and an approximate system alarm. Sleep, notification permissions and EPG availability can affect delivery. Open the guide to refresh schedules.","Los avisos usan la guía guardada y una alarma aproximada del sistema. El reposo, los permisos de notificación y la disponibilidad del EPG pueden afectar a su entrega. Abre la guía para renovar los horarios."));if(!VelaShows.rules(activity).isEmpty())refreshShows(false);}
    private void openSwitches(){
        clear();
        switchProfile=VelaWorkspace.active(activity);
        switchPlans=VelaWorkspace.prefs(activity,VelaAutoTune.NAMESPACE);
        switchPlans.registerOnSharedPreferenceChangeListener(switchesChanged);
        VelaWorkspace.registry(activity).registerOnSharedPreferenceChangeListener(switchesChanged);
        heading.setText(L10n.text("Scheduled channel switches"));
        caption.setText(L10n.text("Keep Vela on screen for automatic switching."));
        drawSwitches(0,null);
    }
    private void stopSwitches(){
        if(switchPlans==null)return;
        switchPlans.unregisterOnSharedPreferenceChangeListener(switchesChanged);
        VelaWorkspace.registry(activity).unregisterOnSharedPreferenceChangeListener(switchesChanged);
        main.removeCallbacks(updateSwitches);
        switchPlans=null;
    }
    private void refreshSwitches(){refreshSwitches(false);}
    private void refreshSwitches(boolean cancelled){
        if(switchPlans==null)return;
        if(!switchProfile.equals(VelaWorkspace.active(activity))){changed=true;close();return;}
        View focus=activity.getCurrentFocus();
        VelaAutoTune.Plan selected=focus!=null&&focus.getTag() instanceof VelaAutoTune.Plan?(VelaAutoTune.Plan)focus.getTag():null;
        int index=controls.indexOf(focus);
        if(selected==null&&index>=0)index=Integer.MAX_VALUE; // Back stays last as the list changes.
        drawSwitches(index,cancelled?null:selected);
    }
    private static int switchFocus(List<VelaAutoTune.Plan> plans,VelaAutoTune.Plan selected){
        int sameEnd=-1,endMatches=0,sameStart=-1;
        for(int i=0;i<plans.size();i++){
            VelaAutoTune.Plan plan=plans.get(i);
            if(plan.sameChoice(selected))return i;
            if(!plan.scope.equals(selected.scope)||!plan.key.equals(selected.key)
                    ||!plan.title.equals(selected.title)||!plan.titleHash.equals(selected.titleHash))continue;
            if(plan.end==selected.end){sameEnd=i;endMatches++;}
            if(plan.start==selected.start)sameStart=i;
        }
        if(endMatches==1)return sameEnd;
        if(endMatches==0&&sameStart>=0)return sameStart;
        // If the old row disappeared or two airings fit, Back is the safe remote target.
        return plans.size();
    }
    private void drawSwitches(int focusIndex,VelaAutoTune.Plan selected){
        if(options.hasFocus())categories[page].requestFocus();
        options.removeAllViews();
        controls.clear();
        String profile=switchProfile;
        long now=System.currentTimeMillis()/1000;
        SimpleDateFormat date=new SimpleDateFormat("EEE d · HH:mm",Ui.locale());
        List<VelaAutoTune.Plan> plans=VelaAutoTune.plans(activity);
        plans.removeIf(plan->plan.start<=now);
        if(selected!=null)focusIndex=switchFocus(plans,selected);
        for(VelaAutoTune.Plan plan:plans){
            String detail=plan.channel+" · "+date.format(new Date(plan.start*1000))+" · "+L10n.text("Cancel switch");
            row(plan.title,detail,()->{
                try{
                    boolean removed=VelaAutoTune.cancel(activity,profile,plan);
                    main.removeCallbacks(updateSwitches);
                    refreshSwitches(removed);
                    if(removed)status.setText(L10n.text("Automatic switch cancelled"));
                }catch(IOException failed){status.setText(L10n.text("Could not cancel this switch."));}
            });
            controls.get(controls.size()-1).setTag(plan);
        }
        if(controls.isEmpty())note(L10n.text("No pending channel switches."));
        row(L10n.text("Back"),"",this::backFromSwitches);
        if(focusIndex>=0)controls.get(Math.min(focusIndex,controls.size()-1)).requestFocus();
    }
    private void backFromSwitches(){render();first(true);}
    private String when(VelaShows.Airing p){return new SimpleDateFormat("EEE d · HH:mm",Ui.locale()).format(new Date(p.start*1000))+" · "+p.channel;}
    private void airing(VelaShows.Airing p){airing(p,null,0);}
    private void airing(VelaShows.Airing p,Runnable returnToList,int focus){
        if(page==8&&discovery!=null){discovery.show(p);return;}
        boolean saved=returnToList!=null;
        clear();detailBack=returnToList;heading.setText(p.title);caption.setText(when(p));programmeHeader(p);
        String airingId=VelaWatchlist.airingId(p);
        row(VelaWatchlist.contains(activity,airingId)?L10n.text("Remove from Watch later"):L10n.text("Save for later"),
                L10n.text("Saves this broadcast, not a recording"),()->{
            try{
                boolean wasSaved=VelaWatchlist.contains(activity,airingId);
                VelaWatchlist.toggle(activity,VelaWatchlist.airing(p));
                airing(p,returnToList,0);
                status.setText(L10n.text(wasSaved?"Removed from Watch later":"Watch later updated"));
            }
            catch(Exception bad){status.setText(L10n.text("Could not save this item."));}
        });
        boolean identified=!p.source.isEmpty()&&!p.channelKey.isEmpty();
        if(!saved||identified)row(L10n.text("Open channel"),p.channel,()->work(signal->{
            if(identified)return host.resolve(VelaWatchlist.airing(p),signal);
            for(Hit hit:host.search(p.channel,0,signal))
                if(hit.value instanceof LiveTvData.Channel&&TvChannelNames.match(hit.title).equals(TvChannelNames.match(p.channel)))return hit;
            return null;
        },value->{
            if(value==null||identified&&!p.source.equals(host.broadcastSource())){
                status.setText(L10n.text(identified?"This channel is no longer available.":"Open Television to refresh the available channels."));
                return;
            }
            close();host.activate((Hit)value);
        }));
        row(VelaShows.follows(activity,p.title)?t("Stop following","Dejar de seguir"):t("Follow programme","Seguir programa"),
                t("Match future broadcasts by title","Encontrar próximas emisiones por título"),()->{
                    int selected=controls.indexOf(activity.getCurrentFocus());
                    VelaShows.toggle(activity,p.title);changed=true;
                    if(saved)airing(p,returnToList,selected);else render();
                });
        row(L10n.text("Back"),"",saved?returnToList:this::render);
        if(focus>=0)focusProgrammeRow(focus);
        if(saved&&!identified||identified&&!p.source.equals(host.broadcastSource()))return;
        if((p.description.isEmpty()||p.image.isEmpty())&&!airingId.equals(detailLookup)){
            detailLookup=airingId;
            work(signal->host.airings(p.title,0,signal),value->{
                for(VelaShows.Airing more:(List<VelaShows.Airing>)value){
                    if(airingId.equals(VelaWatchlist.airingId(more))
                            &&(!more.description.isEmpty()&&p.description.isEmpty()||!more.image.isEmpty()&&p.image.isEmpty())){
                        airing(new VelaShows.Airing(p.title,p.channel,p.start,p.end,p.eventId,
                                more.description.isEmpty()?p.description:more.description,more.image.isEmpty()?p.image:more.image,
                                p.logo.isEmpty()?more.logo:p.logo,p.source,p.channelKey),returnToList,controls.indexOf(activity.getCurrentFocus()));
                        break;
                    }
                }
            });
        }
    }
    private void refreshShows(boolean feedback){if(feedback)status.setText(t("Reading the cached programme guide…","Leyendo la programación guardada…"));work(signal->VelaProgrammeRefresh.matching(VelaShows.rules(activity),host,signal),v->{VelaShows.replace(activity,(List<VelaShows.Airing>)v);if(feedback){clear();heading.setText(t("Upcoming broadcasts","Próximas emisiones"));caption.setText(t("From the guide currently stored on this TV.","De la guía guardada actualmente en esta TV."));for(VelaShows.Airing p:VelaShows.cached(activity))row(p.title,when(p),()->airing(p));row(t("Back","Volver"),"",this::render);status.setText(VelaShows.cached(activity).isEmpty()?t("No matching future broadcasts yet.","Aún no hay próximas emisiones coincidentes."):t("Upcoming broadcasts updated.","Próximas emisiones actualizadas."));first();}});}

    private void watchlist(){watchlist(null,0);}
    private void watchlist(String selectedId,int fallback){
        Runnable back=()->{render();focusProgrammeRow(0);};
        clear();detailBack=back;
        heading.setText(L10n.text("Watch later"));
        caption.setText(L10n.text("Saved on this profile. Broadcasts are references, not recordings."));
        List<JSONObject> items=VelaWatchlist.read(activity);
        if(!items.isEmpty())caption.setText(L10n.text("Hold OK to remove a saved item from this profile."));
        int selected=fallback;
        for(int i=0;i<items.size();i++){
            int position=i;
            JSONObject item=items.get(i);
            String id=item.optString("id");
            if(id.equals(selectedId))selected=i;
            boolean broadcast=item.optString("kind").equals("tv");
            String detail=broadcast?when(VelaWatchlist.asAiring(item)):item.optString("provider");
            String episode=item.optString("episode");
            if(!episode.isEmpty()&&!broadcast)detail=episode+" · "+detail;
            row(item.optString("title"),detail,()->{
                if(broadcast){airing(VelaWatchlist.asAiring(item),()->watchlist(id,position),0);return;}
                work(signal->host.resolve(item,signal),value->{
                    if(value==null){status.setText(L10n.text("This item is unavailable in the current account."));return;}
                    close();
                    host.activate((Hit)value);
                });
            });
            controls.get(controls.size()-1).setOnLongClickListener(v->{
                try{
                    VelaWatchlist.toggle(activity,item);
                    watchlist(null,position);
                    status.setText(L10n.text("Removed from Watch later"));
                }
                catch(Exception bad){status.setText(L10n.text("Could not save this item."));}
                return true;
            });
        }
        if(items.isEmpty())note(VelaEdition.lite(activity)?L10n.text("Save a broadcast from its programme details."):L10n.text("Hold OK on a library item, or save a broadcast from its programme details."));
        row(L10n.text("Back"),"",back);
        focusProgrammeRow(items.isEmpty()?0:Math.min(selected,items.size()-1));
    }
    private void focusProgrammeRow(int index){
        if(!controls.isEmpty()&&(!isAttachedToWindow()||hasFocus()))
            controls.get(Math.min(index,controls.size()-1)).requestFocus();
    }
    private static final class ProfileBadge extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final String initial;
        private final int fill;
        ProfileBadge(String name,int color){
            fill=color;
            initial=TextUtils.isEmpty(name)?"V":new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
            paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTypeface(Ui.displaySemibold);
            setBounds(0,0,50,50);
        }
        @Override public void draw(android.graphics.Canvas canvas){
            android.graphics.Rect bounds=getBounds();
            float radius=Math.min(bounds.width(),bounds.height())*.5f;
            paint.setColor(fill);canvas.drawCircle(bounds.exactCenterX(),bounds.exactCenterY(),radius,paint);
            paint.setColor(VelaTheme.INK);paint.setTextSize(radius*.98f);
            float baseline=bounds.exactCenterY()-(paint.ascent()+paint.descent())*.5f;
            canvas.drawText(initial,bounds.exactCenterX(),baseline,paint);
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(android.graphics.ColorFilter filter){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    private void profiles(){
        if(VelaSessions.blocked(activity)){unlockPage();return;}
        String active=VelaWorkspace.active(activity);
        Map<String,String> profiles=VelaWorkspace.profiles(activity);
        caption.setText(L10n.text("Each profile has its own preferences and library accounts. New profiles start without linked accounts."));
        for(Map.Entry<String,String> entry:profiles.entrySet()){
            String id=entry.getKey(),name=entry.getValue();
            boolean current=active.equals(id);
            TextView profile=row(name+(current?"  ✓":""),"",()->{
                try{
                    if(VelaSessions.configured(activity)&&id.equals(VelaSessions.prefs(activity).getString("guest",""))){
                        VelaSessions.enterGuest(activity);
                    }else{
                        VelaWorkspace.select(activity,id);
                    }
                    changed=true;close();
                }catch(IOException failure){status.setText(L10n.text("Could not change profile."));}
            });
            profile.setTag(id);
            int accent=VelaReading.accent(activity);
            profile.setCompoundDrawables(new ProfileBadge(name,current?VelaTheme.cue(accent):VelaTheme.MUTED),null,null,null);
            profile.setCompoundDrawablePadding(20);
            profile.setTypeface(Ui.displaySemibold);
            profile.setMinHeight((int)(94*VelaReading.scale(activity)));
            if(current){
                profile.setBackground(VelaTheme.category(accent));profile.setActivated(true);
                profile.setSelected(true);
                profile.setContentDescription(name+", "+L10n.text("Active profile"));
            }
        }
        boolean protectedSettings=VelaSessions.configured(activity);
        row(L10n.text(protectedSettings?"Change settings PIN":"Protect settings with a PIN"),
                L10n.text("Local Vela settings only"),this::pinPage).setTag("profile-pin");
        if(protectedSettings){
            row(L10n.text("Remove settings PIN"),L10n.text("Local Vela settings only"),this::confirmRemovePin).setTag("remove-pin");
            row(L10n.text("Lock settings now"),"",()->{VelaSessions.lock();render();});
            row(L10n.text("Enter guest mode"),L10n.text("Separate preferences and no personal library accounts"),()->{
                try{VelaSessions.enterGuest(activity);changed=true;close();}
                catch(Exception bad){status.setText(L10n.text("Unlock settings and leave a free profile slot first."));}
            });
        }
        if(profiles.size()<VelaWorkspace.MAX_PROFILES){
            input=field(L10n.text("New profile name"));
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
            row(L10n.text("Create profile"),"",()->{
                try{
                    String id=VelaWorkspace.create(activity,input.getText().toString());
                    changed=true;backToProfiles(id);
                    status.setText(L10n.text("Profile created. Select it to switch."));
                }catch(IOException bad){status.setText(bad.getMessage());input.requestFocus();}
            });
        }
        if(!active.equals(VelaWorkspace.DEFAULT)){
            row(L10n.text("Delete this profile"),L10n.text("Local Vela preferences only"),()->confirmDeleteProfile(active,profiles.get(active))).setTag("delete-profile");
        }
    }
    private void backToProfiles(String tag){
        render();
        View target=options.findViewWithTag(tag);
        if(target!=null && (!isAttachedToWindow() || hasFocus()))target.requestFocus();
    }
    private void confirmDeleteProfile(String id,String name){
        clear();detailBack=()->backToProfiles("delete-profile");
        heading.setText(L10n.text("Delete this profile"));
        caption.setText(L10n.text("Delete this profile and its local library authorizations?"));
        row(L10n.text("Delete profile"),name,()->{
            try{VelaWorkspace.delete(activity,id);changed=true;close();}
            catch(IOException bad){status.setText(L10n.text("Could not delete profile."));}
        });
        row(L10n.text("Cancel"),"",detailBack).requestFocus();
    }
    private void confirmRemovePin(){
        clear();detailBack=()->backToProfiles("remove-pin");
        heading.setText(L10n.text("Settings PIN"));
        caption.setText(L10n.text("Vela settings on this TV will open without a PIN."));
        row(L10n.text("Remove settings PIN"),"",()->{VelaSessions.removePin(activity);backToProfiles("profile-pin");});
        row(L10n.text("Cancel"),"",detailBack).requestFocus();
    }
    private EditText pinField(){EditText v=field(L10n.text("PIN · 4 to 8 digits"));v.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);v.setTypeface(Ui.medium);v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});v.setSaveEnabled(false);v.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);return v;}
    private void unlockPage(){clear();pinEntry=true;heading.setText(VelaSessions.guest(activity)?L10n.text("Guest mode"):L10n.text("Protected settings"));caption.setText(L10n.text("Enter your Vela PIN. This does not change Android parental controls."));input=pinField();row(L10n.text("Unlock"),"",()->{String pin=input.getText().toString();input.setText("");work(signal->VelaSessions.unlock(activity,pin),value->{if(!(Boolean)value){status.setText(L10n.text("Incorrect PIN. After five attempts, wait 30 seconds."));return;}if(VelaSessions.guest(activity)){try{VelaSessions.exitGuest(activity);changed=true;close();}catch(Exception bad){status.setText(L10n.text("Could not change profile."));}}else render();});});first();}
    private void pinPage(){
        clear();detailBack=()->backToProfiles("profile-pin");
        heading.setText(L10n.text("Settings PIN"));
        caption.setText(L10n.text("Choose 4 to 8 digits. Keep it safe; it is not included in backups."));
        EditText one=pinField(),two=pinField();
        two.setHint(L10n.text("Repeat PIN"));
        row(L10n.text("Save PIN"),"",()->{
            String pin=one.getText().toString();
            if(!pin.matches("[0-9]{4,8}")){
                two.setText("");one.requestFocus();
                status.setText(L10n.text("Enter a PIN with 4 to 8 digits."));return;
            }
            if(!pin.contentEquals(two.getText())){
                two.setText("");two.requestFocus();
                status.setText(L10n.text("The PINs differ. Enter the second PIN again."));return;
            }
            one.setText("");two.setText("");
            work(signal->{VelaSessions.setPin(activity,pin);return null;},v->{
                backToProfiles("profile-pin");
                status.setText(L10n.text("PIN saved."));
            });
        });
        row(L10n.text("Cancel"),"",detailBack);
        first();
    }
    private void diagnostics(){
        caption.setText(L10n.text("Check this television and its remote, without exposing account data."));
        row(L10n.text("Performance lab"),L10n.text("Temporary measurements and a local comparison"),this::performance);
        row(L10n.text("Compatibility assistant"),L10n.text("HDMI, antenna, Home and permissions"),()->compatibility(null));
        row(L10n.text("Test remote buttons"),L10n.text("Back · Finish test"),()->{
            testing=true;capture="";status.setText(L10n.text("Press a button. Back ends the test."));
        });
        row(L10n.text("Remote shortcuts"),L10n.text("Teach Vela a button and choose its short and long press actions"),()->{remoteShortcuts();first();});
        row(L10n.text("Refresh programme guide"),L10n.text("Keep accounts and channel organisation"),()->{
            host.repair();status.setText(L10n.text("Refresh requested. Open Television to download the guide."));
        });
        row(L10n.text("Show device report"),L10n.text("Local · No addresses, accounts or credentials"),
                ()->loadReport(()->backToDiagnostics("Show device report")));
    }
    private void backToDiagnostics(String origin){
        render();focusDiagnosticRow(origin);
    }
    private void focusDiagnosticRow(String key){
        if(isAttachedToWindow()&&!hasFocus())return;
        if(key!=null){
            String title=L10n.text(key);
            for(View control:controls)if(title.equals(rowTitle(control))){control.requestFocus();return;}
        }
        first();
    }
    private void compatibility(String focus){
        clear();detailBack=()->backToDiagnostics("Compatibility assistant");
        heading.setText(L10n.text("Compatibility assistant"));
        caption.setText(L10n.text("Check one area at a time. Hardware controls remain with your television."));
        List<TvInputs.Entry> ports=TvInputs.all(activity);
        int connected=0;
        for(TvInputs.Entry e:ports)if(e.state==TvInputs.CONNECTED)connected++;
        row(L10n.text("HDMI connections"),ports.isEmpty()?L10n.text("No HDMI inputs reported by this TV."):VelaToolsData.connectedInputs(connected),this::compatibilityHdmi);
        row(L10n.text("Antenna and guide"),L10n.text("Tuning, listings permission and EPG matching"),this::compatibilityAntenna);
        row(L10n.text("Default Home"),L10n.text("Choose Vela in Android’s Home settings"),()->systemSettings(android.provider.Settings.ACTION_HOME_SETTINGS));
        row(L10n.text("Installation permission"),L10n.text("Allow updates from Vela"),()->systemSettings(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES));
        row(L10n.text("Run device checks"),L10n.text("No accounts or network addresses are shown"),()->loadReport(()->compatibility("Run device checks")));
        row(L10n.text("Back"),"",detailBack);
        focusDiagnosticRow(focus);
    }
    private void compatibilityHdmi(){
        clear();detailBack=()->compatibility("HDMI connections");
        heading.setText(L10n.text("HDMI connections"));
        List<TvInputs.Entry> ports=TvInputs.all(activity),visible=TvInputs.visible(activity,ports);
        if(ports.isEmpty()){
            caption.setText(L10n.text("No HDMI inputs reported by this TV."));
            note(L10n.text("Try the Input or Source button on your TV remote."));
        }else if(visible.isEmpty()){
            caption.setText(L10n.text("All HDMI inputs are hidden"));
            note(L10n.text("Choose which ports to show for this profile."));
            row(L10n.text("Manage HDMI inputs"),"",()->VelaHdmiPorts.manage(activity,TvInputs.all(activity),()->{changed=true;compatibilityHdmi();}));
        }else{
            caption.setText(L10n.text("Check the cable and the source device. Enable HDMI-CEC in the television and source settings for power and remote control."));
            for(TvInputs.Entry e:visible)row(e.title,e.port+" · "+TvInputs.status(e.state),()->{
                close();host.activate(new Hit("HDMI",e.title,e.port,e));
            });
        }
        row(L10n.text("Back"),"",detailBack);first();
    }
    private void compatibilityAntenna(){
        clear();detailBack=()->compatibility("Antenna and guide");
        heading.setText(L10n.text("Antenna and guide"));
        caption.setText(L10n.text("Tuning, listings permission and EPG matching"));
        note(L10n.text("Connect an antenna cable and tune channels in the original TV app. Refresh Vela afterwards. If names or times differ, correct the guide from the channel’s menu."));
        row(L10n.text("Correct programme guide"),"",()->select(9));
        row(L10n.text("Open television settings"),"",()->systemSettings(android.provider.Settings.ACTION_SETTINGS));
        row(L10n.text("Back"),"",detailBack);first();
    }
    private void loadReport(Runnable back){
        status.setText(L10n.text("Checking…"));
        work(host::diagnosis,v->showReport((VelaToolsData.Report)v,back,"System and memory","System and memory"));
    }
    private void showReport(VelaToolsData.Report report,Runnable back,String expanded,String focus){
        clear();detailBack=back;
        heading.setText(L10n.text("Device report"));caption.setText(report.identity);
        TextView selected=null;
        for(Map.Entry<String,String> section:report.sections.entrySet()){
            String key=section.getKey(),value=section.getValue();
            boolean open=key.equals(expanded);
            String summary=open?value:value.split("\n",2)[0];
            TextView control=row((open?"▾  ":"›  ")+L10n.text(key),summary,
                    ()->showReport(report,back,open?null:key,key));
            control.setContentDescription(L10n.text(key)+", "+L10n.text(open?"Expanded":"Collapsed")+", "+summary);
            if(key.equals(focus))selected=control;
        }
        note(L10n.text("Firmware controls signal, HDMI-CEC and native tuning. This report does not test physical picture or sound."));
        row(L10n.text("Back"),"",back);
        if(selected!=null&&(!isAttachedToWindow()||hasFocus()))selected.requestFocus();
    }
    private void systemSettings(String action){try{Intent i=new Intent(action);if(action.equals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))i.setData(android.net.Uri.parse("package:"+activity.getPackageName()));activity.startActivity(i);}catch(ActivityNotFoundException|SecurityException unavailable){status.setText(L10n.text("This firmware does not expose that settings page. Open the TV’s own settings."));}}
    private static String remoteBinding(int key,int scan){return key+":"+scan;}
    private void remoteShortcuts(){remoteShortcuts(null);}
    private void remoteShortcuts(String focus){
        clear();remoteLevel=1;heading.setText(L10n.text("Remote shortcuts"));
        caption.setText(L10n.text("Remote and keyboard shortcuts work while Vela is on screen."));
        row(L10n.text("Add a button"),L10n.text("Press a remote or keyboard button to identify it"),this::remoteCapture);
        List<VelaRemote.Binding> bindings=VelaRemote.read(activity);
        Set<String> seen=new HashSet<>();
        for(VelaRemote.Binding binding:bindings){
            String id=remoteBinding(binding.key,binding.scan);
            if(seen.add(id))row(VelaRemote.button(binding.key,binding.scan),VelaRemote.summary(activity,binding.key,binding.scan),()->{
                remoteKey=binding.key;remoteScan=binding.scan;remoteButton();
            }).setTag(id);
        }
        if(seen.isEmpty())note(L10n.text("Your shortcuts will appear here."));
        else row(L10n.text("Reset shortcuts"),L10n.text("Restore all buttons to their original actions"),this::confirmRemoteReset).setTag("reset-shortcuts");
        row(L10n.text("Back"),"",()->backToDiagnostics("Remote shortcuts"));
        focusRemoteRow(focus);
    }
    private void confirmRemoteReset(){
        clear();remoteLevel=2;detailBack=()->remoteShortcuts("reset-shortcuts");
        heading.setText(L10n.text("Reset shortcuts"));
        caption.setText(L10n.text("Restore all buttons to their original actions"));
        row(L10n.text("Confirm reset"),"",()->{
            if(!VelaRemote.prefs(activity).edit().clear().commit()){
                status.setText(L10n.text("Could not save the change."));return;
            }
            changed=true;remoteShortcuts();
        });
        row(L10n.text("Cancel"),"",detailBack).requestFocus();
    }
    private void remoteCapture(){
        clear();remoteLevel=5;detailBack=this::remoteShortcuts;
        heading.setText(L10n.text("Press a button"));
        caption.setText(L10n.text("Use the button you want to customise. Back cancels. Navigation, volume and power keep their normal functions."));
        note(L10n.text("Some brand and assistant buttons are intercepted by Android and may not reach Vela."));
        row(L10n.text("Cancel"),"",detailBack);
        testing=true;capture="binding";main.postDelayed(remoteTimeout,15000);remoteFirst();
    }
    private void remoteButton(){remoteButton(null);}
    private void remoteButton(String focus){
        clear();remoteLevel=2;detailBack=()->remoteShortcuts(remoteBinding(remoteKey,remoteScan));
        heading.setText(VelaRemote.button(remoteKey,remoteScan));
        caption.setText(L10n.text("Choose what this button does. The setting also applies to other remotes that send the same button code."));
        List<VelaRemote.Binding> list=VelaRemote.read(activity);
        for(int i=0;i<2;i++){
            final int gesture=i;
            VelaRemote.Binding binding=VelaRemote.find(list,remoteKey,remoteScan,i);
            row(VelaRemote.gesture(i),binding==null?L10n.text(i==0?"Original action":"Same as short press"):VelaRemote.label(activity,binding.action),()->{
                remoteGesture=gesture;remoteActions();
            }).setTag(i==0?"short":"long");
        }
        row(L10n.text("Remove this button"),L10n.text("Restore its original behaviour"),()->{
            VelaRemote.remove(activity,remoteKey,remoteScan);changed=true;remoteShortcuts("reset-shortcuts");
        });
        row(L10n.text("Back"),"",detailBack);
        focusRemoteRow(focus);
    }
    private void remoteActions(){remoteActions(null);}
    private void remoteActions(String focus){
        clear();remoteLevel=3;detailBack=()->remoteButton(remoteGesture==0?"short":"long");
        heading.setText(VelaRemote.gesture(remoteGesture));caption.setText(VelaRemote.button(remoteKey,remoteScan));
        VelaRemote.Binding binding=VelaRemote.find(VelaRemote.read(activity),remoteKey,remoteScan,remoteGesture);
        String action=binding==null?"":binding.action;
        remoteAction("",L10n.text(remoteGesture==0?"Original action":"Same as short press"),"",action.isEmpty());
        for(String choice:VelaRemote.ACTIONS)remoteAction(choice,VelaRemote.label(activity,choice),
                choice.equals("voice")?L10n.text("Search inside Vela, without replacing Google's button"):"",choice.equals(action));
        TextView apps=row(L10n.text("Open an app"),action.startsWith("app:")?"✓  "+VelaRemote.label(activity,action):L10n.text("Choose an installed application"),()->remoteApps(0));
        apps.setTag("open-app");apps.setSelected(action.startsWith("app:"));
        row(L10n.text("Back"),"",detailBack);
        focusRemoteRow(focus!=null?focus:action.startsWith("app:")?"open-app":"action:"+action);
    }
    private void remoteAction(String action,String title,String description,boolean selected){
        TextView control=row(title,selected?"✓  "+L10n.text("Current action"):description,()->remoteSave(action));
        control.setTag("action:"+action);control.setSelected(selected);
    }
    private void focusRemoteRow(String tag){
        if(closed||isAttachedToWindow()&&!hasFocus())return;
        View target=tag==null?null:options.findViewWithTag(tag);
        if(target!=null)target.requestFocus();else remoteFirst();
    }
    private void remoteSave(String action){
        try{
            VelaRemote.set(activity,remoteKey,remoteScan,remoteGesture,action);changed=true;
            remoteButton(remoteGesture==0?"short":"long");status.setText(L10n.text("Shortcut saved."));
        }catch(IllegalArgumentException|IllegalStateException full){
            status.setText(L10n.text("Up to 24 shortcut actions. Remove one before adding another."));
        }
    }
    private void remoteApps(int page){
        clear();remoteLevel=4;detailBack=()->remoteActions("open-app");heading.setText(L10n.text("Open an app"));caption.setText(VelaRemote.button(remoteKey,remoteScan)+" · "+VelaRemote.gesture(remoteGesture));row(L10n.text("Back"),"",detailBack);remoteFirst();
        work(signal->host.mobileState(page),v->{boolean focus=hasFocus()&&!categories[5].hasFocus();options.removeAllViews();controls.clear();JSONArray apps=((JSONObject)v).optJSONArray("apps");for(int i=0;apps!=null&&i<Math.min(12,apps.length());i++){JSONObject app=apps.optJSONObject(i);if(app==null)continue;String pkg=app.optString("pkg");if(!pkg.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+"))continue;appRow(pkg,app.optString("name"),()->remoteSave("app:"+pkg));}if(apps==null||apps.length()==0)note(L10n.text("No apps available"));if(page>0)row(L10n.text("‹ Previous"),"",()->remoteApps(page-1));if(apps!=null&&apps.length()==12)row(L10n.text("Next ›"),"",()->remoteApps(page+1));row(L10n.text("Back"),"",detailBack);if(focus)remoteFirst();});
    }
    private void remoteFirst(){if(!closed&&!controls.isEmpty())controls.get(0).requestFocus();}
    private void remoteBack(){backToDiagnostics("Remote shortcuts");}
    private void confirmRestoreResume(){
        clear();
        detailBack=()->{render();first();};
        heading.setText(L10n.text("Restore hidden titles"));
        caption.setText(L10n.text("Show available titles in Continue watching again for this profile?"));
        row(L10n.text("Restore hidden titles"),L10n.text("Continue watching"),()->{
            host.restoreResume();changed=true;render();first();
        });
        row(L10n.text("Cancel"),"",detailBack).requestFocus();
    }
    private void design(){row(L10n.text("Visual styles"),VelaStyle.name(VelaStyle.selected(activity)),this::styles);row(L10n.text("Home widgets"),L10n.text("Clock, weather and useful shortcuts"),this::widgetSettings);if(host.hasCollections())row(L10n.text("Home collections"),L10n.text("Pin up to six collections from your server"),()->openCollections(""));caption.setText(t("Edit your home without leaving Vela. Folders work in both editions.","Organiza tu inicio sin salir de Vela. Las carpetas funcionan en ambas versiones."));row(L10n.text("Edit home sections"),L10n.text("Hold OK to move · Arrows to arrange · Save or cancel"),()->{layoutDraft=VelaLayout.read(activity);editLayout("");});
        int hidden=host.hiddenResumeCount();
        if(hidden>0)row(L10n.text("Restore hidden titles"),L10n.text("Continue watching")+"  ·  "+hidden,this::confirmRestoreResume);
        JSONArray folders=VelaLayout.folders(activity);
        for(int i=0;i<folders.length();i++){
            JSONObject f=folders.optJSONObject(i);
            String name=f.optString("name");int count=f.optJSONArray("apps").length();
            row("▦  "+name,count+L10n.text(count==1?" app":" apps"),()->folder(name,0,""));
            controls.get(controls.size()-1).setTag(name);
        }
        input=field(L10n.text("New folder name"));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        row(L10n.text("Create folder"),L10n.text("Up to 12 folders"),()->{
            try{
                String name=VelaWorkspace.clean(input.getText().toString().trim(),40);
                if(folderIndex(name)>=0){status.setText(L10n.text("Choose a different name, up to 40 characters."));input.requestFocus();return;}
                VelaLayout.folder(activity,name,"");changed=true;folder(name,0,"");
            }catch(Exception invalid){status.setText(L10n.text("Choose a different name, up to 40 characters."));}
        });
    }

    private void editLayout(String focus){
        clear();heading.setText(L10n.text("Your Home"));caption.setText(L10n.text("Loading…"));JSONObject draft=layoutDraft;
        work(signal->host.homeServices(),value->{if(layoutDraft!=draft)return;for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(GONE);
            homeEditor=new VelaHomeEditor(activity,draft,(List<VelaLayout.Service>)value,new VelaHomeEditor.Host(){
                public void save(JSONObject j)throws Exception{save(j,false);}
                public void save(JSONObject j,boolean remember)throws Exception{VelaLayout.save(activity,j,remember);layoutDraft=null;grabbed="";changed=true;render();first();}
                public void cancel(){layoutDraft=null;grabbed="";render();first();}public void navigation(){if(!host.navigation())cancel();}public void focused(){host.contentFocused();}
            });put(canvas,homeEditor,0,0,1790,940);host.title(L10n.text("Personalisation"));homeEditor.focusFirst();
        });
    }
    private void designRow(String key){clear();heading.setText(VelaLayout.label(key));caption.setText(L10n.text("Change this section's position, visibility and size."));row(VelaLayout.visible(activity,key)?L10n.text("Hide section"):L10n.text("Show section"),"",()->layoutChange(()->VelaLayout.toggle(activity,key),()->designRow(key)));row(L10n.text("Move up"),"",()->layoutChange(()->VelaLayout.move(activity,key,-1),()->designRow(key)));row(L10n.text("Move down"),"",()->layoutChange(()->VelaLayout.move(activity,key,1),()->designRow(key)));if(!VelaEdition.lite(activity))row(L10n.text("Card size"),new String[]{L10n.text("Compact"),"Normal",L10n.text("Large")}[VelaLayout.size(activity,key,1)],()->layoutChange(()->VelaLayout.cycle(activity,key),()->designRow(key)));row(L10n.text("Back to layout"),"",this::render);first();}
    private void widgetSettings(){
        widgetOrdering=false;clear();widgetPage=WIDGETS;heading.setText(L10n.text("Home widgets"));caption.setText(L10n.text("Choose up to four widgets for the top bar."));VelaWidgets.State state=VelaWidgets.read(activity);
        for(String id:VelaWidgets.TYPES){row((state.has(id)?"✓  ":"")+VelaWidgets.label(id),VelaWidgets.detail(id),()->{if(!VelaWidgets.toggle(activity,id)){status.setText(L10n.text("Hide a widget before adding another."));return;}changed=true;widgetSettings();controls.get(VelaWidgets.TYPES.indexOf(id)).requestFocus();});}
        row(L10n.text("Clock format"),VelaWidgets.format(state.format),()->{state.format=(state.format+1)%3;VelaWidgets.save(activity,state);changed=true;widgetSettings();controls.get(VelaWidgets.TYPES.size()).requestFocus();});
        row(L10n.text("Weather location"),AmbientWeather.name(activity),this::widgetWeather);
        row(L10n.text("Quick access action"),VelaWidgets.target(activity,state.shortcut),this::widgetTarget);
        row(L10n.text("Temperature unit"),AmbientWeather.fahrenheit(activity)?"°F":"°C",()->{
            if(VelaSessions.blocked(activity))return;
            AmbientWeather.setFahrenheit(activity,!AmbientWeather.fahrenheit(activity));
            widgetSettings();controls.get(VelaWidgets.TYPES.size()+3).requestFocus();
        });
        if(state.items.size()>1)row(L10n.text("Widget order"),L10n.text("Choose a widget, then move it left or right"),this::widgetOrder);
        row(L10n.text("Reset widgets"),"",()->{VelaWidgets.prefs(activity).edit().remove("document").commit();changed=true;widgetSettings();first();});row(L10n.text("Back to layout"),"",this::render);first();
    }
    private void saveWidgetTarget(String target){
        VelaWidgets.State state=VelaWidgets.read(activity);
        state.shortcut=target;
        VelaWidgets.save(activity,state);
        changed=true;
        widgetSettings();controls.get(VelaWidgets.TYPES.size()+2).requestFocus();
    }
    private void widgetTarget(){
        clear();widgetPage=WIDGET_TARGET;
        heading.setText(L10n.text("Quick access action"));caption.setText("");
        for(String target:VelaWidgets.DESTINATIONS)
            row(VelaWidgets.target(activity,target),"",()->saveWidgetTarget(target));
        row(L10n.text("Choose application"),L10n.text("Choose an installed application"),this::widgetApps);
        String current=VelaWidgets.read(activity).shortcut;
        VelaPinnedShortcut pin=VelaPinnedShortcut.read(activity);
        String help=L10n.text("In a compatible app, select Add to Home to pin a folder or another destination.");
        String name=pin==null?L10n.text("Pinned shortcut"):VelaWidgets.target(activity,VelaPinnedShortcut.TARGET);
        row(L10n.text("Pinned shortcut"),pin==null?help:name,()->{
            if(pin==null){status.setText(help);return;}
            saveWidgetTarget(VelaPinnedShortcut.TARGET);
        });
        if(pin!=null)row(L10n.text("Remove shortcut"),name,()->{
            if(VelaPinnedShortcut.remove(activity)){changed=true;widgetTarget();}
        });
        int appRow=VelaWidgets.DESTINATIONS.size();
        int focus=current.startsWith("app:")?appRow:VelaPinnedShortcut.TARGET.equals(current)?appRow+1:VelaWidgets.DESTINATIONS.indexOf(current);
        controls.get(focus).requestFocus();
    }
    private void widgetApps(){
        clear();widgetPage=WIDGET_APPS;
        heading.setText(L10n.text("Choose application"));caption.setText(L10n.text("Loading…"));
        row(L10n.text("Back"),"",this::widgetTarget);first();
        String profile=VelaWorkspace.active(activity);
        work(signal->LiteCatalog.apps(activity),value->{
            List<LiteCatalog.App> apps=(List<LiteCatalog.App>)value;
            String current=VelaWidgets.read(activity).shortcut;
            int selected=0;
            for(int i=0;i<apps.size();i++)if(current.equals("app:"+apps.get(i).key)){selected=i;break;}
            widgetAppPage(apps,selected/12,selected%12,profile);
        });
    }
    private void widgetAppPage(List<LiteCatalog.App> apps,int pageNumber,int focus,String profile){
        boolean focusList=options.hasFocus();
        clear();widgetPage=WIDGET_APPS;
        heading.setText(L10n.text("Choose application"));caption.setText("");
        for(int i=pageNumber*12;i<Math.min(apps.size(),(pageNumber+1)*12);i++){
            LiteCatalog.App app=apps.get(i);
            row(app.title,app.key,()->{
                if(!profile.equals(VelaWorkspace.active(activity))){widgetApps();return;}
                if(LiteCatalog.app(activity,app.key)==null){widgetApps();status.setText(L10n.text("App unavailable"));return;}
                saveWidgetTarget("app:"+app.key);
            });
        }
        if(apps.isEmpty())note(L10n.text("No apps available"));
        if(pageNumber>0)row(L10n.text("‹ Previous"),"",()->widgetAppPage(apps,pageNumber-1,0,profile));
        if((pageNumber+1)*12<apps.size())row(L10n.text("Next ›"),"",()->widgetAppPage(apps,pageNumber+1,0,profile));
        row(L10n.text("Back"),"",this::widgetTarget);
        if(focusList)controls.get(focus).requestFocus();
    }
    private void widgetOrder(){clear();widgetOrdering=true;widgetPage=WIDGETS;heading.setText(L10n.text("Widget order"));caption.setText(L10n.text("Choose a widget, then move it left or right"));for(String id:VelaWidgets.read(activity).items){row(VelaWidgets.label(id),L10n.text("Left / Right to move"),()->{});View control=controls.get(controls.size()-1);control.setOnKeyListener((v,key,e)->{if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){if(e.getAction()==KeyEvent.ACTION_DOWN){VelaWidgets.move(activity,id,key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);changed=true;widgetOrder();controls.get(VelaWidgets.read(activity).items.indexOf(id)).requestFocus();}return true;}return controlKey(v,key,e);});}row(L10n.text("Home widgets"),"",this::widgetSettings);first();}
    private void widgetWeather(){widgetWeather("");}
    private void widgetWeather(String query){
        clear();widgetPage=WEATHER;
        heading.setText(L10n.text("Weather location"));
        caption.setText(L10n.text("Choose a city for the weather widget. No location permission is needed."));
        input=field(L10n.text("Search city"));
        input.setText(query);
        input.setSelection(query.length());
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v,action,e)->{searchWidgetCity();return true;});
        row(L10n.text("Search"),"",this::searchWidgetCity);
        row(L10n.text("Home widgets"),"",this::widgetSettings);
        first();
    }
    private void searchWidgetCity(){
        if(input==null)return;
        String query=input.getText().toString().trim();
        if(query.length()<2){
            input.requestFocus();
            status.setText(L10n.text("Enter at least two characters."));
            return;
        }
        InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
        status.setText(L10n.text("Searching…"));
        work(signal->{
            try{return AmbientWeather.search(query);}
            catch(Exception unavailable){return null;}
        },value->{
            if(input==null || !query.equals(input.getText().toString().trim()))return;
            List<AmbientWeather.Place> places=(List<AmbientWeather.Place>)value;
            if(places==null || places.isEmpty()){
                input.requestFocus();
                status.setText(L10n.text(places==null?"Search failed. Check your connection and try again.":"No results. Try a city name or add the country."));
                return;
            }
            clear();widgetPage=WEATHER;
            heading.setText(L10n.text("Weather location"));caption.setText(query);
            for(AmbientWeather.Place place:places)row(place.name,place.label,()->{
                AmbientWeather.select(activity,place);changed=true;widgetSettings();first();
            });
            row(L10n.text("Search city"),"",()->widgetWeather(query));
            row(L10n.text("Home widgets"),"",this::widgetSettings);
            first();
        });
    }
    interface Change {void run()throws Exception;}
    private void layoutChange(Change change,Runnable refresh){try{change.run();changed=true;clear();refresh.run();first();}catch(Exception bad){status.setText(L10n.text("Could not save the change."));}}
    private void appRow(String pkg,String label,Runnable open){row(label,L10n.text("Open application"),open);TextView button=(TextView)controls.get(controls.size()-1);try{android.graphics.drawable.Drawable original=activity.getPackageManager().getApplicationIcon(pkg);android.graphics.Bitmap icon=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas canvas=new android.graphics.Canvas(icon);original.setBounds(0,0,64,64);original.draw(canvas);android.graphics.drawable.BitmapDrawable drawable=new android.graphics.drawable.BitmapDrawable(activity.getResources(),icon);drawable.setBounds(0,0,64,64);button.setCompoundDrawables(drawable,null,null,null);button.setCompoundDrawablePadding(24);}catch(Exception unavailable){}}
    private int folderIndex(String name){
        JSONArray folders=VelaLayout.folders(activity);
        for(int i=0;i<folders.length();i++)if(name.equals(folders.optJSONObject(i).optString("name")))return i;
        return -1;
    }
    private void focusFolderRow(String tag){
        for(View control:controls)if(tag.equals(control.getTag())){control.requestFocus();return;}
        first();
    }
    private void backToDesign(String name){render();focusFolderRow(name);}
    private void folder(String name,int requestedPage,String focus){
        clear();
        int index=folderIndex(name);
        if(index<0){render();first();return;}
        JSONArray members=VelaLayout.folders(activity).optJSONObject(index).optJSONArray("apps");
        int appPage=Math.min(requestedPage,Math.max(0,(members.length()-1)/12));
        detailBack=()->backToDesign(name);
        heading.setText(name);
        caption.setText(L10n.text(members.length()==0?"This folder is empty. Choose apps to add your first shortcut.":"OK opens an app. You can add or remove apps in this folder."));
        for(int i=appPage*12;i<Math.min(members.length(),appPage*12+12);i++){
            String pkg=members.optString(i);
            String label=pkg;
            try{label=activity.getPackageManager().getApplicationLabel(activity.getPackageManager().getApplicationInfo(pkg,0)).toString();}
            catch(android.content.pm.PackageManager.NameNotFoundException missing){/* Keep the saved package label. */}
            appRow(pkg,label,()->{
                Intent target=activity.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                if(target==null)target=activity.getPackageManager().getLaunchIntentForPackage(pkg);
                if(target!=null){close();host.activate(new Hit("App",pkg,"",target));}
                else status.setText(L10n.text("This app is no longer available."));
            });
        }
        if(appPage>0)row(L10n.text("‹ Previous"),"",()->folder(name,appPage-1,""));
        if((appPage+1)*12<members.length())row(L10n.text("Next ›"),"",()->folder(name,appPage+1,""));
        row(L10n.text("Choose apps"),L10n.text("Add or remove"),()->folderApps(name,appPage,0));
        controls.get(controls.size()-1).setTag("choose");
        row(L10n.text("Delete folder"),L10n.text("Your apps stay installed"),()->confirmFolderDeletion(name,appPage));
        controls.get(controls.size()-1).setTag("delete");
        row(L10n.text("Back to layout"),"",detailBack);focusFolderRow(focus);
    }
    private void confirmFolderDeletion(String name,int appPage){
        clear();heading.setText(L10n.text("Delete ")+name);caption.setText(L10n.text("Your apps stay installed"));
        detailBack=()->folder(name,appPage,"delete");
        row(L10n.text("Confirm deletion"),"",()->{
            int index=folderIndex(name);
            if(index>=0)layoutChange(()->VelaLayout.deleteFolder(activity,index),this::render);
            else{render();first();}
        });
        row(L10n.text("Cancel"),"",detailBack);controls.get(controls.size()-1).requestFocus();
    }
    private void folderApps(String name,int parentPage,int appPage){
        clear();heading.setText(name);caption.setText(L10n.text("Loading…"));
        detailBack=()->folder(name,parentPage,"choose");
        row(L10n.text("Back to folder"),"",detailBack);first();
        work(signal->host.mobileState(appPage),v->{
            boolean focus=options.hasFocus();
            folderChoices(name,parentPage,appPage,(JSONObject)v,"",focus);
        });
    }
    private void folderChoices(String name,int parentPage,int appPage,JSONObject data,String focusPkg,boolean focus){
        clear();
        int index=folderIndex(name);if(index<0){render();first();return;}
        JSONArray members=VelaLayout.folders(activity).optJSONObject(index).optJSONArray("apps");
        Set<String> selected=new HashSet<>();
        for(int i=0;i<members.length();i++)selected.add(members.optString(i));
        detailBack=()->folder(name,parentPage,"choose");
        heading.setText(name);
        JSONArray apps=data.optJSONArray("apps");
        caption.setText(L10n.text(apps==null||apps.length()==0?"No apps available":"Choose this folder's apps. Changes are saved when you press OK."));
        for(int i=0;apps!=null && i<apps.length();i++){
            JSONObject app=apps.optJSONObject(i);if(app==null)continue;
            String pkg=app.optString("pkg"),label=app.optString("name");
            boolean included=selected.contains(pkg);
            row((included?"✓  ":"")+label,"",()->{
                try{
                    VelaLayout.folder(activity,name,pkg);changed=true;
                    folderChoices(name,parentPage,appPage,data,pkg,true);
                }catch(Exception invalid){status.setText(L10n.text("Could not save the change."));}
            });
            View choice=controls.get(controls.size()-1);
            choice.setTag(pkg);
            choice.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View view,AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(view,info);
                    info.setText(label);info.setCheckable(true);info.setChecked(included);
                }
            });
        }
        if(appPage>0)row(L10n.text("‹ Previous"),"",()->folderApps(name,parentPage,appPage-1));
        if(data.optBoolean("hasMoreApps"))row(L10n.text("Next ›"),"",()->folderApps(name,parentPage,appPage+1));
        row(L10n.text("Back to folder"),"",detailBack);
        if(focus)focusFolderRow(focusPkg);
    }
    private void stopMobile(){if(mobile!=null){mobile.close();mobile=null;}}
    private void connections(){caption.setText(L10n.text("Set up from your phone or share preferences with another Vela on your network."));row(L10n.text("Set up from your phone"),L10n.text("QR · 10-minute HTTPS session"),()->openConnection(true));boolean enabled=VelaSync.prefs(activity).getBoolean(VelaSync.key(activity,"host"),false);row(L10n.text("Use this TV as the preferences source"),enabled?L10n.text("On while Vela is visible"):L10n.text("Off"),()->{VelaSync.prefs(activity).edit().putBoolean(VelaSync.key(activity,"host"),!enabled).commit();changed=true;render();});if(enabled)row(L10n.text("Pair another television"),L10n.text("Show QR and certificate-pinned link"),()->openConnection(false));input=field(L10n.text("Source TV link"));input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1024)});input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);input.setTypeface(Ui.medium);row(L10n.text("Review and pair source"),L10n.text("Accounts and credentials stay on each TV"),()->{String link=input.getText().toString().trim();input.setText("");work(signal->VelaConnect.receive(link),v->pairPreview(link,(JSONObject)v));});if(VelaSync.prefs(activity).getBoolean(VelaSync.key(activity,"receive"),false))row(L10n.text("Unpair source TV"),L10n.text("Keep your current preferences"),()->layoutChange(()->VelaSync.forget(activity),this::render));if(VelaSync.prefs(activity).getBoolean(VelaSync.key(activity,"conflict"),false))note(L10n.text("Both TVs have changes. Pair again and review the backup before replacing them."));note(L10n.text("Sync checks for changes when Vela opens. The source TV must have Vela visible on the same network. Full and Lite share only compatible settings."));}
    private void pairPreview(String link,JSONObject copy){clear();heading.setText(L10n.text("Pair preferences"));caption.setText(VelaWorkspace.description(copy));row(L10n.text("Pair and receive when Vela opens"),L10n.text("A recovery backup is saved"),()->mutate(signal->{VelaSync.pair(activity,link,copy);return null;},v->{changed=true;render();status.setText(L10n.text("Source paired. Credentials remain separate."));}));row(L10n.text("Cancel"),"",this::render);first();}
    private void openConnection(boolean phone){if(VelaSessions.blocked(activity)){select(4);return;}clear();heading.setText(phone?L10n.text("Connect your phone"):L10n.text("Pair another Vela"));caption.setText(L10n.text("Preparing an encrypted local connection…"));work(signal->new VelaConnect(activity,new VelaConnect.Commands(){public JSONObject state(int page)throws Exception{if(VelaSessions.blocked(activity))throw new IOException("Locked");return host.mobileState(page);}public void action(JSONObject data)throws Exception{if(VelaSessions.blocked(activity))throw new IOException("Locked");host.mobileAction(data);main.post(()->{changed=true;status.setText(L10n.text("Change received. Return to Vela to apply it."));});}},phone),v->{mobile=(VelaConnect)v;caption.setText(phone?L10n.text("Scan with your phone on the same network. This is a local certificate: check that the address matches this TV."):L10n.text("The link includes the certificate fingerprint. Enter it in Mobile and sync on the other Vela."));VelaQr qr=new VelaQr(activity,mobile.url());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(300,300);lp.gravity=Gravity.CENTER_HORIZONTAL;lp.bottomMargin=18;options.addView(qr,lp);note(mobile.url());row(phone?L10n.text("End session"):L10n.text("Close pairing"),phone?L10n.text("Also ends on exit or after 10 minutes"):L10n.text("The source becomes available again when you return Home"),this::render);note(phone?L10n.text("Your browser may ask you to accept the local self-signed certificate. No external service is used; credentials travel encrypted to this TV."):L10n.text("No passwords, sessions, provider addresses or viewing history."));first();});}
    void programme(VelaShows.Airing airing){if(page!=8)select(8);airing(airing);}
    void editHome(){if(VelaSessions.blocked(activity)){select(4);return;}if(page!=6)select(6);layoutDraft=VelaLayout.read(activity);grabbed="";editLayout("");}
    void guideFix(String name){correction=VelaWorkspace.clean(name,160);if(page!=9)select(9);else render();first();}
    private void corrections(){caption.setText(L10n.text("Match a channel to its listings and adjust its time. Press INFO in the guide to bring the selected channel here."));input=field(L10n.text("Channel name"));input.setText(correction);row(L10n.text("Correct this channel"),"",()->{correction=input.getText().toString().trim();guidePage=0;guideQuery=correction.replaceAll("(?i)\\b(uhd|fhd|hd|sd|4k|8k)\\b","").trim();guideOptions();});}
    private void guideOptions(){clear();heading.setText(correction.isEmpty()?L10n.text("Guide corrections"):correction);caption.setText(L10n.text("Find the EPG identity and preview upcoming programmes before selecting it."));input=field(L10n.text("Search the guide"));input.setText(guideQuery);row(L10n.text("Find matches"),"",()->{guideQuery=input.getText().toString().trim();guidePage=0;guideOptions();});int offset=(int)(VelaGuideFix.offset(activity,correction)/60);row(L10n.text("Time offset"),(offset>=0?"+":"")+offset+" min",()->guideOffset());row(L10n.text("Use automatic matching"),L10n.text("Remove this channel's correction"),()->layoutChange(()->VelaGuideFix.reset(activity,correction),this::guideOptions));work(signal->VelaGuideFix.candidates(activity,guideQuery,guidePage,signal),v->{List<String> names=(List<String>)v;for(int i=0;i<Math.min(12,names.size());i++){String alias=names.get(i);row(alias,alias.equals(VelaGuideFix.alias(activity,correction))?L10n.text("✓ Selected"):L10n.text("Preview upcoming programmes"),()->guidePreview(alias));}if(guidePage>0)row(L10n.text("‹ Previous"),"",()->{guidePage--;guideOptions();});if(names.size()>12)row(L10n.text("Next ›"),"",()->{guidePage++;guideOptions();});if(names.isEmpty())note(L10n.text("No matches. Open and refresh the guide first, or try another name."));});first();}
    private void guideOffset(){clear();heading.setText(L10n.text("Adjust time"));caption.setText(correction+L10n.text(" · This changes this channel's listings, not your TV's clock."));int offset=(int)(VelaGuideFix.offset(activity,correction)/60);for(int delta:new int[]{-60,-30,-5,5,30,60})row((delta>0?"+":"")+delta+" min","",()->layoutChange(()->VelaGuideFix.set(activity,correction,VelaGuideFix.alias(activity,correction),Math.max(-720,Math.min(840,offset+delta))),this::guideOffset));row(L10n.text("Back"),"",this::guideOptions);first();}
    private void guidePreview(String alias){clear();heading.setText(alias);caption.setText(L10n.text("Original listings, before your time offset is applied."));work(signal->VelaGuideFix.preview(activity,alias,signal),v->{for(VelaShows.Airing p:(List<VelaShows.Airing>)v)note(p.title+" · "+when(p));row(L10n.text("Use these listings"),correction,()->layoutChange(()->{VelaGuideFix.set(activity,correction,alias,(int)(VelaGuideFix.offset(activity,correction)/60));host.repair();},this::guideOptions));row(L10n.text("Back"),"",this::guideOptions);first();});}
    private void discover(){
        for(int i=0;i<canvas.getChildCount();i++)canvas.getChildAt(i).setVisibility(GONE);
        discovery=new VelaDiscoveryView(activity,new VelaDiscoveryView.Host(){
            public void load(int mode,int genre,int batch){
                discoveryMode=mode;discoveryGenre=genre;
                work(signal->host.discover(mode,genre,batch,signal),value->{
                    if(discovery==null)return;
                    List<VelaShows.Airing> programmes=(List<VelaShows.Airing>)value;
                    if(batch==0||!programmes.isEmpty())discoveryPage=batch;
                    discovery.accept(programmes);
                });
            }
            public void cancel(){cancelWork();}
            public void prepare(VelaShows.Airing p,java.util.function.Consumer<VelaAutoTune.Plan> done){
                work(signal->host.switchPlan(p,signal),value->done.accept(
                        p.source.equals(host.broadcastSource())?(VelaAutoTune.Plan)value:null));
            }
            public void open(VelaShows.Airing p){
                work(signal->{
                    // A stored programme reference must never fall back to a namesake on another source.
                    if(!p.source.isEmpty())return p.channelKey.isEmpty()||!p.source.equals(host.broadcastSource())
                            ?null:host.resolve(VelaWatchlist.airing(p),signal);
                    for(Hit hit:host.search(p.channel,0,signal))
                        if(hit.value instanceof LiveTvData.Channel&&TvChannelNames.match(hit.title).equals(TvChannelNames.match(p.channel)))return hit;
                    return null;
                },value->{
                    if(value==null||!p.source.isEmpty()&&!p.source.equals(host.broadcastSource())){
                        if(discovery!=null)discovery.error(L10n.text("Open Television to refresh the available channels."));
                        return;
                    }
                    close();host.activate((Hit)value);
                });
            }
            public void exit(){close();}public void navigation(){if(!host.navigation()&&discovery!=null)discovery.focusFirst();}public void focused(){host.contentFocused();}public boolean header(View from){return host.header(from);}
        },discoveryMode,discoveryGenre,discoveryPage);put(canvas,discovery,0,0,1790,940);
    }
    boolean remote(KeyEvent event){if(event.getKeyCode()==KeyEvent.KEYCODE_BACK||event.getKeyCode()==KeyEvent.KEYCODE_BUTTON_B||event.getKeyCode()==KeyEvent.KEYCODE_ESCAPE){if(event.getAction()==KeyEvent.ACTION_UP){if(detailBack!=null){detailBack.run();return true;}if(hdmiLayout){close();return true;}if(switchPlans!=null){backFromSwitches();return true;}if(testing){testing=false;capture="";main.removeCallbacks(remoteTimeout);if(remoteLevel>0){remoteShortcuts();first();}else status.setText(t("Test finished.","Prueba terminada."));}else if(remoteLevel>0){remoteBack();}else if(widgetPage!=0){if(widgetPage==WIDGET_APPS)widgetTarget();else if(widgetPage==WIDGET_TARGET){widgetSettings();controls.get(VelaWidgets.TYPES.size()+2).requestFocus();}else{if(widgetPage==WEATHER||widgetOrdering)widgetSettings();else render();first();}}else if(stylePreview){styles();first();}else if(homeEditor!=null&&homeEditor.back()){}else if(layoutDraft!=null){layoutDraft=null;grabbed="";render();}else if(pending!=null){returnFromRestore();}else if(searchSettings){render();first();}else if(discovery!=null&&discovery.back()){}else close();}return true;}if(testing){if(capture.equals("binding")){if(TvRemotePress.select(event.getKeyCode())||event.getKeyCode()>=KeyEvent.KEYCODE_DPAD_UP&&event.getKeyCode()<=KeyEvent.KEYCODE_DPAD_RIGHT)return false;if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled()){if(VelaRemote.allowed(event)){remoteKey=event.getKeyCode();remoteScan=remoteKey==0?event.getScanCode():0;remoteButton();}else status.setText(L10n.text("That button is reserved. Choose another, or Back to cancel."));}return true;}status.setText(KeyEvent.keyCodeToString(event.getKeyCode())+" · "+(event.getAction()==0?"↓":"↑")+" · "+t("device ","dispositivo ")+event.getDeviceId());if(!capture.isEmpty()&&event.getAction()==KeyEvent.ACTION_UP){if(VelaRemote.allowed(event.getKeyCode())){VelaRemote.assign(activity,capture,event.getKeyCode());changed=true;testing=false;capture="";render();status.setText(t("Shortcut saved.","Atajo guardado."));}else status.setText(t("That button is reserved. Choose another, or Back to cancel.","Ese botón está reservado. Elige otro o pulsa Atrás para cancelar."));}return true;}return false;}

    private void hdmiLayouts(){
        clear();hdmiLayout=true;
        heading.setText(L10n.text("HDMI layout"));
        caption.setText(L10n.text("Choose how HDMI inputs appear for this profile."));
        TvInputs.Layout current=TvInputs.Layout.selected(activity);
        for(TvInputs.Layout layout:TvInputs.Layout.values()){
            row((layout==current?"✓  ":"")+layout.label(),L10n.text(layout.detail),()->{
                if(layout!=current){layout.save(activity);changed=true;}
                close();
            });
        }
        row(L10n.text("Manage HDMI inputs"),L10n.text("Choose which ports to show for this profile."),
                ()->VelaHdmiPorts.manage(activity,TvInputs.all(activity),()->changed=true));
        controls.get(current.ordinal()).requestFocus();
    }
    void styles(){clear();heading.setText(L10n.text("Visual styles"));caption.setText(L10n.text("Preview a complete look. Your home changes only when you save."));for(int i=0;i<3;i++){final int style=i;row((VelaStyle.selected(activity)==i?"✓ ":"")+VelaStyle.name(i),L10n.text(i==0?"Large posters and immersive artwork":i==1?"More content, with clear spacing":"Quiet surfaces and essential information"),()->previewStyle(style));}first();}
    private void previewStyle(int style){clear();stylePreview=true;heading.setText(VelaStyle.name(style));caption.setText(L10n.text("Style preview · Your current settings are unchanged"));VelaStyle.Preview preview=new VelaStyle.Preview(activity,style);options.addView(preview,new LinearLayout.LayoutParams(-1,270));note(L10n.text("Applies to card sizes and background balance. Reading, reduced motion and your section order are kept."));row(L10n.text("Save style"),"",()->{try{VelaStyle.apply(activity,style);changed=true;styles();}catch(RuntimeException failure){status.setText(L10n.text("Could not save the change."));}});row(L10n.text("Cancel"),"",this::styles);first();}
    private void performance(){clear();heading.setText(L10n.text("Performance lab"));caption.setText(L10n.text("This process only. Frame capture stops after 30 seconds or when you leave."));performance=new VelaPerformance.Session(activity);TextView sample=text(L10n.text("Measuring…"),21,VelaTheme.SECONDARY);sample.setPadding(6,8,6,16);options.addView(sample,new LinearLayout.LayoutParams(-1,-2));String baseline=activity.getSharedPreferences("vela-performance",0).getString("baseline","");TextView comparison=text(baseline.isEmpty()?L10n.text("No baseline saved"):L10n.text("Saved baseline")+"\n"+baseline,18,VelaTheme.MUTED);comparison.setPadding(6,8,6,12);row(L10n.text("Refresh measurement"),L10n.text("Navigate between the controls to measure actual frames"),()->measure(sample));row(L10n.text("Save as baseline"),L10n.text("Numbers only, stored on this device"),()->{String value=sample.getText().toString();if(value.equals(L10n.text("Measuring…")))return;activity.getSharedPreferences("vela-performance",0).edit().putString("baseline",value).apply();comparison.setText(L10n.text("Saved baseline")+"\n"+value);});options.addView(comparison,new LinearLayout.LayoutParams(-1,-2));row(L10n.text("Performance profile"),VelaPerformance.quality(activity),()->{VelaPerformance.cycle(activity);performance();});note(L10n.text("An idle screen produces few frames. PSS is process memory, not the television's total memory. Disk cache is not RAM."));measure(sample);first();}
    private void measure(TextView view){if(performance==null||!performance.active())performance=new VelaPerformance.Session(activity);VelaPerformance.Session session=performance;work(signal->VelaPerformance.sample(activity,signal),value->{view.setText(value+"\n"+session.frames());});}
    private void openCollections(String source){
        collectionSource=source;
        collectionOffset=0;
        previousCollectionOffsets.clear();
        collections();
    }
    private void collections(){
        clear();
        heading.setText(L10n.text("Home collections"));
        caption.setText(L10n.text("Pin up to six collections. Home loads eight titles per collection."));
        String source=collectionSource;
        int offset=collectionOffset;
        work(signal->host.collections(source,offset,signal),value->{
            CollectionHits items=(CollectionHits)value;
            for(Hit hit:items){
                if(hit.kind.equals("collection-source")){
                    row(hit.title,hit.detail,()->openCollections((String)hit.value));
                }else{
                    row((host.collectionPinned(hit)?"✓  ":"")+hit.title,hit.detail,()->{
                        try{host.pinCollection(hit);changed=true;collections();}
                        catch(Exception failed){status.setText(L10n.text("Could not change this collection. Check the connection or the six-collection limit."));}
                    });
                }
            }
            if(items.isEmpty())note(L10n.text("No collections on this page. Collections must exist on your connected server."));
            if(!source.isEmpty())row(L10n.text("Choose another library"),"",()->openCollections(""));
            if(!previousCollectionOffsets.isEmpty())row(L10n.text("‹ Previous"),"",()->{
                collectionOffset=previousCollectionOffsets.pop();collections();
            });
            if(items.nextOffset>offset)row(L10n.text("Next ›"),"",()->{
                previousCollectionOffsets.push(offset);collectionOffset=items.nextOffset;collections();
            });
            first();
        });
    }
    private ImageView programmeImage(FrameLayout card,VelaShows.Airing p,int width,int height){TextView placeholder=text(p.channel,20,VelaTheme.MUTED);placeholder.setGravity(Gravity.CENTER);put(card,placeholder,12,12,width,height);ImageView image=new ImageView(activity);image.setScaleType(p.image.isEmpty()?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);image.setBackground(VelaTheme.shape(0x182C323D,14));image.setClipToOutline(true);put(card,image,12,12,width,height);if(programmeArt==null)programmeArt=new VelaProgrammeArt(activity,this);programmeArt.bind(image,p.image.isEmpty()?p.logo:p.image);return image;}
    private void programmeRow(VelaShows.Airing p,String detail,Runnable action){FrameLayout card=new FrameLayout(activity);card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);card.setPadding(4,4,4,4);programmeImage(card,p,184,104);TextView title=text(p.title,23,VelaTheme.WHITE);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);put(card,title,220,12,866,62);TextView sub=text(detail,18,VelaTheme.SECONDARY);sub.setSingleLine(true);sub.setEllipsize(TextUtils.TruncateAt.END);put(card,sub,220,80,866,34);card.setBackground(VelaTheme.row(false,VelaReading.accent(activity)));card.setOnFocusChangeListener((v,f)->{if(f)host.contentFocused();card.setBackground(VelaTheme.row(f,VelaReading.accent(activity)));title.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);sub.setTextColor(f?0xFF626773:VelaTheme.SECONDARY);});card.setOnClickListener(v->action.run());card.setOnKeyListener(this::controlKey);card.setNextFocusLeftId(categories[page].getId());card.setContentDescription(p.title+" · "+detail);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,132);lp.bottomMargin=8;options.addView(card,lp);controls.add(card);}
    private void programmeHeader(VelaShows.Airing p){FrameLayout header=new FrameLayout(activity);programmeImage(header,p,296,168);TextView info=text(p.description.isEmpty()?L10n.text("No description supplied by this source."):p.description,21,VelaTheme.SECONDARY);info.setMaxLines(5);info.setEllipsize(TextUtils.TruncateAt.END);put(header,info,336,12,770,168);long now=System.currentTimeMillis()/1000;if(p.start<=now&&p.end>now){ProgressBar bar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgress((int)(1000d*(now-p.start)/(p.end-p.start)));bar.setProgressTintList(android.content.res.ColorStateList.valueOf(VelaReading.accent(activity)));put(header,bar,12,198,1098,6);}options.addView(header,new LinearLayout.LayoutParams(-1,222));}
    interface Job {Object run(CancellationSignal signal)throws Exception;}
    interface Result {void ready(Object value);}
    private void mutate(Job job,Result result){work(signal->{synchronized(VelaWorkspace.class){signal.throwIfCanceled();return job.run(signal);}},result);}
    private void work(Job job,Result result){cancelWork();int token=epoch;String profile=VelaWorkspace.active(activity);CancellationSignal jobSignal=cancel;task=worker.submit(()->{try{Object value=job.run(jobSignal);if(value instanceof AutoCloseable){disposables.add((AutoCloseable)value);if(closed||jobSignal.isCanceled()){disposables.remove(value);((AutoCloseable)value).close();return;}}main.post(()->{if(value instanceof AutoCloseable)disposables.remove(value);if(!closed&&epoch==token&&profile.equals(VelaWorkspace.active(activity)))result.ready(value);else if(value instanceof AutoCloseable)try{((AutoCloseable)value).close();}catch(Exception ignored){}});}catch(Exception failure){main.post(()->{if(!closed&&epoch==token){if(discovery!=null)discovery.error(L10n.text("Could not load programmes. Return to the guide and refresh it."));else if(searchView!=null)searchView.error(resultPage);else status.setText(t("The operation could not be completed. Your accounts are unchanged.","No se pudo completar la operación. Tus cuentas se conservan."));}});}});}
    private void cancelWork(){epoch++;cancel.cancel();if(task!=null)task.cancel(true);worker.purge();cancel=new CancellationSignal();}
    void pause(){if(searchView!=null)searchView.pause();if(discovery!=null)discovery.pause();main.removeCallbacks(remoteTimeout);if(remoteLevel==5){testing=false;capture="";remoteShortcuts();}stopMobile();cancelWork();if(programmeArt!=null){programmeArt.close();programmeArt=null;}if(performance!=null){performance.close();performance=null;}}
    static android.graphics.drawable.Drawable profileIcon(){return new Symbol(4);}
    private static final class Symbol extends android.graphics.drawable.Drawable {
        final int kind;final android.graphics.Paint paint=new android.graphics.Paint(3);private int color=VelaTheme.WHITE;
        Symbol(int kind){this.kind=kind;setBounds(0,0,28,28);}
        void color(int c){color=c;invalidateSelf();}
        public void draw(android.graphics.Canvas c){android.graphics.Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/32f,b.height()/32f);paint.setColor(color);paint.setStrokeWidth(2.2f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStyle(android.graphics.Paint.Style.STROKE);
            if(kind==0){c.drawCircle(14,14,9,paint);c.drawLine(21,21,28,28,paint);}else if(kind==1){c.drawRoundRect(4,8,28,27,3,3,paint);c.drawLine(4,13,28,13,paint);c.drawLine(9,8,9,4,paint);c.drawLine(9,4,20,4,paint);c.drawLine(20,4,24,8,paint);}else if(kind==2){paint.setStyle(android.graphics.Paint.Style.FILL);paint.setTextSize(23);paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));c.drawText("Aa",2,25,paint);}else if(kind==3){c.drawRoundRect(4,6,28,28,3,3,paint);c.drawLine(4,13,28,13,paint);c.drawLine(10,3,10,9,paint);c.drawLine(22,3,22,9,paint);c.drawLine(10,19,22,19,paint);c.drawLine(10,24,18,24,paint);}else if(kind==4){c.drawCircle(16,10,6,paint);c.drawArc(5,19,27,36,180,180,false,paint);}else if(kind==6){for(int y=4;y<28;y+=14)for(int x=4;x<28;x+=14)c.drawRoundRect(x,y,x+10,y+10,2,2,paint);}else if(kind==7){c.drawRoundRect(8,2,24,30,3,3,paint);c.drawLine(13,25,19,25,paint);}else if(kind==8){c.drawCircle(16,16,13,paint);android.graphics.Path p=new android.graphics.Path();p.moveTo(13,9);p.lineTo(23,16);p.lineTo(13,23);p.close();c.drawPath(p,paint);}else if(kind==9){c.drawRoundRect(3,4,29,28,3,3,paint);c.drawLine(3,11,29,11,paint);c.drawLine(9,18,23,18,paint);c.drawLine(9,23,19,23,paint);}else{c.drawRoundRect(9,2,23,30,6,6,paint);c.drawCircle(16,13,4,paint);c.drawCircle(16,5.5f,.8f,paint);c.drawLine(13,24,19,24,paint);}c.restore();
        }
        public void setAlpha(int a){}public void setColorFilter(android.graphics.ColorFilter f){}public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        public int getIntrinsicWidth(){return 28;}public int getIntrinsicHeight(){return 28;}
    }
    void close(){if(closed)return;closed=true;stopSwitches();if(homeEditor!=null){homeEditor.close();homeEditor=null;}if(searchView!=null){searchView.close();searchView=null;}if(discovery!=null){discovery.close();discovery=null;}if(programmeArt!=null){programmeArt.close();programmeArt=null;}if(performance!=null){performance.close();performance=null;}stopMobile();cancelWork();worker.shutdownNow();for(AutoCloseable resource;(resource=disposables.poll())!=null;)try{resource.close();}catch(Exception ignored){}main.removeCallbacksAndMessages(null);InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);if(keyboard!=null)keyboard.hideSoftInputFromWindow(getWindowToken(),0);if(getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)getParent()).removeView(this);host.closed(changed||revision!=VelaWorkspace.registry(activity).getLong("revision",0));}
}
