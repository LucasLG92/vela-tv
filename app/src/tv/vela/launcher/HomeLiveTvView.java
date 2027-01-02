package tv.vela.launcher;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Integrated television section. Twelve channel records, one player, the existing indexed TV sources. */
final class HomeLiveTvView extends FrameLayout {
    private static final int GUIDE_TOP=116, TIMELINE_TOP=VelaGuideHeader.RULER-GUIDE_TOP;
    private static final int CATEGORY_HEIGHT=VelaGuideHeader.Categories.LIST;
    private final VelaGuideHeader.Categories categoryDrawer;
    private boolean focusFirstProgramme;
    interface Host {void focusNavigation();void contentFocused(View view);void modal(boolean open);default void guide(){}default void guideMode(boolean showing){}default boolean ownsFocus(){return true;}default boolean header(View from){focusNavigation();return true;}}
    private static final int BG=VelaTheme.BACKGROUND,WHITE=VelaTheme.WHITE,DIM=VelaTheme.SECONDARY;
    private static final String ALL="@all",FAVORITES="@favorites";
    private TextView organizeAction,discoverAction,homeGuide,homePrevious;
    private final boolean startPage,forceGuide;private TvChannelOrganizer organizer;private final List<TvCatalogCache.Group> allGroups=new ArrayList<>();
    private final Activity activity;private final FrameLayout videoHost;private final Host host;
    private final Handler main=new Handler(Looper.getMainLooper());private final ThreadPoolExecutor io=Visuals.worker(2);
    private final ThreadPoolExecutor indexWorker=Visuals.worker(1);
    private Future<?> refreshJob;
    private long checkedIndexAt=-1;
    private int indexEpoch;
    private Map<String,List<LiveTvData.Programme>> indexedRows=Collections.emptyMap();
    private boolean rowsReady;
    private final XtreamClient xtream;private final M3uClient m3u;private final AntennaClient antenna;
    private final VelaGuideBackdrop guideBackdrop;
    private final VelaGuideHeader guideHeader;
    private final FrameLayout hero,channelPane,guidePane,sheet;private LinearLayout channelRow;
    private HorizontalScrollView rail;private final TvTimelineView timeline;
    private final FrameLayout categoryViewport;private final ListView categoryList;private final BaseAdapter categoryAdapter;private final TextView categoryHelp;private TextView emptyChannels;
    private static final class CategoryPosition {
        final int page,column;
        final String channel;
        CategoryPosition(int page,int column,String channel){this.page=page;this.column=column;this.channel=channel;}
    }
    private final Map<String,CategoryPosition> categoryPositions=new HashMap<>();
    private String displayedGroup="";
    private CategoryPosition pendingPosition;
    private boolean externalPlayback,catalogFailed;
    private boolean firstHomeCategory,viewApplied;
    private int preferredSlot=-1,categoryColumn;private boolean categoryPending;private final Runnable switchCategory=()->load(0,true);
    private TextView title,station,when,nextShow,watch,favorite,section;
    private final TextView category,origin,previous,next,pages,status,guideDetail,guideStation,guideTiming,guideNext,guideNextWhen;
    private LiveTvLogos.LogoView heroLogo;
    private ProgressBar heroProgress;
    private final LiveTvLogos.LogoView detailLogo;private String detailLogoId="";private LiveTvData.Programme detailProgramme;
    private final List<View> cards=new ArrayList<>();private final List<ImageView> logosOnScreen=new ArrayList<>();
    private final List<ImageView> timelineLogos=new ArrayList<>();
    private final List<TextView> programmeLabels=new ArrayList<>(),times=new ArrayList<>();private final List<ProgressBar> bars=new ArrayList<>();
    private final List<TvCatalogCache.Group> groups=new ArrayList<>();
    private List<LiveTvData.Channel> channels=Collections.emptyList(),guideChannels=Collections.emptyList();
    private Map<String,LiveTvData.Guide> guide=Collections.emptyMap();private Set<String> favorites=Collections.emptySet();
    private Future<?> pickerJob;private int pickerEpoch,pendingZap;
    private LiveTvLogos logos;private Future<?> catalogJob,guideJob,timelineJob;private int epoch,guideEpoch,page,total,guideOffset;
    private String source="",mode="",group="",playerGroup="";private LiveTvData.Channel selected;private LiveTvPlayer player;
    private VelaProgrammeArt programmeArt;private boolean active,closed,loading,guideLoading,guideMode;private int timelineEpoch,consumeUp=-1;private long guideStart=TvTimelineView.present(System.currentTimeMillis()/1000),guideAt;
    private final Runnable tick=new Runnable(){public void run(){if(!active)return;main.postDelayed(this,60000-System.currentTimeMillis()%60000);updateProgrammes();if(SystemClock.elapsedRealtime()-guideAt>300000&&!loading)loadGuide();}};
    private static String t(String pt,String en,String es){return Ui.tr(pt,en,es);}
    HomeLiveTvView(Activity activity,FrameLayout videoHost,Host host){this(activity,videoHost,host,false,false);}
    HomeLiveTvView(Activity activity,FrameLayout videoHost,Host host,boolean startPage,boolean forceGuide){
        super(activity);this.startPage=startPage;this.forceGuide=forceGuide;this.activity=activity;this.videoHost=videoHost;this.host=host;xtream=new XtreamClient(activity);m3u=new M3uClient(activity);antenna=new AntennaClient(activity);setClipChildren(false);
        int cue=VelaTheme.cue(Appearance.accent(activity));
        guideBackdrop=new VelaGuideBackdrop(activity);put(this,guideBackdrop,0,0,1920,GUIDE_TOP+TIMELINE_TOP+TvTimelineView.HEADER);
        origin=button("",19);VelaGuideHeader.action(origin,null,0);put(this,origin,194,138,184,46);origin.setOnClickListener(v->sourcePicker());TextView organize=tool(t("Organizar","Organize","Organizar"),20);organizeAction=organize;
        VelaGuideHeader.action(organize,VelaTheme.Mark.ORGANIZE,1);put(this,organize,378,138,208,46);organize.setOnClickListener(v->organize());
        hero=new FrameLayout(activity);put(this,hero,194,220,1646,448);
        channelPane=new FrameLayout(activity);put(this,channelPane,182,690,1658,390);
        TextView discover=tool(L10n.text("What to watch"),20);discoverAction=discover;
        VelaGuideHeader.action(discover,VelaTheme.Mark.PLAY,2);
        put(this,discover,586,138,252,46);discover.setOnClickListener(v->{if(activity instanceof VelaHub.Owner)((VelaHub.Owner)activity).tools(8);});
        if(startPage){
            homeGuide=tool(L10n.text("Programme guide"),20);
            homePrevious=tool(L10n.text("Previous channel"),20);
            put(this,homeGuide,870,138,326,46);
            put(this,homePrevious,1208,138,296,46);
            homeGuide.setOnClickListener(v->host.guide());
            homePrevious.setOnClickListener(v->recentChannel(false));
        }
        guidePane=new FrameLayout(activity);guidePane.setVisibility(GONE);put(this,guidePane,182,GUIDE_TOP,1658,940);
        categoryDrawer=new VelaGuideHeader.Categories(activity);
        put(this,categoryDrawer,170,462,VelaGuideHeader.Categories.WIDTH,VelaGuideHeader.Categories.HEIGHT);
        category=text(t("CATEGORIAS","CATEGORIES","CATEGORÍAS"),19,cue);category.setLetterSpacing(.075f);category.setTypeface(Ui.semibold);put(categoryDrawer,category,28,8,368,42);
        categoryViewport=new FrameLayout(activity){@Override protected void dispatchDraw(Canvas canvas){int save=canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());super.dispatchDraw(canvas);canvas.restoreToCount(save);}};categoryViewport.setClipChildren(true);categoryViewport.setClipToPadding(true);put(categoryDrawer,categoryViewport,12,56,398,CATEGORY_HEIGHT);
        categoryList=new ListView(activity);categoryList.setFocusableInTouchMode(true);categoryList.setId(View.generateViewId());categoryList.setDivider(null);categoryList.setVerticalScrollBarEnabled(false);categoryList.setOverScrollMode(OVER_SCROLL_NEVER);categoryList.setCacheColorHint(Color.TRANSPARENT);categoryList.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));categoryList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);put(categoryViewport,categoryList,0,0,398,CATEGORY_HEIGHT);
        categoryAdapter=new BaseAdapter(){public int getCount(){return groups.size();}public Object getItem(int i){return groups.get(i);}public long getItemId(int i){return groups.get(i).id.hashCode();}public View getView(int i,View recycled,ViewGroup parent){TextView row=recycled instanceof TextView?(TextView)recycled:text("",22,WHITE);row.setText(displayGroup(groups.get(i).name));row.setContentDescription(groups.get(i).name);row.setSingleLine();row.setEllipsize(TextUtils.TruncateAt.END);row.setPadding(16,0,12,0);row.setLayoutParams(new AbsListView.LayoutParams(-1,CATEGORY_HEIGHT/VelaReading.rows(activity)));boolean focused=categoryList.hasFocus()&&categoryList.getSelectedItemPosition()==i;TvTimelineView.category(row,focused,groups.get(i).id.equals(group));return row;}};categoryList.setAdapter(categoryAdapter);
        categoryList.setOnItemClickListener((parent,view,index,id)->chooseCategory(index,false));categoryList.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int n,long id){styleCategories();}public void onNothingSelected(AdapterView<?> p){styleCategories();}});categoryList.setOnFocusChangeListener((v,focused)->{
            categoryDrawer.reveal(focused);
            if(focused)host.contentFocused(v);
            styleCategories();
        });categoryList.setOnKeyListener((v,key,event)->{if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(key==KeyEvent.KEYCODE_DPAD_LEFT){host.focusNavigation();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT){chooseCategory(categoryList.getSelectedItemPosition(),false);consumeUp=key;return true;}
            return key==KeyEvent.KEYCODE_DPAD_DOWN&&categoryList.getSelectedItemPosition()==groups.size()-1;
        });
        categoryHelp=text(t("↑ ↓ Categorias\n→ Canais · OK Escolher","↑ ↓ Categories\n→ Channels · OK Choose","↑ ↓ Categorías\n→ Canales · OK Elegir"),18,DIM);categoryHelp.setGravity(Gravity.TOP);categoryHelp.setMaxLines(3);put(categoryDrawer,categoryHelp,28,522,368,60);categoryDrawer.setVisibility(GONE);
        detailLogo=new LiveTvLogos.LogoView(activity,"");detailLogo.onFilm();detailLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);detailLogo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);put(guidePane,detailLogo,12,10,42,42);
        guideDetail=text("",50,WHITE);guideDetail.setTypeface(Ui.displaySemibold);guideDetail.setLetterSpacing(-.022f);TvTimelineView.programmeTitle(guideDetail);put(guidePane,guideDetail,12,51,880,67);
        guideStation=text("",22,WHITE);guideStation.setTypeface(Ui.semibold);guideStation.setSingleLine();guideStation.setEllipsize(TextUtils.TruncateAt.END);put(guidePane,guideStation,68,13,824,36);
        guideTiming=text("",22,cue);guideTiming.setSingleLine();guideTiming.setEllipsize(TextUtils.TruncateAt.END);put(guidePane,guideTiming,12,121,880,32);
        guideNextWhen=text("",22,VelaTheme.SECONDARY);guideNextWhen.setSingleLine();guideNextWhen.setEllipsize(TextUtils.TruncateAt.END);put(guidePane,guideNextWhen,12,174,232,36);
        guideNext=text("",28,WHITE);guideNext.setTypeface(Ui.medium);guideNext.setSingleLine();guideNext.setEllipsize(TextUtils.TruncateAt.END);put(guidePane,guideNext,246,171,620,42);
        guideHeader=new VelaGuideHeader(12,TIMELINE_TOP,guideStation,guideDetail,guideTiming,guideNextWhen,guideNext,guideBackdrop);
        guideHeader.logo(detailLogo);
        timeline=new TvTimelineView(activity,new TvTimelineView.Actions(){public void selected(LiveTvData.Channel ch,LiveTvData.Programme p){if(player!=null)return;selected=ch;detailProgramme=p;updateDetail();}public void activate(LiveTvData.Channel ch,LiveTvData.Programme p){if(p==null||p.current(System.currentTimeMillis()/1000))play(ch);else upcoming(ch,p);}public void options(LiveTvData.Channel ch){selected=ch;channelOptions(ch);}public boolean history(){return VelaReplay.available(selected);}public boolean categories(){focusCategories();return true;}public void correction(LiveTvData.Channel ch){if(activity instanceof VelaHub.Owner)((VelaHub.Owner)activity).toolsGuide(ch.name);}public boolean channels(int direction){return guideMove(direction);}public void time(int direction,long cursor){moveTime(TvTimelineView.windowFor(guideStart,direction,cursor),cursor);}});timeline.rowHeight(TvTimelineView.GUIDE_ROWS_HEIGHT/VelaReading.rows(activity));put(guidePane,timeline,0,TIMELINE_TOP,1658,TvTimelineView.HEADER+TvTimelineView.GUIDE_ROWS_HEIGHT);
        timeline.summary(guideHeader);
        categoryList.setNextFocusUpId(origin.getId());
        origin.setNextFocusRightId(organizeAction.getId());organizeAction.setNextFocusLeftId(origin.getId());organizeAction.setNextFocusRightId(discoverAction.getId());discoverAction.setNextFocusLeftId(organizeAction.getId());for(View control:new View[]{origin,organizeAction,discoverAction})control.setOnKeyListener((v,k,e)->{
            if(guideMode&&k==KeyEvent.KEYCODE_DPAD_DOWN){
                // ListView's nearest child can be a different category after returning from widgets.
                if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)focusCategories();
                return true;
            }
            if(k!=KeyEvent.KEYCODE_DPAD_UP)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN)return host.header(v);
            return true;
        });
        if(startPage){
            discoverAction.setNextFocusRightId(homeGuide.getId());
            homeGuide.setNextFocusLeftId(discoverAction.getId());
            homeGuide.setNextFocusRightId(homePrevious.getId());
            homePrevious.setNextFocusLeftId(homeGuide.getId());
        }
        timeline.setNextFocusLeftId(categoryList.getId());timeline.setNextFocusUpId(origin.getId());timeline.setNextFocusDownId(timeline.getId());
        previous=button("‹",23);previous.setContentDescription(t("Página anterior","Previous page","Página anterior"));put(this,previous,1612,618,64,44);previous.setOnClickListener(v->load(page-1,true));next=button("›",23);next.setContentDescription(t("Próxima página","Next page","Página siguiente"));put(this,next,1776,618,64,44);next.setOnClickListener(v->load(page+1,true));pages=text("",17,DIM);pages.setGravity(Gravity.CENTER);put(this,pages,1676,618,100,44);
        status=text("",20,VelaTheme.SECONDARY);status.setSingleLine();status.setEllipsize(TextUtils.TruncateAt.END);
        status.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);put(this,status,962,690,878,44);
        sheet=new FrameLayout(activity);sheet.setBackgroundColor(VelaTheme.BACKGROUND);sheet.setVisibility(GONE);put(this,sheet,112,116,1790,940);
    }
    // Keep the layer order fixed, but build the channel carousel and its
    // controls only when the viewer actually uses the Channels layout.
    private void ensureChannelControls(){
        if(channelRow!=null)return;
        int cue=VelaTheme.cue(Appearance.accent(activity));
        TextView live=text(t("EM DIRETO","LIVE NOW","EN DIRECTO"),18,cue);
        live.setLetterSpacing(.11f);live.setTypeface(Ui.semibold);
        live.setSingleLine();
        int liveWidth=(int)Math.ceil(live.getPaint().measureText(live.getText().toString())*1.3f)+8;
        put(hero,live,24,0,liveWidth,36);
        View liveDot=new View(activity);liveDot.setBackground(VelaTheme.shape(cue,6));put(hero,liveDot,0,12,12,12);
        title=text(t("Sua televisão, aqui.","Your TV, right here.","Tu televisión, aquí."),60,WHITE);title.setTypeface(Ui.displaySemibold);title.setLetterSpacing(-.022f);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);title.setLineSpacing(0,.96f);put(hero,title,0,43,1078,154);
        station=text("",23,WHITE);station.setSingleLine();station.setEllipsize(TextUtils.TruncateAt.END);
        put(hero,station,liveWidth+40,0,1040-liveWidth,36);
        when=text("",24,cue);when.setSingleLine();when.setEllipsize(TextUtils.TruncateAt.END);put(hero,when,0,201,1010,38);
        heroProgress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        heroProgress.setMax(1000);
        heroProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(cue));
        heroProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(VelaTheme.RAISED));
        heroProgress.setVisibility(INVISIBLE);put(hero,heroProgress,0,253,460,5);
        nextShow=text("",21,DIM);nextShow.setSingleLine();nextShow.setEllipsize(TextUtils.TruncateAt.END);put(hero,nextShow,0,276,1010,36);
        watch=button(t("▶  Ver agora","▶  Watch now","▶  Ver ahora"),21);put(hero,watch,0,350,270,64);watch.setOnClickListener(v->play(selected));
        favorite=button("☆",27);favorite.setPadding(0,0,0,0);favorite.setContentDescription(t("Favorito","Favorite","Favorito"));put(hero,favorite,284,350,64,64);favorite.setOnClickListener(v->toggleFavorite());
        heroLogo=new LiveTvLogos.LogoView(activity,"");heroLogo.onFilm();
        heroLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);heroLogo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);put(hero,heroLogo,1200,82,284,190);
        section=text(t("Seus canais","Your channels","Tus canales"),30,WHITE);section.setTypeface(Ui.displaySemibold);section.setSingleLine();section.setEllipsize(TextUtils.TruncateAt.END);put(channelPane,section,12,0,740,44);
        emptyChannels=text("",23,DIM);emptyChannels.setFocusable(true);emptyChannels.setId(View.generateViewId());emptyChannels.setMaxLines(3);emptyChannels.setVisibility(GONE);emptyChannels.setOnFocusChangeListener((v,focused)->{if(focused)host.contentFocused(v);});put(channelPane,emptyChannels,12,88,1280,156);
        rail=new HorizontalScrollView(activity){@Override public int getSolidColor(){return BG;}};rail.setHorizontalScrollBarEnabled(false);rail.setClipToPadding(false);rail.setClipChildren(false);rail.setPadding(5,6,5,4);rail.setHorizontalFadingEdgeEnabled(true);rail.setFadingEdgeLength(64);put(channelPane,rail,0,65,1658,325);
        channelRow=new LinearLayout(activity);channelRow.setOrientation(LinearLayout.HORIZONTAL);channelRow.setClipChildren(false);rail.addView(channelRow,new HorizontalScrollView.LayoutParams(-2,310));
        watch.setNextFocusUpId(origin.getId());favorite.setNextFocusUpId(organizeAction.getId());
    }
    private TextView text(String value,int size,int color){TextView v=new TextView(activity);v.setText(value);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(color);v.setTypeface(Ui.medium);v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(false);return v;}
    private void put(FrameLayout parent,View view,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(view,p);}
    private TextView tool(String value,int size){return button(value,size,true);}
    private TextView button(String value,int size){return button(value,size,false);}
    private TextView button(String value,int size,boolean quiet){TextView v=text(value,size,WHITE);v.setId(View.generateViewId());v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setGravity(Gravity.CENTER);v.setPadding(16,0,16,0);VelaPlayerUi.control(v,false,quiet);v.setOnFocusChangeListener((view,focus)->{VelaPlayerUi.control(v,v.isSelected(),quiet);if(focus)host.contentFocused(v);});return v;}
    private void styleCategories(){for(int i=0;i<categoryList.getChildCount();i++){View view=categoryList.getChildAt(i);int index=categoryList.getFirstVisiblePosition()+i;if(!(view instanceof TextView)||index>=groups.size())continue;boolean focus=categoryList.hasFocus()&&categoryList.getSelectedItemPosition()==index;TvTimelineView.category((TextView)view,focus,groups.get(index).id.equals(group));}}
    private void save(){if(host instanceof RailDestination||displayedGroup.isEmpty()||startPage)return;SharedPreferences.Editor e=LiveTvData.prefs(activity).edit().putString("tv-group-"+LiveTvData.hash(source),displayedGroup).putInt("tv-page-"+LiveTvData.hash(source),page);if(selected!=null)e.putString("last-"+LiveTvData.hash(source),selected.id).putString("last-family-"+LiveTvData.hash(source),TvChannelNames.family(selected));e.apply();}
    void resume(){if(closed)return;boolean wantedView=!startPage&&(forceGuide||LiveTvData.guideView(activity));if(!viewApplied||guideMode!=wantedView){
            boolean changed=guideMode!=wantedView;
            guideMode=wantedView;
            focusFirstProgramme=guideMode;
            viewApplied=true;
            if(changed)host.guideMode(guideMode);
            applyView();
        }active=true;String identity=LiveTvData.source(activity);if(!source.equals(identity)){if(player!=null){player.pause();videoHost.removeView(player);player=null;}source=identity;stopRefresh();
            pickerEpoch++;if(pickerJob!=null)pickerJob.cancel(true);pendingZap=0;externalPlayback=false;
            channels=Collections.emptyList();guide=Collections.emptyMap();favorites=Collections.emptySet();
            groups.clear();allGroups.clear();guideOffset=0;selected=null;total=0;
            displayedGroup="";categoryPositions.clear();pendingPosition=null;categoryColumn=0;preferredSlot=-1;
            firstHomeCategory=startPage;main.removeCallbacks(switchCategory);categoryPending=false;
            mode=LiveTvData.mode(activity);group=startPage?FAVORITES:LiveTvData.prefs(activity).getString("tv-group-"+LiveTvData.hash(source),ALL);page=startPage?0:LiveTvData.prefs(activity).getInt("tv-page-"+LiveTvData.hash(source),0);render(false);}origin.setText((mode.equals("xtream")?"Xtream":mode.equals("antenna")?t("Antena","Antenna","Antena"):"M3U")+"  ⌄");
        VelaGuideHeader.toolbar(0,0,origin,organizeAction,discoverAction,guideMode);
        if(player!=null){player.resume();if(loading)load(page,false);}else {
            boolean enteringGuide=guideMode&&channels.isEmpty();
            if(enteringGuide){
                if(groups.isEmpty()){groups.addAll(baseGroups());syncCategories();}
                if(host.ownsFocus())focusCategories();
            }
            load(page,!enteringGuide&&!categoryList.hasFocus());
        }main.removeCallbacks(tick);tick.run();}
    void trimMemory(){
        if(player!=null)player.trimMemory();
        if(logos!=null)logos.trim();
        guideBackdrop.trimMemory();
        if(programmeArt!=null)programmeArt.trimMemory();
    }
    void enterContent(){VelaFocus.enter(guideMode?guidePane:channelPane);}
    void finishEntry(){VelaFocus.settle(guidePane);VelaFocus.settle(channelPane);}
    void pause(){finishEntry();stopRefresh();active=false;if(organizer!=null||sheet.getVisibility()==VISIBLE)closeSheet();guideBackdrop.release();save();pickerEpoch++;if(pickerJob!=null)pickerJob.cancel(true);epoch++;guideEpoch++;timelineEpoch++;guideLoading=false;if(catalogJob!=null)catalogJob.cancel(true);if(guideJob!=null)guideJob.cancel(true);if(timelineJob!=null)timelineJob.cancel(true);main.removeCallbacks(tick);main.removeCallbacks(switchCategory);categoryPending=false;if(player!=null)player.pause();if(logos!=null){logos.close();logos=null;}if(heroLogo!=null)heroLogo.setImageDrawable(null);detailLogo.setImageDrawable(null);detailLogoId="";for(ImageView i:logosOnScreen)i.setImageDrawable(null);}
    void destroy(){if(closed)return;pause();closed=true;if(player!=null){videoHost.removeView(player);player=null;}closeSheet();indexWorker.shutdownNow();io.shutdownNow();main.removeCallbacksAndMessages(null);}
    private String groupName(List<TvCatalogCache.Group> values,String id){for(TvCatalogCache.Group g:values)if(g.id.equals(id))return g.name;return "";}
    private List<TvCatalogCache.Group> baseGroups(){
        List<TvCatalogCache.Group> options=new ArrayList<>();
        options.add(new TvCatalogCache.Group(ALL,t("Todos os canais","All channels","Todos los canales"),0));
        options.add(new TvCatalogCache.Group(FAVORITES,"★ "+t("Favoritos","Favorites","Favoritos"),0));
        options.add(new TvCatalogCache.Group(TvChannelLibrary.RECENT,t("Recentes","Recent","Recientes"),0));
        return options;
    }
    private void warmStart(int token,String mode,String scope,String group,int requested,String selectedId,boolean focus){
        try{
            TvCatalogCache.Page warm=TvPlayerCatalog.warmPage(activity,mode,scope,group,requested);
            if(warm==null||warm.channels.isEmpty())return;
            Set<String> stars=mode.equals("xtream")?xtream.favoriteIds():LiveTvData.favorites(activity,scope);
            main.post(()->{
                if(!active||closed||token!=epoch||player!=null||!scope.equals(LiveTvData.source(activity)))return;
                channels=warm.channels;page=warm.page;total=warm.total;favorites=stars;
                displayedGroup=group;selected=channels.get(0);loading=false;
                for(LiveTvData.Channel item:channels)if(item.id.equals(selectedId)){selected=item;break;}
                int rows=VelaReading.rows(activity);
                guideOffset=channels.indexOf(selected)/rows*rows;
                render(focus);
            });
        }catch(Exception unavailable){/* Continue with a regular import. */}
    }
    private void load(int requested,boolean focus){load(requested,focus,null);}
    private void load(int requested,boolean focus,String returnChannel){
        if(!active||closed||requested<0)return;
        final CategoryPosition restore=pendingPosition;
        final int requestedPage=restore==null?requested:restore.page;
        final int requestedSlot=restore==null?preferredSlot:restore.column;
        final boolean homeFallback=firstHomeCategory;
        final int initialPicker=pickerEpoch;
        final boolean firstPage=player==null&&channels.isEmpty()&&returnChannel==null;
        categoryPending=false;preferredSlot=-1;if(catalogJob!=null)catalogJob.cancel(true);if(guideJob!=null)guideJob.cancel(true);if(timelineJob!=null)timelineJob.cancel(true);loading=true;catalogFailed=false;guideLoading=false;int token=++epoch;guideEpoch++;timelineEpoch++;String wantedMode=mode,wantedSource=source,wantedGroup=group,selectedId=restore!=null?restore.channel:selected==null?LiveTvData.prefs(activity).getString("last-"+LiveTvData.hash(source),""):selected.id;
        status.setText(t("Carregando canais…","Loading channels…","Cargando canales…"));if(channels.isEmpty())updateDetail();io.purge();catalogJob=io.submit(()->{try{
            if(firstPage)warmStart(token,wantedMode,wantedSource,wantedGroup,requestedPage,selectedId,focus);
            List<TvCatalogCache.Group> options=baseGroups();
            List<XtreamClient.Category> labels=wantedMode.equals("xtream")?xtream.browseCategories():null;
            Set<String> saved;if(wantedMode.equals("xtream")){for(XtreamClient.Category g:labels)options.add(new TvCatalogCache.Group("@xc:"+g.id,g.name,0));saved=xtream.favoriteIds();}else{saved=LiveTvData.favorites(activity,wantedSource);if(wantedMode.equals("m3u")){m3u.refresh(false);for(TvCatalogCache.Group g:m3u.groups())options.add(new TvCatalogCache.Group("@m3u:"+g.id,g.name,g.count));}}
            List<TvCatalogCache.Group> complete=new ArrayList<>(options);TvPersonalization personal=new TvPersonalization(activity,wantedSource);Set<String> hiddenGroups=new HashSet<>();for(TvPersonalization.Item item:personal.groups())hiddenGroups.add(item.key);options.removeIf(g->hiddenGroups.contains(g.id)&&!g.id.equals(ALL));String chosen=groupName(options,wantedGroup).isEmpty()?ALL:wantedGroup;
            // Categories stay usable while a large first-time provider import is indexed.
            main.post(()->{if(!active||closed||token!=epoch||!wantedSource.equals(LiveTvData.source(activity)))return;allGroups.clear();allGroups.addAll(complete);groups.clear();groups.addAll(options);syncCategories();});
            TvCatalogCache.Page result=TvPlayerCatalog.page(activity,wantedMode,chosen,groupName(options,chosen),"",requestedPage,m3u,labels);
            if(homeFallback&&FAVORITES.equals(chosen)&&result.total==0){
                chosen=ALL;
                result=TvPlayerCatalog.page(activity,wantedMode,ALL,groupName(options,ALL),"",0,m3u,labels);
            }
            TvCatalogCache.Page loaded=result;
            String actualGroup=chosen;main.post(()->{if(!active||closed||token!=epoch||!wantedSource.equals(LiveTvData.source(activity)))return;
            boolean warmed=firstPage&&!loading&&!channels.isEmpty();
            if(warmed&&player!=null){loadGuide();return;}
            String keep=warmed&&selected!=null?selected.id:selectedId;
            loading=false;allGroups.clear();allGroups.addAll(complete);groups.clear();groups.addAll(options);channels=loaded.channels;total=loaded.total;page=loaded.page;group=actualGroup;displayedGroup=actualGroup;pendingPosition=null;firstHomeCategory=false;
                favorites=saved;guide=Collections.emptyMap();selected=null;
                if(!channels.isEmpty()){
                    selected=channels.get(Math.min(Math.max(0,requestedSlot),channels.size()-1));
                    if(warmed||requestedSlot<0||restore!=null)
                        for(LiveTvData.Channel ch:channels)if(ch.id.equals(keep)){selected=ch;break;}
                }
                String playingId=player!=null&&externalPlayback&&player.selected!=null?player.selected.id:returnChannel;
                if(playingId!=null)for(LiveTvData.Channel ch:channels)if(ch.id.equals(playingId)){selected=ch;break;}
                guideOffset=Math.max(0,channels.indexOf(selected))/VelaReading.rows(activity)*VelaReading.rows(activity);
                syncCategories();
                if(player==null){
                    render(focus);
                    if(returnChannel!=null&&host.ownsFocus()){
                        if(guideMode&&channels.isEmpty())focusCategories();else focusChannels();
                    }
                }else if(initialPicker==pickerEpoch){
                    playerGroup=FAVORITES.equals(group)||TvChannelLibrary.RECENT.equals(group)?ALL:group;
                    setPlayerPage();
                }
                save();loadGuide();});
        }catch(Exception error){main.post(()->{if(!active||closed||token!=epoch)return;if(firstPage&&!loading&&!channels.isEmpty()){loadGuide();return;}loading=false;catalogFailed=true;status.setText(t("Não foi possível carregar. Confira a fonte em Ajustes → TV em direto.","Could not load channels. Check your source in Settings → Live TV.","No se han podido cargar los canales. Revisa la fuente en Ajustes → TV en directo."));if(channels.isEmpty())updateDetail();if(watch!=null)watch.setEnabled(false);if(cards.isEmpty()&&!guideMode&&host.ownsFocus()&&!headerFocused())origin.requestFocus();});}});
    }
    private boolean headerFocused(){return origin.hasFocus()||organizeAction.hasFocus()||discoverAction.hasFocus()||startPage&&(homeGuide.hasFocus()||homePrevious.hasFocus());}
    private void render(boolean focus){
        // Removing the focused card can move Android focus to the header before the new row exists.
        boolean focusChannelsAfterRender=focus&&!guideMode&&host.ownsFocus()&&!headerFocused();
        if(logos==null)logos=new LiveTvLogos(activity);
        logos.page();
        for(ImageView i:logosOnScreen)i.setImageDrawable(null);
        cards.clear();programmeLabels.clear();times.clear();bars.clear();
        if(channelRow!=null){channelRow.removeAllViews();heroLogo.setImageDrawable(null);}
        detailLogo.setImageDrawable(null);detailLogoId="";detailProgramme=null;
        if(guideMode){
            if(!timelineLogos.equals(logosOnScreen)){
                logosOnScreen.clear();
                logosOnScreen.addAll(timelineLogos);
            }
            loadTimeline(focus&&!headerFocused());
            return;
        }
        logosOnScreen.clear();
        timeline.removeAllViews();timelineLogos.clear();
        section.setText(group.equals(FAVORITES)?t("Seus favoritos","Your favorites","Tus favoritos"):displayGroup(groupName(groups,group)));emptyChannels.setVisibility(channels.isEmpty()?VISIBLE:GONE);emptyChannels.setText(t("Não há canais nesta categoria. Use ↑ ↓ para mudar de lista.","No channels in this category. Use ↑ ↓ to change lists.","No hay canales en esta categoría. Usa ↑ ↓ para cambiar de lista."));pages.setText((page+1)+" / "+((total+LiveTvData.PAGE_SIZE-1)/LiveTvData.PAGE_SIZE));
        updateChannelPager();
        previous.setEnabled(page>0);previous.setAlpha(page>0?1:.3f);next.setEnabled((page+1)*12<total);next.setAlpha(next.isEnabled()?1:.3f);watch.setEnabled(selected!=null);favorite.setEnabled(selected!=null);
        status.setText(channels.isEmpty()?t("Não há canais nesta seleção. Escolha outra categoria.","No channels in this selection. Choose another category.","No hay canales en esta selección. Elige otra categoría."):t("↑ ↓ Categoria   ·   OK Ver   ·   Manter OK Favorito","↑ ↓ Category   ·   OK Watch   ·   Hold OK Favorite","↑ ↓ Categoría   ·   OK Ver   ·   Mantener OK Favorito"));
        for(int index=0;index<channels.size();index++){
            LiveTvData.Channel ch=channels.get(index);FrameLayout card=new FrameLayout(activity);card.setId(View.generateViewId());card.setFocusable(true);card.setClickable(true);card.setDefaultFocusHighlightEnabled(false);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(256,304);p.rightMargin=18;channelRow.addView(card,p);cards.add(card);
            TvLogoTile tile=new TvLogoTile(activity);put(card,tile,0,0,256,172);LiveTvLogos.LogoView logo=new LiveTvLogos.LogoView(activity,TvChannelNames.display(ch.name));logo.onFilm();logo.setScaleType(ImageView.ScaleType.FIT_CENTER);put(tile,logo,42,30,172,112);logosOnScreen.add(logo);logos.load(ch,logo);
            TextView name=text((TvChannelNames.favorite(ch,favorites)?"★ ":"")+TvChannelNames.display(ch.name),23,WHITE);name.setTag("channel-name");name.setGravity(Gravity.CENTER_VERTICAL);name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);put(card,name,8,175,240,35);
            TextView programme=text("",20,VelaTheme.SECONDARY);programme.setGravity(Gravity.CENTER_VERTICAL);programme.setSingleLine();programme.setEllipsize(TextUtils.TruncateAt.END);put(card,programme,8,212,240,32);programmeLabels.add(programme);
            TextView remaining=text("",19,VelaTheme.SECONDARY);remaining.setGravity(Gravity.CENTER_VERTICAL);remaining.setSingleLine();remaining.setEllipsize(TextUtils.TruncateAt.END);put(card,remaining,8,248,240,29);times.add(remaining);
            ProgressBar progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(1000);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(VelaTheme.cue(Appearance.accent(activity))));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(VelaTheme.RAISED));put(card,progress,8,285,240,4);bars.add(progress);
            int slot=index;card.setOnFocusChangeListener((v,has)->{tile.focused(has);name.setTypeface(has?Ui.semibold:Ui.medium);name.setTextColor(has?VelaTheme.cue(Appearance.accent(activity)):WHITE);if(has){host.contentFocused(v);select(ch);card.requestRectangleOnScreen(new Rect(-18,0,274,304),true);}});card.setOnClickListener(v->play(ch));card.setOnLongClickListener(v->{selected=ch;channelOptions(ch);return true;});TvRemotePress press=new TvRemotePress(card,card::performClick,card::performLongClick);
            card.setNextFocusUpId(watch.getId());
            card.setOnKeyListener((v,key,event)->press.key(event)||cardKey(slot,key,event));
        }
        select(selected);if(focusChannelsAfterRender)focusChannels();
    }
    // Keep the 12-card pages continuous, while allowing Left at the very start to enter the sidebar.
    private boolean cardKey(int slot,int key,KeyEvent event){
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        int direction=TvTimelineView.pageDirection(key);
        if(direction!=0){
            if(event.getRepeatCount()==0)moveCardPage(direction);
        }else if(key==KeyEvent.KEYCODE_DPAD_LEFT&&slot==0){
            if(page==0)focusCategories();else moveCardPage(-1);
        }else if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&slot==cards.size()-1){
            moveCardPage(1);
        }else return false;
        consumeUp=key;
        return true;
    }
    private void moveCardPage(int direction){
        int target=page+direction;
        if(loading||target<0||target*LiveTvData.PAGE_SIZE>=total)return;
        preferredSlot=direction>0?0:LiveTvData.PAGE_SIZE-1;
        load(target,true);
    }
    private void select(LiveTvData.Channel channel){selected=channel;updateHero();if(!guideMode&&logos!=null&&channel!=null)logos.load(channel,heroLogo);}
    private static String clock(long seconds){return VelaPlayerUi.time(seconds);}
    private void updateHero(){
        if(guideMode||heroLogo==null)return;
        if(selected==null){heroProgress.setVisibility(INVISIBLE);title.setText(t("Sua televisão, aqui.","Your TV, right here.","Tu televisión, aquí."));station.setText("");when.setText("");nextShow.setText("");return;}
        long now=System.currentTimeMillis()/1000;
        LiveTvData.Guide g=guide.get(selected.id);
        LiveTvData.Programme p=g==null?null:g.current(now);
        String channel=TvChannelNames.display(selected.name);
        title.setText(p==null?channel:p.title);
        station.setText(p==null?selected.group:channel+(selected.group.isEmpty()?"":"  ·  "+selected.group));
        when.setText(p==null?t("Programação não disponível","Programme guide unavailable","Programación no disponible"):
            clock(p.start)+"–"+clock(p.end)+"   ·   "+LiveTvActivity.remainingText(p.remainingMinutes(now)));
        heroProgress.setVisibility(p==null?INVISIBLE:VISIBLE);
        if(p!=null)heroProgress.setProgress(p.progress(now));
        LiveTvData.Programme upcoming=g!=null&&g.next!=null&&g.next.start>now?g.next:null;
        nextShow.setText(upcoming==null?"":t("A seguir · ","Up next · ","A continuación · ")+clock(upcoming.start)+"  "+upcoming.title);
        if(active&&!guideMode&&player==null)VelaPlayerUi.alignTick(main,tick,p,upcoming);
        favorite.setText(TvChannelNames.favorite(selected,favorites)?"★":"☆");
    }
    private void updateProgrammes(){
        if(player!=null){updatePlayerMetadata();return;}
        long now=System.currentTimeMillis()/1000;
        if(!guideMode){
            for(int i=0;i<channels.size()&&i<programmeLabels.size();i++){
                LiveTvData.Guide g=guide.get(channels.get(i).id);
                LiveTvData.Programme p=g==null?null:g.current(now);
                String label=p==null?t("Em direto","Live","En directo"):p.title;
                String time=p==null?"":LiveTvActivity.remainingText(p.remainingMinutes(now));
                if(!label.contentEquals(programmeLabels.get(i).getText()))programmeLabels.get(i).setText(label);
                if(!time.contentEquals(times.get(i).getText()))times.get(i).setText(time);
                bars.get(i).setVisibility(p==null?INVISIBLE:VISIBLE);
                bars.get(i).setProgress(p==null?0:p.progress(now));
            }
            updateHero();
            return;
        }
        timeline.minute(now);
        if(active&&timeline.followsNow()&&guideStart!=TvTimelineView.present(now)){guideStart=TvTimelineView.present(now);loadTimeline(false);timeline.followNow(now);}
        updateDetail();}
    private void stopRefresh(){
        indexEpoch++;checkedIndexAt=-1;
        if(refreshJob!=null)refreshJob.cancel(true);
        refreshJob=null;indexWorker.purge();
    }
    private void refreshIndex(){
        if(refreshJob!=null&&!refreshJob.isDone())return;
        long now=SystemClock.elapsedRealtime();
        if(checkedIndexAt>=0&&now-checkedIndexAt<60_000)return;
        checkedIndexAt=now;
        int token=++indexEpoch;
        String scope=source;
        refreshJob=indexWorker.submit(()->{
            try{
                if(!new XmlTvGuide(activity).refresh())return;
                main.post(()->{
                    if(!active||closed||token!=indexEpoch||!scope.equals(LiveTvData.source(activity))||loading)return;
                    if(guideJob!=null)guideJob.cancel(true);
                    guideLoading=false;guideEpoch++;
                    if(guideMode&&player==null)loadTimeline(false);
                    loadGuide();
                });
            }catch(Exception unavailable){/* The last complete index stays usable. */}
        });
    }
    private Map<String,LiveTvData.Guide> readPage(String current,List<LiveTvData.Channel> snapshot,
            java.util.function.Consumer<Map<String,LiveTvData.Guide>> partial){
        return TvPlayerCatalog.cachedGuide(activity,snapshot,
            missing->current.equals("antenna")?antenna.guide(missing):m3u.guide(missing),
            current.equals("xtream")?xtream:null,partial);
    }
    private void loadGuide(){
        if(!active||closed||guideLoading)return;
        List<LiveTvData.Channel> snapshot=new ArrayList<>(channels);
        LiveTvData.Channel priority=player!=null?player.selected:selected;
        if(externalPlayback&&priority!=null&&snapshot.stream().noneMatch(ch->ch.id.equals(priority.id))){
            snapshot.clear();snapshot.add(priority);
        }
        if(snapshot.isEmpty())return;
        if(guideMode&&player==null&&guideOffset>0&&guideOffset<snapshot.size())Collections.rotate(snapshot,-guideOffset);
        if(priority!=null&&snapshot.remove(priority))snapshot.add(0,priority);
        refreshIndex();
        guideLoading=true;
        if(guideJob!=null)guideJob.cancel(true);
        int token=++guideEpoch,generation=epoch;
        String current=mode,scope=source;
        VelaAutoTune.GuideRead switches=new VelaAutoTune.GuideRead(activity,scope);
        io.purge();
        guideJob=io.submit(()->{
            Map<String,LiveTvData.Guide> result=readPage(current,snapshot,
                partial->main.post(()->applyGuide(partial,token,generation,scope,null)));
            if(!Thread.currentThread().isInterrupted())
                main.post(()->applyGuide(result,token,generation,scope,switches));
        });
    }
    private void applyGuide(Map<String,LiveTvData.Guide> result,int token,int generation,String scope,
                            VelaAutoTune.GuideRead finished){
        if(!active||closed||token!=guideEpoch||generation!=epoch||!scope.equals(LiveTvData.source(activity)))return;
        if(finished!=null){
            TvPlayerCatalog.updateSwitches(finished,scope,result);
            guideLoading=false;guideAt=SystemClock.elapsedRealtime();
        }
        if(finished==null){
            Map<String,LiveTvData.Guide> merged=new HashMap<>(guide);
            merged.putAll(result);guide=merged;
        }else guide=result;
        if(player!=null&&channels.equals(player.pickerChannels))player.channelGuide(guide);
        updateProgrammes();
        if(guideMode&&player==null&&rowsReady)showRows();
    }
    private void showRows(){
        // Reuse the visible window. A short EPG response must not re-query the tuner or restart artwork.
        Map<String,List<LiveTvData.Programme>> rows=TvPlayerCatalog.supplement(
            guideChannels,guideStart,indexedRows,guide,Collections.emptyMap());
        timeline.data(guideChannels,rows,guideStart,selected,false);
    }
    private void updateChannelPager(){
        int visibility=!guideMode&&total>LiveTvData.PAGE_SIZE?VISIBLE:GONE;
        previous.setVisibility(visibility);
        pages.setVisibility(visibility);
        next.setVisibility(visibility);
    }
    private void applyView(){
        if(!guideMode)ensureChannelControls();
        boolean moveFocus=host.ownsFocus()&&(categoryList.hasFocus()||guidePane.hasFocus()||hero.hasFocus()||channelPane.hasFocus());
        guideBackdrop.setVisibility(guideMode?VISIBLE:GONE);if(!guideMode)guideBackdrop.release();
        categoryDrawer.setVisibility(guideMode?VISIBLE:GONE);
        categoryViewport.setVisibility(guideMode?VISIBLE:GONE);
        hero.setVisibility(guideMode?GONE:VISIBLE);channelPane.setVisibility(guideMode?GONE:VISIBLE);guidePane.setVisibility(guideMode?VISIBLE:GONE);
        updateChannelPager();status.setVisibility(guideMode?GONE:VISIBLE);
        View content=guideMode?categoryList:watch;discoverAction.setNextFocusDownId(content.getId());origin.setNextFocusDownId(content.getId());organizeAction.setNextFocusDownId(content.getId());
        int rows=VelaReading.rows(activity);guideOffset=Math.max(0,channels.indexOf(selected))/rows*rows;
        if(moveFocus){
            if(guideMode){if(channels.isEmpty())focusCategories();else timeline.requestFocus();}
            else if(channels.isEmpty())emptyChannels.requestFocus();
            else watch.requestFocus();
        }
    }
    private void updateDetail(){
        if(!guideMode)return;
        detailLogo.setVisibility(selected==null?GONE:VISIBLE);
        timeline.setVisibility(channels.isEmpty()?GONE:VISIBLE);
        if(selected==null){
            guideBackdrop.show("");
            String heading,hint="";
            if(catalogFailed){
                heading=L10n.text("Unavailable");
                hint=L10n.text("Could not load channels. Check your source in Settings → Live TV.");
            }else if(loading||displayedGroup.isEmpty()){
                heading=L10n.text("Loading channels…");
            }else if(FAVORITES.equals(group)){
                heading=L10n.text("No favorites yet");
                hint=L10n.text("Hold OK on a channel to add a favorite.");
            }else if(ALL.equals(group)){
                heading=L10n.text("antenna".equals(mode)?"No tuned channels":"No channels in this selection.");
                hint=L10n.text("Choose your source");
            }else{
                heading=displayGroup(groupName(groups,group));
                hint=L10n.text("No channels in this selection. Choose another category.");
            }
            guideHeader.empty(heading,hint);
            return;
        }
        LiveTvData.Programme p=detailProgramme;
        guideBackdrop.show(active&&player==null&&p!=null?p.image:"");long now=System.currentTimeMillis()/1000;
        String name=selected==null?"":TvChannelNames.display(selected.name);
        boolean planned=p!=null&&p.start>now&&VelaAutoTune.scheduled(activity,source,selected.id,p);
        guideHeader.show(timeline,name,p,now,planned);
        String key=selected==null?"":selected.id+":"+selected.logo;
        if(!key.equals(detailLogoId)){detailLogoId=key;detailLogo.setImageDrawable(null);if(selected!=null&&logos!=null)logos.load(selected,detailLogo);}
    }
    private boolean guideMove(int direction){if(loading)return true;int rows=VelaReading.rows(activity),offset=guideOffset+direction*rows;if(offset>=0&&offset<channels.size()){guideOffset=offset;selected=channels.get(direction>0?offset:Math.min(offset+rows,channels.size())-1);loadTimeline(true);return true;}int target=page+direction;if(target>=0&&target*12<total){guideOffset=direction>0?0:(11/rows)*rows;preferredSlot=direction>0?0:11;load(target,true);return true;}return false;}
    private void showPresent(){long now=System.currentTimeMillis()/1000;guideStart=TvTimelineView.present(now);loadTimeline(true);timeline.followNow(now);}
    private void moveTime(long next,long cursor){long present=TvTimelineView.present(System.currentTimeMillis()/1000);guideStart=Math.max(present-(VelaReplay.available(selected)?TvTimelineView.HISTORY_SECONDS:0),Math.min(present+45*3600,next));loadTimeline(true);timeline.cursor(cursor);}
    private void loadTimeline(boolean focus){
        if(!active||closed||!guideMode||player!=null)return;
        if(timelineJob!=null)timelineJob.cancel(true);
        int timelineToken=++timelineEpoch;rowsReady=false;indexedRows=Collections.emptyMap();io.purge();
        int rows=VelaReading.rows(activity);
        guideOffset=Math.min(guideOffset,Math.max(0,(channels.size()-1)/rows*rows));
        List<LiveTvData.Channel> visible=channels.subList(guideOffset,Math.min(channels.size(),guideOffset+rows));
        if(logos==null)logos=new LiveTvLogos(activity);
        if(timelineLogos.size()!=visible.size()||!guideChannels.equals(visible)){
            detailLogoId="";
            detailLogo.setImageDrawable(null);
            detailProgramme=null;
            logos.page();
            guideChannels=new ArrayList<>(visible);
            // The row geometry is fixed for this timeline. Rebind the existing
            // slots after cancelling the old page, shrinking on a partial page.
            while(timelineLogos.size()>guideChannels.size()){
                ImageView old=timelineLogos.remove(timelineLogos.size()-1);
                old.setImageDrawable(null);
                timeline.removeView(old);
                logosOnScreen.remove(old);
            }
            for(int i=timelineLogos.size();i<guideChannels.size();i++){
                LiveTvLogos.LogoView logo=new LiveTvLogos.LogoView(activity,"");
                logo.onFilm();
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                put(timeline,logo,10,timeline.logoY(i),60,60);
                logosOnScreen.add(logo);
                timelineLogos.add(logo);
            }
        }
        for(int i=0;i<guideChannels.size();i++)logos.load(guideChannels.get(i),timelineLogos.get(i));
        Set<String> starred=new HashSet<>();
        for(LiveTvData.Channel c:guideChannels)if(TvChannelNames.favorite(c,favorites))starred.add(c.id);
        timeline.favorites(starred);
        timeline.data(guideChannels,Collections.emptyMap(),guideStart,selected,!guideChannels.isEmpty());
        updateDetail();
        // Initial entry and an empty category have no EPG window to query.
        if(guideChannels.isEmpty())return;
        // Categories are usable immediately. A key pressed during the first
        // catalogue read takes precedence over opening the remembered channel.
        if((focus||focusFirstProgramme)&&host.ownsFocus()&&!headerFocused())timeline.requestFocus();
        focusFirstProgramme=false;
        int generation=epoch;long from=guideStart;List<LiveTvData.Channel> snapshot=new ArrayList<>(guideChannels);
        final boolean tuner="antenna".equals(mode);VelaAutoTune.GuideRead switches=new VelaAutoTune.GuideRead(activity,source);
        timelineJob=io.submit(()->{
            Map<String,List<LiveTvData.Programme>> result=TvPlayerCatalog.window(activity,snapshot,from,Collections.emptyMap(),tuner?antenna:null);
            main.post(()->{if(!active||closed||!guideMode||generation!=epoch||timelineToken!=timelineEpoch||from!=guideStart)return;switches.apply(LiveTvData.source(activity),result,null);indexedRows=result;rowsReady=true;showRows();});
        });
    }
    private void toggleFavorite(){toggleFavorite(selected);}
    private void toggleFavorite(LiveTvData.Channel item){if(item==null)return;if(!TvChannelNames.favorite(item,favorites)&&favorites.size()>=128){status.setText(t("Máximo 128 favoritos.","Maximum 128 favorites.","Máximo 128 favoritos."));return;}try{if(mode.equals("xtream")){xtream.toggleFavorite(item);favorites=xtream.favoriteIds();}else favorites=LiveTvData.toggleFavorite(activity,source,item);favoriteFeedback(item);updateHero();updatePlayerMetadata();if(player==null&&group.equals(FAVORITES)&&!TvChannelNames.favorite(item,favorites)){int requested=Math.min(page,Math.max(0,(total-2)/12));preferredSlot=requested<page?11:Math.max(0,channels.indexOf(item));load(requested,true);}}catch(Exception unavailable){status.setText(t("Não foi possível guardar o favorito.","Could not save favorite.","No se ha podido guardar el favorito."));}}
    private void favoriteFeedback(LiveTvData.Channel item){for(int i=0;i<cards.size()&&i<channels.size();i++){TextView name=cards.get(i).findViewWithTag("channel-name");if(name!=null)name.setText((TvChannelNames.favorite(channels.get(i),favorites)?"★ ":"")+TvChannelNames.display(channels.get(i).name));}Set<String> visible=new HashSet<>();for(LiveTvData.Channel c:channels)if(TvChannelNames.favorite(c,favorites))visible.add(c.id);timeline.favorites(visible);if(player!=null)player.favorites(favorites);Toast.makeText(activity,TvChannelNames.favorite(item,favorites)?t("Adicionado aos favoritos","Added to favorites","Añadido a favoritos"):t("Removido dos favoritos","Removed from favorites","Quitado de favoritos"),Toast.LENGTH_SHORT).show();}
    private LiveTvData.Programme replayRequest;
    private void setPlayerPage(){
        player.pickerSource(FAVORITES.equals(group),TvChannelLibrary.RECENT.equals(group));
        player.channels(channels,guide,displayGroup(groupName(groups,group)),page,total);
    }
    private void play(LiveTvData.Channel ch){play(ch,false);}
    private void play(LiveTvData.Channel ch,boolean external){
        if(ch==null||(!external&&loading)||!source.equals(LiveTvData.source(activity))||!ch.playable())return;
        externalPlayback=external;
        if(!external){selected=ch;save();}
        closeSheet();if(player==null){
            // A pending guide result belongs to the browser selection, even if playback has already started.
            timelineEpoch++;
            if(timelineJob!=null)timelineJob.cancel(true);
            guideBackdrop.release();playerGroup=group.equals(FAVORITES)||group.equals(TvChannelLibrary.RECENT)?ALL:group;if(logos!=null){logos.close();logos=null;}if(heroLogo!=null)heroLogo.setImageDrawable(null);detailLogo.setImageDrawable(null);detailLogoId="";for(ImageView image:logosOnScreen)image.setImageDrawable(null);player=new LiveTvPlayer(activity,new LiveTvPlayer.Actions(){public void back(){browse();}public void zap(int direction){HomeLiveTvView.this.zap(direction);}public void channels(int page){loadPlayerChannels(page);}public void choose(LiveTvData.Channel channel){choosePlayerChannel(channel,false);}public void reselect(LiveTvData.Channel channel){choosePlayerChannel(channel,true);}public void favorite(LiveTvData.Channel channel){toggleFavorite(channel);}public void channels(int page,boolean favorites){loadPlayerChannels(page,favorites);}public void previous(){previousChannel();}public void started(LiveTvData.Channel channel){String scope=source;new TvPersonalization(activity,scope).played(TvChannelLibrary.key(channel),TvChannelNames.display(channel.name));io.submit(()->{try{TvChannelLibrary.remember(activity,scope,channel);}catch(Exception ignored){}});}});videoHost.addView(player,new FrameLayout.LayoutParams(-1,-1));}pickerEpoch++;if(pickerJob!=null)pickerJob.cancel(true);setPlayerPage();if(replayRequest!=null){LiveTvData.Programme recording=replayRequest;replayRequest=null;try{player.selectReplay(ch,recording,VelaReplay.url(activity,ch,recording,System.currentTimeMillis()/1000));}catch(Exception unavailable){browse();Toast.makeText(activity,L10n.text("This source cannot play that programme."),Toast.LENGTH_SHORT).show();return;}}else player.select(ch);updatePlayerMetadata();player.resume();}
    private void zap(int direction){
        if(player==null||loading||channels.isEmpty())return;
        int current=channels.indexOf(selected);
        if(externalPlayback){
            current=-1;
            for(int i=0;i<channels.size();i++)if(channels.get(i).id.equals(player.selected.id)){current=i;break;}
            if(current<0){play(channels.get(direction>0?0:channels.size()-1));return;}
        }
        int index=current+direction;
        if(index>=0&&index<channels.size()){play(channels.get(index));return;}
        if(total>channels.size()){
            int last=(total-1)/LiveTvData.PAGE_SIZE;
            int requested=page+direction;
            if(requested<0)requested=last;else if(requested>last)requested=0;
            pendingZap=direction;
            player.pickerSource(FAVORITES.equals(group),TvChannelLibrary.RECENT.equals(group));
            loadPlayerChannels(requested,player.pickerFavorites);
        }else play(channels.get(direction>0?0:channels.size()-1));
    }
    private void updatePlayerMetadata(){
        if(player==null||player.selected==null)return;
        player.favorites(favorites);
        long now=System.currentTimeMillis()/1000;
        LiveTvData.Guide g=guide.get(player.selected.id);
        LiveTvData.Programme on=g==null?null:g.current(now),next=g==null?null:g.next;
        player.metadata(on,next);
        if(active)VelaPlayerUi.alignTick(main,tick,on,next);
        if(g!=null&&g.next!=null&&g.next.start<=now&&!guideLoading&&SystemClock.elapsedRealtime()-guideAt>=15000)loadGuide();
    }
    private void choosePlayerChannel(LiveTvData.Channel channel,boolean alreadyPlaying){
        if(player==null||!source.equals(LiveTvData.source(activity)))return;
        String chosen=player.pickerRecent?TvChannelLibrary.RECENT:player.pickerFavorites?FAVORITES:playerGroup;
        boolean reuse=!loading&&!externalPlayback&&chosen.equals(group)
                &&TvPlayerCatalog.canKeepGuide(player,channel,channels,guide,page,total,guideAt,guideLoading);
        if(!reuse){
            rememberCategoryPosition();
            group=chosen;
            epoch++;guideEpoch++;timelineEpoch++;
            if(catalogJob!=null)catalogJob.cancel(true);
            if(guideJob!=null)guideJob.cancel(true);
            if(timelineJob!=null)timelineJob.cancel(true);
            loading=false;guideLoading=false;
            channels=new ArrayList<>(player.pickerChannels);
            guide=new HashMap<>(player.pickerGuide);
            page=player.pickerPage;total=player.pickerTotal;displayedGroup=group;pendingPosition=null;firstHomeCategory=false;
            syncCategories();
        }
        int rows=VelaReading.rows(activity);
        guideOffset=Math.max(0,channels.indexOf(channel))/rows*rows;
        if(alreadyPlaying){
            pickerEpoch++;if(pickerJob!=null)pickerJob.cancel(true);
            externalPlayback=false;selected=channel;
            save();updatePlayerMetadata();
        }else play(channel);
        if(!reuse)loadGuide();
    }
    private void loadPlayerChannels(int requested){loadPlayerChannels(requested,player!=null&&player.pickerFavorites);}
    private void loadPlayerChannels(int requested,boolean onlyFavorites){
        if(!active||closed||player==null)return;if(pickerJob!=null)pickerJob.cancel(true);int token=++pickerEpoch,zap=pendingZap;pendingZap=0;LiveTvPlayer target=player;String wantedSource=source,wantedMode=mode,wantedGroup=player.pickerRecent?TvChannelLibrary.RECENT:onlyFavorites?FAVORITES:playerGroup,label=displayGroup(groupName(groups,player.pickerRecent?TvChannelLibrary.RECENT:onlyFavorites?FAVORITES:playerGroup));
        VelaAutoTune.GuideRead switches=new VelaAutoTune.GuideRead(activity,source);
        pickerJob=io.submit(()->{try{TvCatalogCache.Page result=TvPlayerCatalog.page(activity,wantedMode,wantedGroup,label,"",requested);main.post(()->{if(active&&!closed&&token==pickerEpoch&&player==target&&wantedSource.equals(LiveTvData.source(activity))){target.channels(result.channels,Collections.emptyMap(),label,result.page,result.total);if(zap!=0&&!result.channels.isEmpty())choosePlayerChannel(result.channels.get(zap>0?0:result.channels.size()-1),false);}});
            // choosePlayerChannel already starts a guide read with the new channel first.
            if(zap!=0||Thread.currentThread().isInterrupted())return;
            Map<String,LiveTvData.Guide> programmes=readPage(wantedMode,result.channels,
                partial->main.post(()->{
                    if(active&&!closed&&token==pickerEpoch&&player==target&&wantedSource.equals(LiveTvData.source(activity)))
                        target.channelGuide(partial);
                }));main.post(()->{if(active&&!closed&&token==pickerEpoch&&player==target&&wantedSource.equals(LiveTvData.source(activity))){TvPlayerCatalog.updateSwitches(switches,wantedSource,programmes);target.channelGuide(programmes);}});}catch(Exception unavailable){main.post(()->{if(active&&!closed&&token==pickerEpoch&&player==target)target.channelError();});}});
    }
    private void browse(){
        pickerEpoch++;if(pickerJob!=null)pickerJob.cancel(true);
        String returnChannel=player!=null&&player.selected!=null?player.selected.id:"";
        if(player!=null){player.pause();videoHost.removeView(player);player=null;}
        externalPlayback=false;
        if(!source.equals(LiveTvData.source(activity))){resume();return;}
        load(page,true,returnChannel);
    }
    private void openSheet(){sheet.setBackgroundColor(VelaTheme.BACKGROUND);if(programmeArt!=null){programmeArt.close();programmeArt=null;}host.modal(true);sheet.removeAllViews();sheet.setVisibility(VISIBLE);}
    private void closeSheet(){if(programmeArt!=null){programmeArt.close();programmeArt=null;}if(organizer!=null){organizer.close();organizer=null;organizerChrome(false);}if(sheet.getVisibility()==VISIBLE){sheet.setVisibility(GONE);sheet.removeAllViews();host.modal(false);updateDetail();}}
    private String displayGroup(String value){return value.replaceFirst("(?i)^ES\\s*[|:]\\s*","");}
    private int categoryIndex(){for(int i=0;i<groups.size();i++)if(groups.get(i).id.equals(group))return i;return 0;}
    private void syncCategories(){
        categoryAdapter.notifyDataSetChanged();
        int index=categoryIndex();
        if(index<groups.size())timeline.categoryLabel(displayGroup(groups.get(index).name));
        categoryList.setItemChecked(index,true);
        if(index<categoryList.getFirstVisiblePosition()||index>categoryList.getLastVisiblePosition())categoryList.setSelection(index);
    }
    private void focusCategories(){
        if(!guideMode){host.focusNavigation();return;}
        if(categoryList.isInTouchMode())categoryList.requestFocusFromTouch();
        else categoryList.requestFocus();
        categoryList.setSelection(categoryIndex());
    }
    private void rememberCategoryPosition(){
        int column=channels.indexOf(selected);
        if(column>=0&&!displayedGroup.isEmpty()){
            categoryPositions.put(displayedGroup,new CategoryPosition(page,column,selected.id));
            categoryColumn=column;
        }
    }
    private void chooseCategory(int index,boolean preserveColumn){
        if(index<0||index>=groups.size())return;if(groups.get(index).id.equals(group)){if(!loading)focusChannels();return;}
        rememberCategoryPosition();
        group=groups.get(index).id;
        pendingPosition=preserveColumn?categoryPositions.get(group):null;
        if(pendingPosition==null)pendingPosition=new CategoryPosition(0,preserveColumn?categoryColumn:0,"");
        firstHomeCategory=false;guideOffset=0;loading=true;categoryPending=true;epoch++;guideEpoch++;timelineEpoch++;
        if(catalogJob!=null)catalogJob.cancel(true);if(guideJob!=null)guideJob.cancel(true);if(timelineJob!=null)timelineJob.cancel(true);syncCategories();status.setText(t("Carregando ","Loading ","Cargando ")+displayGroup(groupName(groups,group))+"…");
        main.removeCallbacks(switchCategory);main.postDelayed(switchCategory,120);
    }
    private void organizerChrome(boolean open){
        sheet.setBackgroundColor(open?Color.TRANSPARENT:0xFF101219);
        for(View view:new View[]{origin,organizeAction,discoverAction,hero,channelPane,guidePane,guideBackdrop,categoryDrawer,previous,next,pages,status})view.setVisibility(open?INVISIBLE:VISIBLE);
        if(!open)applyView();
    }
    private void organize(){
        if(loading||closed||organizer!=null)return;openSheet();organizerChrome(true);String scope=source,currentMode=mode;LiveTvData.Channel current=selected;List<TvCatalogCache.Group> categories=new ArrayList<>(allGroups);TvPersonalization personal=new TvPersonalization(activity,scope);
        organizer=new TvChannelOrganizer(activity,new TvChannelOrganizer.Provider(){
            public List<TvPersonalization.Item> items(int tab)throws Exception{if(tab==0)return TvChannelLibrary.favoriteItems(activity,currentMode,scope);if(tab==1)return personal.hidden();List<TvPersonalization.Item> out=new ArrayList<>();if(tab==2){for(TvCatalogCache.Group g:categories)if(!g.id.equals(ALL))out.add(new TvPersonalization.Item(g.id,displayGroup(g.name),personal.groupHidden(g.id)));}else for(LiveTvData.Channel c:TvChannelLibrary.recent(activity,scope))out.add(new TvPersonalization.Item(TvChannelLibrary.key(c),TvChannelNames.display(c.name)));return out;}
            public void activate(int tab,String key)throws Exception{if(tab==1){if(key.equals("@selected")){if(current!=null&&!personal.hide(TvChannelLibrary.key(current),TvChannelNames.display(current.name),true))throw new IllegalStateException();}else personal.hide(key,"",false);}else if(tab==2){String label=groupName(categories,key);if(!personal.hideGroup(key,label,!personal.groupHidden(key)))throw new IllegalStateException();}else if(tab==3){for(LiveTvData.Channel c:TvChannelLibrary.recent(activity,scope))if(TvChannelLibrary.key(c).equals(key)){main.post(()->playRecent(c));break;}}}
            public String selectedLabel(){return current==null?"":TvChannelNames.display(current.name);}public void order(List<String> keys){personal.order(keys);}public void clearRecent(){TvChannelLibrary.clearRecent(activity,scope);}public void close(){closeSheet();load(page,true);}
        });put(sheet,organizer,0,0,1790,940);
    }
    private void playRecent(LiveTvData.Channel ch){openExternal(ch,true);}
    void openSearch(LiveTvData.Channel ch){openExternal(ch,false);}
    private void openExternal(LiveTvData.Channel ch,boolean recent){
        if(!active||closed||ch==null||!ch.playable()||!source.equals(LiveTvData.source(activity)))return;
        main.removeCallbacks(switchCategory);
        if(recent){
            rememberCategoryPosition();
            group=TvChannelLibrary.RECENT;
            pendingPosition=new CategoryPosition(0,0,ch.id);
            page=0;
        }
        if(!group.equals(displayedGroup)){
            channels=Collections.emptyList();total=0;guideOffset=0;selected=null;guide=Collections.emptyMap();displayedGroup="";
        }
        playerGroup=FAVORITES.equals(group)||TvChannelLibrary.RECENT.equals(group)?ALL:group;
        play(ch,true);
        load(page,false);
    }
    private void previousChannel(){recentChannel(true);}
    private void recentChannel(boolean skipCurrent){
        LiveTvData.Channel currentChannel=player!=null?player.selected:selected;
        if(source.isEmpty()||skipCurrent&&currentChannel==null)return;
        String scope=source,current=skipCurrent?TvChannelLibrary.key(currentChannel):"";
        int browsing=epoch,watching=pickerEpoch;
        io.submit(()->{
            LiveTvData.Channel previous=null;
            for(LiveTvData.Channel ch:TvChannelLibrary.recent(activity,scope)){
                if(!TvChannelLibrary.key(ch).equals(current)){previous=ch;break;}
            }
            LiveTvData.Channel result=previous;
            main.post(()->{
                if(!active||closed||browsing!=epoch||watching!=pickerEpoch||!scope.equals(LiveTvData.source(activity)))return;
                if(result!=null)playRecent(result);
                else Toast.makeText(activity,t("Sem canal anterior","No previous channel","No hay canal anterior"),Toast.LENGTH_SHORT).show();
            });
        });
    }
    private boolean pickingSource(){
        return sheet.getVisibility()==VISIBLE&&sheet.getChildAt(0) instanceof VelaGuideHeader.Menu;
    }
    private void sourcePicker(){
        openSheet();sheet.setBackground(null);
        int selected="xtream".equals(mode)?1:"antenna".equals(mode)?2:0;
        VelaGuideHeader.Menu choices=new VelaGuideHeader.Menu(activity,L10n.text("Your television"),selected);
        put(sheet,choices,0,0,1790,940);
        choices.item(0,"M3U",VelaTheme.Mark.PLAYLIST,()->selectSource("m3u"));
        choices.item(1,"Xtream",VelaTheme.Mark.SERVER,()->selectSource("xtream"));
        choices.item(2,L10n.text("Antenna"),VelaTheme.Mark.TELEVISION,()->selectSource("antenna"));
        choices.focusChoice();
    }
    private void selectSource(String choice){
        closeSheet();
        origin.requestFocus();
        if("xtream".equals(choice)&&!xtream.connected()){
            activity.startActivity(new Intent(activity,XtreamLinkActivity.class));return;
        }
        if(choice.equals(mode))return;
        save();LiveTvData.select(activity,choice);source="";resume();
    }
    private void channelOptions(LiveTvData.Channel ch){LiveTvData.Programme p=detailProgramme;LiveTvData.Guide g=guide.get(ch.id);if(p==null&&g!=null)p=g.current(System.currentTimeMillis()/1000);VelaShows.Airing airing=p==null?null:new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,source,TvChannelLibrary.key(ch));if(activity instanceof VelaHub.Owner)((VelaHub.Owner)activity).channelOptions(ch.name,()->{selected=ch;toggleFavorite();},airing);else{selected=ch;toggleFavorite();}}
    private void upcoming(LiveTvData.Channel ch,LiveTvData.Programme p){openSheet();VelaContentDetails card=new VelaContentDetails(activity,p.title,TvChannelNames.display(ch.name)+" · "+clock(p.start)+"–"+clock(p.end)+" · "+(p.end<=System.currentTimeMillis()/1000?L10n.text("Ended"):L10n.text("Upcoming")),p.description,-1);String artwork=VelaProgrammeArt.url(p.image.isEmpty()?ch.logo:p.image);card.broadcast(!artwork.isEmpty());if(p.image.isEmpty())card.image.setPadding(34,24,34,24);sheet.removeAllViews();sheet.setBackground(VelaContentDetails.programmeScrim());put(sheet,card,200,120,1390,660);if(!artwork.isEmpty()){programmeArt=new VelaProgrammeArt(activity,sheet);programmeArt.bind(card.image,artwork);}VelaAutoTune.action(card,activity,source,ch.id,TvChannelNames.display(ch.name),p);TextView watch=card.action(L10n.text("Watch channel live"),"",()->play(ch));card.action(VelaShows.follows(activity,p.title)?L10n.text("✓ Stop following"):L10n.text("+ Follow programme"),"",()->{VelaShows.toggle(activity,p.title);VelaShows.remember(activity,Arrays.asList(new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,source,TvChannelLibrary.key(ch))));upcoming(ch,p);});VelaShows.Airing airing=new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,source,TvChannelLibrary.key(ch));card.action(VelaWatchlist.contains(activity,VelaWatchlist.airingId(airing))?L10n.text("Remove from Watch later"):L10n.text("Save for later"),"",()->{try{VelaWatchlist.toggle(activity,VelaWatchlist.airing(airing));upcoming(ch,p);}catch(Exception error){Toast.makeText(activity,L10n.text("Could not save this item."),0).show();}});if(VelaReplay.supports(ch,p,System.currentTimeMillis()/1000))card.action(L10n.text("Watch past programme"),"",()->{replayRequest=p;play(ch);});card.action(L10n.text("Back to guide"),"",()->{closeSheet();timeline.requestFocus();});if(p.start>System.currentTimeMillis()/1000)card.actions.getChildAt(0).requestFocus();else watch.requestFocus();}
    boolean onKey(KeyEvent event){
        int key=event.getKeyCode();
        if(event.getAction()==KeyEvent.ACTION_DOWN)focusFirstProgramme=false;
        if(player!=null&&player.pairedKey(key)){if(event.getAction()==KeyEvent.ACTION_UP&&key==consumeUp)consumeUp=-1;return player.key(event);}if(event.getAction()==KeyEvent.ACTION_UP&&key==consumeUp){consumeUp=-1;return true;}if(player!=null){boolean handled=player.key(event);if(handled&&event.getAction()==KeyEvent.ACTION_DOWN)consumeUp=key;return handled;}if(sheet.getVisibility()==VISIBLE){if(organizer!=null&&key==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP)organizer.back();return true;}if(key==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP){boolean menu=pickingSource();closeSheet();if(menu)origin.requestFocus();else if(guideMode)timeline.requestFocus();else focusChannels();}return true;}return false;}
        if(guideMode&&key==KeyEvent.KEYCODE_BACK&&event.getAction()==KeyEvent.ACTION_DOWN){
            if(consumeUp==key)return true;
            if(categoryList.hasFocus()&&!channels.isEmpty()&&!loading){
                if(event.getRepeatCount()==0)timeline.requestFocus();
                consumeUp=key;return true;
            }
            if(event.getRepeatCount()==0&&timeline.backToLive(this::showPresent)){consumeUp=key;return true;}
        }
        if(key==KeyEvent.KEYCODE_MENU){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)organize();return true;}View focused=activity.getCurrentFocus();if(!guideMode&&event.getAction()==KeyEvent.ACTION_DOWN&&(cards.contains(focused)||focused==emptyChannels)&&(key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_UP)){int direction=key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1;int target=categoryIndex()+direction;if(target>=0&&target<groups.size())chooseCategory(target,true);else if(direction<0)watch.requestFocus();consumeUp=key;return true;}if(key==KeyEvent.KEYCODE_DPAD_LEFT&&event.getAction()==KeyEvent.ACTION_DOWN&&((!guideMode&&activity.getCurrentFocus()==watch)||activity.getCurrentFocus()==origin||activity.getCurrentFocus()==categoryList)){host.focusNavigation();return true;}return false;}
    void focusContent(){
        if(guideMode&&(channels.isEmpty()||!timeline.requestFocus()))focusCategories();
        else if(!guideMode)focusChannels();
    }
    private void focusChannels(){if(guideMode){if(!channels.isEmpty()&&!loading)timeline.requestFocus();}else if(!cards.isEmpty())cards.get(Math.max(0,channels.indexOf(selected))).requestFocus();else emptyChannels.requestFocus();}
}
