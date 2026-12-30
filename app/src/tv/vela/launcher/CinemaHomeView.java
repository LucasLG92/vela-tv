package tv.vela.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** A cinematic home with a floating sidebar. Only focus transitions animate. */
final class CinemaHomeView extends FrameLayout {
    private static final int BG=VelaTheme.BACKGROUND, WHITE=VelaTheme.WHITE, DIM=VelaTheme.SECONDARY;
    private static final int NIGHT_ACTION_Y=454, NIGHT_META_Y=280, LIBRARY_ACTION_Y=448;
    private static final int HOME_HEADING_Y=48, POSTER_COPY_OFFSET=32, ROW_LABEL_CENTER=28;
    private static final int NIGHT_TOP=566, POSTER_TOP=542;
    private static final int[] NIGHT_POSTER_WIDTH={196,230,246}, QUEUE_POSTER_WIDTH={186,216,232};
    private static final android.animation.TimeInterpolator EASE=new android.view.animation.DecelerateInterpolator(1.5f);
    private final Activity activity;
    private final FrameLayout stage,wallpaper,surface,sharedHeader,overlay;private final VelaNavigation.Capsule sidebar;private final View pageBackdrop;private VelaHub toolsLayer;private CharSequence toolsHeading;private final Map<View,Integer> toolsHidden=new IdentityHashMap<>();
    private final View scrim,backdropShade,backdropLeft,backdropBottom;
    private final LinearLayout sidebarCaption;
    private final TextView captionTitle,captionDetail;
    private final ImageView captionService;
    private final ProgressBar captionProgress;
    private VelaSeriesPreview seriesPreview;
    private VelaMoviePreview moviePreview;
    private CinemaImages.Request seriesLogo;
    private PlexClient.Film seriesFilm;
    private boolean borrowedBackdrop;
    private final GradientDrawable menuShade=VelaNavigation.shade(), sectionShade=VelaTheme.canvas();
    private final GradientDrawable cinemaShade=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xC5090A0C,0x64090A0C,0x21090A0C,0x09090A0C});
    private final ImageView backdrop,titleLogo,providerMark;
    private boolean nightHome,sectionArtwork,compactHero;
    // The leading resume row is the hero. All remaining shelves keep normal poster indices.
    private final List<PlexClient.Film> resumeQueue=new ArrayList<>();
    private int resumeIndex;
    private VelaResumeStrip resumeStrip;
    // Preserve the detour to Continue watching until the viewer picks another item.
    private int queueReturnId=View.NO_ID;
    private String resumeHeading="";
    private CharSequence returnHeading;
    private static final int QUEUE_TOP=648, QUEUE_ACTION=538;
    private boolean queueHero(){return nightHome&&!compactHero&&!resumeQueue.isEmpty();}
    private final TextView remainingTime;
    private final ProgressBar heroProgress;
    private final Drawable playArrow;
    private final FrameLayout account;
    private final ImageView accountIcon;
    private final TextView accountTitle,accountInitial;
    private final TextView pageTitle,title,meta,summary,rowNote,connection,play,link,serverLabel;
    private TextView reorderHint;
    private final HomeStatusView headerStatus;
    private final TextView updateHint,libraryApps;
    private FrameLayout firstHome;
    private TextView firstTelevision;
    private int firstAppId=View.NO_ID;
    private Set<String> firstHidden=Collections.emptySet();
    private final Updates.Listener updateListener=()->updateAvailable();
    private TextView libraryChooser,pagePrevious,pageNext,pageStatus,catalogFilter,catalogSort;
    private CatalogFilterSheet filterSheet;
    private CatalogFilters.Query catalogQuery=new CatalogFilters.Query();
    private final Map<String,CatalogFilters.Query> catalogQueries=new HashMap<>();
    private final FrameLayout pager;
    private TextView[] catalogControls;
    private TextView lastCatalogControl;
    private int catalogCardId=View.NO_ID;
    private final ScrollView shelvesScroll;
    private final LinearLayout shelfList;
    private FrameLayout shortcutMenu;
    private TextView shortcutTitle,shortcutMove,shortcutRemove;
    private final ScrollView appScroll;
    private final FrameLayout appPanel;
    private InstalledAppsGrid installedApps;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Visuals.worker(1);
    private final LibraryClient plex,homeLibrary;
    private final Map<String,List<PlexClient.Film>> homeRows=new LinkedHashMap<>();
    private android.animation.ValueAnimator shelfMotion;private int shelfTarget=-1;
    private final CinemaImages images;
    private final ArrayList<FrameLayout> sideButtons=new ArrayList<>();
    private final ArrayList<TextView> sideLabels=new ArrayList<>();
    private final ArrayList<ImageView> sideIcons=new ArrayList<>();
    private final ArrayList<FrameLayout> appButtons=new ArrayList<>();
    private final ArrayList<TextView> appLabels=new ArrayList<>();
    private final ArrayList<ImageView> appIcons=new ArrayList<>();
    private String[] sidePackages;
    private boolean[] availableApps;
    private String[] reorderOriginal;
    private int reorderSlot=-1;
    private boolean confirmHeld,consumeConfirmUp,reorderConfirmArmed;
    private String menuPackage;
    private String[] menuSnapshot;
    private int menuAction;
    private boolean menuConfirmArmed;
    private boolean watchedBusy;
    private TextView watchedStatus,watchedMark;private TextView detailsButton;private Future<?> detailWork,collectionWork;private CinemaImages.Request detailImage;private int detailGeneration,collectionGeneration;private VelaContentDetails detailSheet;private CharSequence detailHeading;private final Map<LibraryCollection,List<PlexClient.Film>> collectionRows=new LinkedHashMap<>();private String collectionSignature="";private long collectionAt;
    private final ArrayList<View> cards=new ArrayList<>();
    private final ArrayList<ImageView> posterImages=new ArrayList<>();
    private final ArrayList<PlexClient.Film> posterFilms=new ArrayList<>();
    private final ArrayList<CinemaImages.Request> posterRequests=new ArrayList<>();
    private final ArrayList<HorizontalScrollView> posterRails=new ArrayList<>();
    private final ArrayList<Shelf> shelves=new ArrayList<>();
    private List<PlexClient.Section> catalogSections=Collections.emptyList();
    private PlexClient.Section catalogSection;
    private PlexClient.LibraryPage catalogPage;
    private final CatalogFilters.PageHistory catalogHistory=new CatalogFilters.PageHistory();
    private Future<?> catalogWork;
    private int catalogGeneration,requestedOffset;
    private String requestedSection="";
    private boolean catalogLoading,catalogError;
    private CinemaImages.Request heroRequest,logoRequest,avatarRequest;
    private String accountImageKey="",accountRequestKey="";
    private int accountGeneration;
    private Runnable heroLoad;
    private boolean artReleased=true,libraryDirty;
    private final TextView synopsis;
    private boolean comfortable,cinemaEnabled,quiet;
    private int previewGeneration;
    private boolean previewVisible;
    private Runnable contextJob;
    private final Runnable idleCinema=this::enterCinema;
    private final Runnable synopsisJob=this::showSynopsis;
    private final Map<PlexClient.Film,List<View>> duplicates=new IdentityHashMap<>();
    private PlexClient.Film hiddenCard;
    private boolean postersScheduled;
    private final Runnable visiblePosters=()->{postersScheduled=false;loadVisiblePosters();};
    private final Bitmap[] brandBitmaps=new Bitmap[2];
    private List<PlexClient.Film> films=new ArrayList<>(),youtube=new ArrayList<>(),watchNext=new ArrayList<>();
    private int watchGeneration;
    private PlexClient.Film selected;
    private View lastContent,overlayReturn;
    // Keep only identifiers across section changes. A rebuilt shelf may have a different order.
    private static final class Position {
        final String source,key;
        final boolean continuing;
        final int index;
        Position(PlexClient.Film film,int index){
            source=film.packageName;key=film.key;continuing=film.continuing;this.index=index;
        }
        boolean matches(PlexClient.Film film){
            return key!=null&&!key.isEmpty()&&key.equals(film.key)
                    &&Objects.equals(source,film.packageName)&&continuing==film.continuing;
        }
        int find(List<PlexClient.Film> films){
            if(index<films.size()&&matches(films.get(index)))return index;
            for(int i=0;i<films.size();i++)if(matches(films.get(i)))return i;
            return -1;
        }
    }
    private Position homePoster,homeResume;
    private void rememberHome(){
        if(filter!=0||livePage||panels!=null)return;
        int index=cards.indexOf(lastContent);
        homePoster=index<0?null:new Position(posterFilms.get(index),index);
        homeResume=resumeQueue.isEmpty()?null:new Position(resumeQueue.get(resumeIndex),resumeIndex);
    }
    private void focusSection(boolean entering){
        int index=filter==0&&homePoster!=null?homePoster.find(posterFilms):-1;
        if(index<0||!cards.get(index).requestFocus())focusPrimary();
        // Restoring a poster is an entry, not a second move down from Play.
        VelaFocus.settle(shelvesScroll);
        if(entering&&!sidebarOpen)VelaFocus.enter(surface);
    }
    private FrameLayout detailCanvas;
    private Bitmap heroBitmap;
    private boolean cleanPosters;
    private VelaPosterCard.Action posterAction;
    private int posterTop;
    private int backdropKind=-1;
    private static final int[][] SHADES={
        {BG,BG,0xEA090A0D,0xA7090A0D,0x39090A0D,0x00090A0D},
        {BG,BG,0xF4090A0D,0xC7090A0D,0x68090A0D,0x00090A0D},
        {BG,BG,0xE9090A0D,0x94090A0D,0x31090A0D,0x00090A0D}
    };
    private boolean active,loading,closed,sidebarOpen;
    private int filter,imageGeneration,posterGeneration;
    private HomeLiveTvView liveTv;
    private boolean livePage;
    private HomeScreenHost panels;
    private boolean panelReturnLive,liveHome,panelReturnLiveHome,liveGuide;
    private long refreshedAt;
    private String displayedServer="";
    private String heroKey="",heroArtPath="",heroServer="";
    private boolean heroCinematic;
    private String appearanceKey="";
    private final Runnable tick=new Runnable(){@Override public void run(){
        if(closed||!((HomeActivity)activity).foreground())return;
        // Rendering can cross the minute boundary. Queue the next tick first.
        main.postDelayed(this,60_000-System.currentTimeMillis()%60_000);
        if(headerStatus.getVisibility()==VISIBLE)headerStatus.updateClock();
        if(active&&plex.connected()&&SystemClock.elapsedRealtime()-refreshedAt>300_000){
            loadCollections();
            refresh();
        }
    }};

    CinemaHomeView(Activity activity){
        super(activity);this.activity=activity;plex=new LibraryClient(activity);homeLibrary=plex.home(VelaLayout.source(activity));images=new CinemaImages(activity,plex);
        setBackgroundColor(BG);setClipChildren(false);
        stage=new FrameLayout(activity);stage.setClipChildren(false);addView(stage,new LayoutParams(1920,1080));
        wallpaper=new FrameLayout(activity);stage.addView(wallpaper,new LayoutParams(1920,1080));
        pageBackdrop=new View(activity);pageBackdrop.setBackground(VelaTheme.canvas());pageBackdrop.setVisibility(INVISIBLE);stage.addView(pageBackdrop,new LayoutParams(1920,1080));
        surface=new FrameLayout(activity);surface.setClipChildren(false);stage.addView(surface,new LayoutParams(1920,1080));
        sharedHeader=new FrameLayout(activity);stage.addView(sharedHeader,new LayoutParams(1920,1080));
        backdrop=new ImageView(activity);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);backdrop.setCropToPadding(true);place(wallpaper,backdrop,96,0,1824,1080);
        backdropLeft=new View(activity);backdropLeft.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,SHADES[0]));place(wallpaper,backdropLeft,96,0,1440,1080);
        backdropBottom=new View(activity);backdropBottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00090A0D,0x57090A0D,0xCE090A0D,BG}));place(wallpaper,backdropBottom,96,535,1824,545);
        backdropShade=new View(activity);backdropShade.setBackgroundColor(BG);place(wallpaper,backdropShade,96,0,1824,1080);
        View top=new View(activity);top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xDF090A0D,0x00090A0D}));place(wallpaper,top,96,0,1824,240);
        // The header stays attached across library, guide and panel changes.
        pageTitle=text(L10n.text("Home"),41,WHITE,Ui.displaySemibold);place(sharedHeader,pageTitle,190,50,552,60);
        pageTitle.setSingleLine();pageTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headerStatus=new HomeStatusView(activity);place(sharedHeader,headerStatus,800,42,1040,72);
        updateHint=text("",17,DIM,Ui.medium);updateHint.setSingleLine();updateHint.setEllipsize(android.text.TextUtils.TruncateAt.END);updateHint.setVisibility(GONE);place(sharedHeader,updateHint,194,104,540,22);
        providerMark=new ImageView(activity);providerMark.setScaleType(ImageView.ScaleType.FIT_CENTER);providerMark.setImageDrawable(brand(0));place(providerMark,194,218,80,38);
        connection=text(L10n.text("Your library"),17,0xFFD2D2DC,Ui.medium);connection.setSingleLine();connection.setEllipsize(android.text.TextUtils.TruncateAt.END);place(connection,292,218,700,38);
        title=text(L10n.text("Your cinema starts here."),54,WHITE,Ui.displaySemibold);title.setLetterSpacing(-.032f);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setLineSpacing(0,.95f);place(title,190,280,860,136);
        titleLogo=new ImageView(activity);titleLogo.setScaleType(ImageView.ScaleType.FIT_START);titleLogo.setVisibility(GONE);place(titleLogo,194,280,650,136);
        meta=text("Plex · Jellyfin · YouTube · Prime Video",23,VelaTheme.SECONDARY,Ui.medium);meta.setSingleLine();meta.setEllipsize(android.text.TextUtils.TruncateAt.END);place(meta,194,426,800,34);
        synopsis=text("",26,0xFFE0E1E2,Ui.regular);
        synopsis.setMaxLines(2);synopsis.setEllipsize(android.text.TextUtils.TruncateAt.END);
        synopsis.setLineSpacing(4,1);synopsis.setGravity(Gravity.TOP);
        synopsis.setVisibility(GONE);place(synopsis,194,340,772,88);
        summary=text(L10n.text("Connect Plex to discover your library."),21,0xFFE1E1E6,Ui.regular);summary.setMaxLines(2);summary.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.setLineSpacing(5,1);place(summary,194,470,760,70);
        play=button(L10n.text("Open Plex"),22);play.setSingleLine();play.setEllipsize(android.text.TextUtils.TruncateAt.END);playArrow=symbol("play",22);play.setCompoundDrawablePadding(8);place(play,194,574,256,60);
        play.setOnFocusChangeListener((v,f)->{if(f){lastContent=v;setSidebar(false);compactHero(false);armCinema();}stylePlaybackAction();lift(v,f?1.035f:1,f?-2:0,f?16:0);});play.setOnClickListener(v->openFilm());
        play.setOnLongClickListener(v->{
            if(!queueHero()||selected==null)return false;
            consumeConfirmUp=confirmHeld;
            return showWatchedMenu(selected,play);
        });
        remainingTime=text("",22,VelaTheme.SECONDARY,Ui.medium);remainingTime.setSingleLine(true);remainingTime.setEllipsize(android.text.TextUtils.TruncateAt.END);place(remainingTime,460,398,210,32);
        heroProgress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);heroProgress.setMax(1000);heroProgress.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);place(heroProgress,460,435,190,4);
        remainingTime.setVisibility(GONE);heroProgress.setVisibility(GONE);stylePlaybackAction();
        link=button("⋯",29);link.setPadding(0,0,0,0);link.setSingleLine(true);link.setContentDescription(Ui.tr("Opções de biblioteca","Library options","Opciones de biblioteca"));place(link,468,574,60,60);link.setBackground(round(0x50FFFFFF,30));
        link.setOnFocusChangeListener((v,f)->{if(f){lastContent=v;setSidebar(false);compactHero(false);armCinema();}link.setText(f?(filter==3?L10n.text("Enable TV rows"):L10n.text("Options")):"⋯");
            link.setTextSize(TypedValue.COMPLEX_UNIT_PX,f?22:29);
            layoutPlaybackAction();styleSecondaryAction(link,f,true);lift(v,f?1.06f:1,0,f?14:0);});
        link.setOnClickListener(v->{if(filter==3)enableYouTube();else manageLibrary();});
        detailsButton=button(L10n.text("Details"),22);detailsButton.setSingleLine(true);detailsButton.setEllipsize(android.text.TextUtils.TruncateAt.END);place(detailsButton,548,574,180,60);detailsButton.setOnClickListener(v->{if(selected!=null)showWatchedMenu(selected,detailsButton);});
        detailsButton.setOnFocusChangeListener((v,f)->{if(f){lastContent=v;setSidebar(false);compactHero(false);armCinema();}styleSecondaryAction(detailsButton,f,false);lift(v,f?1.02f:1,0,f?8:0);});
        rowNote=text(L10n.text("Your posters appear when you connect Plex."),20,DIM,Ui.regular);place(rowNote,194,805,1420,60);
        libraryApps=button(L10n.text("All apps"),22);
        place(libraryApps,194,888,250,62);libraryApps.setVisibility(GONE);
        libraryApps.setOnClickListener(v->showApps(v));
        libraryApps.setText(L10n.text("Your apps"));
        firstAction(libraryApps);
        shelvesScroll=new ScrollView(activity){
            // Focus moves whole shelves; Android's rectangle scrolling can hide their heading.
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect){return 0;}
            @Override public boolean requestChildRectangleOnScreen(View child,Rect rect,boolean immediate){return false;}
        };shelvesScroll.setFocusable(false);shelvesScroll.setVerticalScrollBarEnabled(false);shelvesScroll.setSmoothScrollingEnabled(false);shelvesScroll.setClipToPadding(true);shelvesScroll.setClipChildren(true);
        shelfList=new LinearLayout(activity);shelfList.setOrientation(LinearLayout.VERTICAL);shelvesScroll.addView(shelfList,new ScrollView.LayoutParams(-1,-2));place(shelvesScroll,170,724,1670,356);
        shelvesScroll.getViewTreeObserver().addOnScrollChangedListener(()->schedulePosters());
        pager=new FrameLayout(activity);place(pager,194,680,1646,52);
        pager.setVisibility(GONE);
        scrim=new View(activity);scrim.setBackground(menuShade);scrim.setAlpha(0);stage.addView(scrim,new LayoutParams(1920,1080));
        sidebarCaption=new LinearLayout(activity);
        sidebarCaption.setOrientation(LinearLayout.VERTICAL);
        sidebarCaption.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        sidebarCaption.setVisibility(GONE);
        captionService=new ImageView(activity);
        captionService.setScaleType(ImageView.ScaleType.FIT_START);
        captionTitle=text("",74,WHITE,Ui.displaySemibold);
        captionTitle.setLetterSpacing(-.026f);captionTitle.setMaxLines(2);
        captionTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        captionDetail=text("",25,VelaTheme.SECONDARY,Ui.medium);
        captionDetail.setSingleLine(true);captionDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        captionDetail.setPadding(3,10,0,0);
        LinearLayout.LayoutParams serviceBounds=new LinearLayout.LayoutParams(138,40);
        serviceBounds.setMargins(4,0,0,16);
        sidebarCaption.addView(captionService,serviceBounds);
        sidebarCaption.addView(captionTitle,new LinearLayout.LayoutParams(-1,-2));
        sidebarCaption.addView(captionDetail,new LinearLayout.LayoutParams(-1,-2));
        captionProgress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        captionProgress.setMax(heroProgress.getMax());
        LinearLayout.LayoutParams barBounds=new LinearLayout.LayoutParams(360,6);
        barBounds.setMargins(4,25,0,0);
        sidebarCaption.addView(captionProgress,barBounds);
        LayoutParams captionBounds=new LayoutParams(1050,-2,Gravity.BOTTOM);
        captionBounds.leftMargin=VelaNavigation.LEFT+VelaNavigation.DRAWER+96;
        captionBounds.bottomMargin=132;stage.addView(sidebarCaption,captionBounds);
        sidebar=new VelaNavigation.Capsule(activity);
        sidebar.onSearch(this::searchFromRail);
        LayoutParams panel=new LayoutParams(VelaNavigation.RAIL,0);panel.leftMargin=VelaNavigation.LEFT;stage.addView(sidebar,panel);
        sidebar.fit(VelaNavigation.footerTop(0),3,false);
        serverLabel=text("",16,0xFFB8B9C4,Ui.medium);serverLabel.setSingleLine(true);serverLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);serverLabel.setAlpha(0);
        String[] names={L10n.text("Home"),L10n.text("Movies"),"Series",L10n.text("Library"),L10n.text("All Apps"),L10n.text("HDMI inputs"),L10n.text("Live TV"),L10n.text("Settings")};
        int[] icons={R.drawable.nav_home,R.drawable.nav_movie,R.drawable.nav_series,R.drawable.nav_library,R.drawable.nav_apps,R.drawable.nav_hdmi,R.drawable.nav_tv,R.drawable.nav_settings};
        int first=VelaNavigation.FIRST,step=VelaNavigation.STEP,footer=VelaNavigation.footerTop(0);
        int[] y={first,first+2*step,first+3*step,first+4*step,footer,footer+VelaNavigation.FOOT_STEP,first+step,footer+2*VelaNavigation.FOOT_STEP};
        for(int i=0;i<names.length;i++){
            final int index=i;FrameLayout nav=new FrameLayout(activity);focusable(nav,names[i]);
            LayoutParams p=new LayoutParams(VelaNavigation.ROW,54);p.leftMargin=VelaNavigation.INSET;p.topMargin=y[i];sidebar.addView(nav,p);sideButtons.add(nav);
            ImageView icon=new ImageView(activity);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            icon.setImageResource(icons[i]);
            LayoutParams ip=new LayoutParams(29,29,Gravity.CENTER_VERTICAL);ip.leftMargin=15;nav.addView(icon,ip);sideIcons.add(icon);
            TextView label=text(i==4?L10n.text("Apps"):names[i],23,WHITE,Ui.medium);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setAlpha(0);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);LayoutParams lp=new LayoutParams(VelaNavigation.LABEL,54);lp.leftMargin=69;nav.addView(label,lp);sideLabels.add(label);
            nav.setOnFocusChangeListener((v,f)->{if(f)sidebarFocus(v,index);styleSide(index,f);});nav.setOnClickListener(v->activateSide(index));
            nav.setOnKeyListener((v,key,event)->{if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(event.getAction()==KeyEvent.ACTION_DOWN){
                if(index==7&&toolsLayer==null&&panels==null&&!livePage&&!VelaSessions.blocked(activity))
                    openPanel(new Intent(activity,SettingsActivity.class).putExtra("page",2));
                else leaveSidebar();
            }return true;}return false;});
            if(index==7)nav.setOnLongClickListener(v->{
                if(toolsLayer!=null||panels!=null||livePage||VelaSessions.blocked(activity))return false;
                openPanel(new Intent(activity,SettingsActivity.class).putExtra("page",23));return true;
            });
            styleSide(i,false);
        }
        // Stable destination IDs, explicit remote order: Home, live TV, movies, series, library.
        int[] primaryOrder={0,6,1,2,3};for(int n=0;n+1<primaryOrder.length;n++){View before=sideButtons.get(primaryOrder[n]),after=sideButtons.get(primaryOrder[n+1]);before.setNextFocusDownId(after.getId());after.setNextFocusUpId(before.getId());after.setAccessibilityTraversalAfter(before.getId());}
        sideButtons.get(4).setNextFocusDownId(sideButtons.get(5).getId());sideButtons.get(5).setNextFocusUpId(sideButtons.get(4).getId());sideButtons.get(5).setNextFocusDownId(sideButtons.get(7).getId());sideButtons.get(7).setNextFocusUpId(sideButtons.get(5).getId());
        appScroll=new ScrollView(activity);appScroll.setFocusable(false);appScroll.setVerticalScrollBarEnabled(false);appScroll.setClipToPadding(true);appScroll.setFillViewport(true);
        LayoutParams asp=new LayoutParams(-1,0);asp.topMargin=VelaNavigation.PIN_TOP;sidebar.addView(appScroll,asp);
        appPanel=new FrameLayout(activity);appPanel.setClipChildren(false);appScroll.addView(appPanel,new ScrollView.LayoutParams(-1,0));
        account=new FrameLayout(activity);focusable(account,"");LayoutParams ap=new LayoutParams(VelaNavigation.ROW,VelaNavigation.ACCOUNT_HEIGHT);ap.leftMargin=VelaNavigation.INSET;ap.topMargin=VelaNavigation.ACCOUNT_TOP;sidebar.addView(account,ap);
        accountIcon=new ImageView(activity);accountIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);accountIcon.setBackground(round(0x33FFFFFF,22));accountIcon.setClipToOutline(true);accountIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);LayoutParams ai=new LayoutParams(42,42,Gravity.CENTER_VERTICAL);ai.leftMargin=9;account.addView(accountIcon,ai);
        accountInitial=text("",21,WHITE,Ui.medium);accountInitial.setGravity(Gravity.CENTER);accountInitial.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);account.addView(accountInitial,new LayoutParams(ai));
        accountTitle=text("",21,WHITE,Ui.displaySemibold);accountTitle.setSingleLine(true);accountTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);accountTitle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);accountTitle.setAlpha(0);LayoutParams at=new LayoutParams(VelaNavigation.LABEL,32);at.leftMargin=69;at.topMargin=3;account.addView(accountTitle,at);LayoutParams serverPos=new LayoutParams(VelaNavigation.LABEL,26);serverPos.leftMargin=69;serverPos.topMargin=37;account.addView(serverLabel,serverPos);
        account.setOnFocusChangeListener((v,f)->{if(f)sidebarFocus(v,-1);styleProfile();});account.setOnClickListener(v->manageLibrary());sideButtons.get(0).setOnLongClickListener(v->{((VelaHub.Owner)activity).toolsLayout();return true;});account.setOnLongClickListener(v->{((VelaHub.Owner)activity).tools(4);return true;});
        account.setOnKeyListener((v,key,event)->{if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(event.getAction()==KeyEvent.ACTION_DOWN)leaveSidebar();return true;}return false;});
        // The account heading follows the same reveal as the sidebar labels.
        sideLabels.add(accountTitle);
        updateAccount();
        overlay=new FrameLayout(activity);overlay.setBackgroundColor(0xFD0C0D12);overlay.setElevation(64);overlay.setVisibility(GONE);stage.addView(overlay,new LayoutParams(1920,1080));
        headerStatus.host(new VelaWidgets.Strip.Host(){public void activate(String id){if(id.equals("apps"))showApps(play);else if(id.equals("inputs"))showInputs(play);else if(id.equals("tv"))navigateSection(6);else if(id.equals("widgetTarget"))((VelaHub.Owner)activity).tools(VelaHub.WIDGET_TARGET);else if(id.equals("chooseApp"))((VelaHub.Owner)activity).tools(VelaHub.WIDGET_APPS);else if(id.equals("programme"))((VelaHub.Owner)activity).widgetProgramme();else ((VelaHub.Owner)activity).tools(id.equals("weather")?VelaHub.WEATHER:VelaHub.WIDGETS);}public void focused(){setSidebar(false);}public void navigation(){activeSide().requestFocus();}});headerStatus.returnTo(play);
        pageTitle.setSingleLine();pageTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        for(View action:new View[]{play,link,detailsButton})action.setOnKeyListener((v,k,e)->{if(k==KeyEvent.KEYCODE_DPAD_UP){if(e.getAction()==KeyEvent.ACTION_DOWN){headerStatus.returnTo(v);return headerStatus.focusFirst();}return headerStatus.hasFocus();}return false;});
        refreshSidebarApps();
        String landing=VelaLayout.start(activity);
        if(!VelaLayout.TELEVISION.equals(landing)&&!VelaLayout.DEVICES.equals(landing)){
            displayedServer=libraryIdentity();
            films=homeLibrary.cached();
            applyAppearance();
            showFilms();
            focusPrimary();
        }
        lastContent=activity.getCurrentFocus();
    }

    private TextView text(String s,int size,int color,Typeface face){TextView v=new TextView(activity);v.setText(s);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(color);v.setTypeface(face);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void focusable(View v,String description){v.setId(View.generateViewId());v.setFocusable(true);v.setFocusableInTouchMode(true);v.setClickable(true);v.setDefaultFocusHighlightEnabled(false);v.setContentDescription(description);}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    private TextView button(String s,int size){TextView v=text(s,size,WHITE,Ui.medium);focusable(v,s);v.setContentDescription(null);v.setGravity(Gravity.CENTER);v.setPadding(20,6,20,6);v.setBackground(VelaTheme.pill(false,Appearance.accent(activity)));v.setOnFocusChangeListener((view,f)->{v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);v.setBackground(VelaTheme.pill(f,Appearance.accent(activity)));lift(v,f?1.02f:1,0,f?8:0);});return v;}
    private Drawable symbol(String name,int size){try(java.io.InputStream in=activity.getAssets().open("symbols/"+name+".png")){Bitmap b=BitmapFactory.decodeStream(in);if(b==null)return null;Drawable d=new BitmapDrawable(getResources(),b);d.setBounds(0,0,size,size);d.setTint(0xFFE1E1E8);return d;}catch(java.io.IOException ignored){return null;}}
    private Drawable brand(int index){
        if(index==0)return activity.getDrawable(R.drawable.logo_plex);int b=index-1;
        if(brandBitmaps[b]==null)try(java.io.InputStream in=activity.getAssets().open("brands/"+(index==1?"youtube":"prime")+".png")){// The widest badge is 82 design pixels. Keep enough source pixels at the TV's actual resolution.
            int target=Math.max(82,(int)Math.ceil(82d*getResources().getDisplayMetrics().widthPixels/1920));
            int visibleWidth=index==1?1294:1040;
            BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=1;
            while(visibleWidth/(2*o.inSampleSize)>=target)o.inSampleSize*=2;
            brandBitmaps[b]=BitmapFactory.decodeStream(in,null,o);}catch(java.io.IOException ignored){}
        Bitmap bitmap=brandBitmaps[b];if(bitmap==null)return null;if(index!=1)return new BitmapDrawable(getResources(),bitmap);
        // Ignore the official file's transparent canvas without allocating a second bitmap.
        Rect source=new Rect(Math.round(bitmap.getWidth()*204f/1705),Math.round(bitmap.getHeight()*141f/573),Math.round(bitmap.getWidth()*1498f/1705),Math.round(bitmap.getHeight()*430f/573));
        return new Drawable(){final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            @Override public void draw(Canvas canvas){canvas.drawBitmap(bitmap,source,getBounds(),paint);}
            @Override public int getIntrinsicWidth(){return source.width();}
            @Override public int getIntrinsicHeight(){return source.height();}
            @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    private void place(View v,int x,int y,int w,int h){place(surface,v,x,y,w,h);}
    private static void place(FrameLayout parent,View v,int x,int y,int w,int h){
        LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;
        parent.addView(v,p);
    }
    private void lift(View v,float scale,float y,float z){VelaFocus.card(v,scale>1);}

    @Override protected void onSizeChanged(int w,int h,int ow,int oh){applyScreenMargin();}
    void applyScreenMargin(){int w=getWidth(),h=getHeight();float safe=1-2*VelaReading.margin(activity);float s=Math.min(w*safe/1920f,h*safe/1080f);stage.setPivotX(0);stage.setPivotY(0);stage.setScaleX(s);stage.setScaleY(s);stage.setTranslationX((w-1920*s)/2);stage.setTranslationY((h-1080*s)/2);}
    private View activeSide(){if(toolsLayer!=null)return sideButtons.get(toolsLayer.page()==8?6:7);if(panels!=null)return sideButtons.get(panels.navigationIndex());if(livePage)return sideButtons.get(liveHome?0:6);if(filter!=3)return sideButtons.get(filter==4?3:filter);for(int i=0;i<sidePackages.length;i++)if(SidebarApps.YOUTUBE.equals(sidePackages[i])&&appButtons.get(i).getVisibility()==VISIBLE)return appButtons.get(i);return sideButtons.get(0);}
    private void styleSide(int i,boolean focused){boolean selected=toolsLayer!=null?i==(toolsLayer.page()==8?6:7):panels!=null?i==panels.navigationIndex():livePage?i==(liveHome?0:6):filter!=3&&i==(filter==4?3:filter);VelaNavigation.style(sideButtons.get(i),focused,selected,sidebarOpen);int color=selected&&!focused?VelaTheme.cue(Appearance.accent(activity)):VelaNavigation.foreground(focused,selected);sideLabels.get(i).setTextColor(color);sideIcons.get(i).setColorFilter(color);}
    private void styleApp(int slot,boolean focused){if(slot<0)return;boolean moving=reorderOriginal!=null&&slot==reorderSlot;boolean context=sidePackages[slot].equals(menuPackage);boolean selected=toolsLayer==null&&panels==null&&!livePage&&filter==3&&SidebarApps.YOUTUBE.equals(sidePackages[slot]);VelaNavigation.style(appButtons.get(slot),focused||moving,selected||context,sidebarOpen);appLabels.get(slot).setTextColor(VelaNavigation.foreground(focused||moving,selected||context));appButtons.get(slot).setTranslationZ(moving?16:0);}
    private void styleProfile(){boolean focus=account.hasFocus();VelaNavigation.style(account,focus,false,sidebarOpen);accountTitle.setTextColor(focus?VelaTheme.INK:WHITE);serverLabel.setTextColor(focus?0xFF626773:VelaTheme.SECONDARY);accountInitial.setTextColor(focus?VelaTheme.INK:WHITE);accountIcon.setBackground(round(focus?0x18000000:VelaTheme.tint(VelaTheme.cue(Appearance.accent(activity)),53),22));}
    private void styleSidebar(){boolean homeCanvas=toolsLayer==null&&panels==null&&!livePage;boolean quietHeader=!homeCanvas||filter!=0||nightHome||firstHome!=null;
        headerStatus.ambient(quietHeader);
        pageTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,homeCanvas&&queueHero()?35:41);
        if(homeCanvas&&queueHero()&&overlay.getVisibility()!=VISIBLE)queueHeading();
        pageTitle.setTypeface(Ui.displaySemibold);pageTitle.setLetterSpacing(-.018f);
        setBounds(pageTitle,190,homeCanvas&&nightHome?HOME_HEADING_Y:50,homeCanvas&&queueHero()?580:552,60);
        boolean cinematic=homeCanvas&&firstHome==null;
        wallpaper.setVisibility(cinematic?VISIBLE:INVISIBLE);
        pageBackdrop.setVisibility(cinematic?INVISIBLE:VISIBLE);
        for(int i=0;i<sideButtons.size();i++)styleSide(i,sideButtons.get(i).hasFocus());for(int i=0;i<appButtons.size();i++)styleApp(i,appButtons.get(i).hasFocus());styleProfile();}
    private void finishEntry(){
        VelaFocus.settle(surface);
        VelaFocus.settle(shelvesScroll);
        if(resumeStrip!=null)resumeStrip.settle();
        if(panels!=null)panels.finishEntry();
        if(liveTv!=null)liveTv.finishEntry();
    }
    private void setSidebar(boolean open){
        if(sidebarOpen==open)return;
        if(open){clearSynopsis();finishEntry();}
        if(open&&toolsLayer!=null){scrim.bringToFront();sidebar.bringToFront();overlay.bringToFront();}
        if(open&&shelfMotion!=null){
            int destination=shelfTarget;
            stopShelfMotion();
            if(destination>=0)shelvesScroll.scrollTo(0,destination);
        }
        wakeCinema();
        previewGeneration++;
        if(contextJob!=null){main.removeCallbacks(contextJob);contextJob=null;}
        if(!open)endPreview(true);
        previewVisible=false;
        sidebarOpen=open;
        sidebar.expand(open);
        for(View button:sideButtons)VelaNavigation.width(button,open);
        for(View button:appButtons)VelaNavigation.width(button,open);
        VelaNavigation.width(account,open);
        for(View label:sideLabels)VelaNavigation.reveal(label,open);
        for(View label:appLabels)VelaNavigation.reveal(label,open);
        VelaNavigation.reveal(serverLabel,open);
        syncSidebarScene();
        VelaNavigation.reveal(scrim,open);
        for(View view:new View[]{pageTitle,updateHint,title,titleLogo,meta,connection,providerMark,summary,
                play,link,detailsButton,remainingTime,heroProgress,rowNote})VelaNavigation.reveal(view,!open);
        if(resumeStrip!=null)VelaNavigation.reveal(resumeStrip,!open);
        if(firstHome!=null){
            VelaNavigation.reveal(firstHome,!open);
            VelaNavigation.reveal(libraryApps,!open);
        }
        styleSidebar();
    }
    /** Reconcile focus with asynchronous poster delivery, including a fast Up, Left. */
    private void syncSidebarScene(){
        // Keep the full-size artwork in its original layer. Hide the shelves together,
        // exposing the still we already decoded, with no second bitmap or screen capture.
        boolean cinema=sidebarOpen&&toolsLayer==null&&panels==null&&!livePage&&selected!=null
                &&hasHero(selected)&&!rowsOnly();
        if(previewVisible&&sidebarOpen)return;
        if(cinema){updateCaption(selected);sharedHeader.setAlpha(0f);}
        if(cinema&&scrim.getBackground()!=cinemaShade)scrim.setBackground(cinemaShade);
        if(cinema==(sidebarCaption.getVisibility()==VISIBLE)){
            if(sidebarOpen&&!cinema&&scrim.getBackground()!=menuShade)scrim.setBackground(menuShade);
            return;
        }
        if(cinema){
            sidebarCaption.setAlpha(0f);sidebarCaption.setVisibility(VISIBLE);
            VelaNavigation.reveal(sidebarCaption,true);
        }else{
            sidebarCaption.animate().cancel();sidebarCaption.setVisibility(GONE);
        }
        surface.setAlpha(cinema?0f:1f);
        sharedHeader.setAlpha(cinema?0f:1f);
        if(sidebarOpen)scrim.setBackground(cinema?cinemaShade:menuShade);
    }
    private void sidebarFocus(View button,int index){
        setSidebar(true);
        int token=++previewGeneration;
        if(contextJob!=null){main.removeCallbacks(contextJob);contextJob=null;}
        if(seriesLogo!=null){seriesLogo.cancel();seriesLogo=null;}
        if(toolsLayer!=null||panels!=null||livePage)return;
        if(button==activeSide()||button==account){
            endPreview(true);previewVisible=false;syncSidebarScene();
            if(selected==null&&!livePage&&panels==null){
                preview(token,button,button==account?accountTitle.getText().toString():pageTitle.getText().toString(),
                        button==account?serverLabel.getText().toString():title.getText().toString());
            }
            return;
        }
        contextJob=()->{
            contextJob=null;
            if(!sidebarOpen||!button.hasFocus()||token!=previewGeneration||closed||!active)return;
            if(index<0){
                int pin=appButtons.indexOf(button);
                if(pin>=0)preview(token,button,appLabels.get(pin).getText().toString(),
                        "OK   ·   "+L10n.text("Open application")+"\n"+L10n.text("Hold OK")+"   ·   "+L10n.text("Move")+" / "+L10n.text("Unpin"));
                return;
            }
            String name=sideLabels.get(index).getText().toString();
            if(index==0){
                preview(token,button,name,homeLibrary.connected()?homeLibrary.name():L10n.text("Your cinema starts here."));
                return;
            }
            if(index==1||index==2||index==3){
                if(index==2){
                    List<PlexClient.Film> episodes=VelaSeriesPreview.episodes(
                            ContinueWatching.personalized(activity,films,extraResume,watchNext));
                    if(!episodes.isEmpty()){
                        previewSeries(token,button,episodes);
                        return;
                    }
                }
                ArrayList<PlexClient.Film> top=new ArrayList<>(4);
                for(PlexClient.Film f:films){
                    if(f.tvSource||android.text.TextUtils.isEmpty(f.title))continue;
                    boolean movie="movie".equals(f.type);
                    if(index==1&&!movie||index==2&&(movie||f.continuing))continue;
                    int slot=0;
                    while(slot<top.size()&&top.get(slot).addedAtMs>=f.addedAtMs)slot++;
                    if(slot<3&&!duplicate(top,f)){top.add(slot,f);if(top.size()>3)top.remove(3);}
                }
                List<String> names=new ArrayList<>(3);
                for(PlexClient.Film f:top)names.add(f.title);
                String line=names.isEmpty()?(homeLibrary.connected()?L10n.text("Your library · ")+homeLibrary.name()
                        :L10n.text("Connect Plex or Jellyfin to see your movies and series.")):android.text.TextUtils.join("\n",names);
                preview(token,button,name,line);
                if(index==1&&!top.isEmpty())previewMovie(top,button);
            }else{
                if(index==7&&!VelaSessions.blocked(activity)){
                    preview(token,button,name,VelaPerformance.quality(activity)+"   ·   "+android.os.Build.MODEL+
                        "\n→  "+L10n.text("Performance profile")+"     ·     "+L10n.text("Hold OK for updates"));
                    return;
                }
                preview(token,button,name,"");
                if(index==4||index==5||index==6)io.execute(()->{
                    String value="";
                    try{value=contextLine(index);}catch(Exception unavailable){/* Label alone is enough. */}
                    String line=value;
                    main.post(()->preview(token,button,name,line));
                });
            }
        };
        main.postDelayed(contextJob,240);
    }
    /** One baseline for the two library previews. The source stays in its own type case. */
    static final class SidebarHeading {
        static final int HEIGHT=864;
        private final android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        private String heading,source;
        private float sourceLeft;
        void bind(String name,String provider,float scale){
            heading=name.toUpperCase(Ui.locale());
            paint.setTypeface(Ui.displaySemibold);
            paint.setTextSize(25*scale);
            paint.setLetterSpacing(.15f);
            sourceLeft=paint.measureText(heading)+26;
            paint.setLetterSpacing(0);
            source=android.text.TextUtils.isEmpty(provider)||sourceLeft>896?""
                    :android.text.TextUtils.ellipsize("·   "+provider,paint,1024-sourceLeft,android.text.TextUtils.TruncateAt.END).toString();
        }
        void draw(Canvas canvas){
            paint.setColor(WHITE);
            paint.setLetterSpacing(.15f);
            canvas.drawText(heading,4,58,paint);
            paint.setLetterSpacing(0);
            paint.setColor(DIM);
            canvas.drawText(source,sourceLeft,58,paint);
        }
    }
    // Keep the focus inside the capsule. Reuse every available poster independently.
    private void previewMovie(List<PlexClient.Film> top,View button){
        if(moviePreview==null){
            moviePreview=new VelaMoviePreview(activity);
            sidebarCaption.addView(moviePreview,new LinearLayout.LayoutParams(-1,SidebarHeading.HEIGHT));
        }
        anchorPreview();
        captionTitle.setVisibility(GONE);captionDetail.setVisibility(GONE);
        Bitmap first=loadedCover(top.get(0));
        Bitmap second=top.size()>1?loadedCover(top.get(1)):null;
        Bitmap third=top.size()>2?loadedCover(top.get(2)):null;
        button.setContentDescription(sideLabels.get(1).getText()+". "+moviePreview.bind(top,first,second,third));
        if(first==null&&selected!=null&&hasHero(selected)&&sameFilm(top.get(0),selected))scrim.setBackground(cinemaShade);
    }
    private Bitmap loadedCover(PlexClient.Film film){
        for(int i=0;i<posterFilms.size();i++){
            if(!sameFilm(film,posterFilms.get(i)))continue;
            Drawable loaded=posterImages.get(i).getDrawable();
            if(!(loaded instanceof BitmapDrawable))continue;
            Bitmap bitmap=((BitmapDrawable)loaded).getBitmap();
            if(bitmap.getWidth()<bitmap.getHeight())return bitmap;
        }
        return null;
    }

    private void previewSeries(int token,View button,List<PlexClient.Film> episodes){
        endPreview(false);
        if(seriesPreview==null){
            seriesPreview=new VelaSeriesPreview(activity);
            sidebarCaption.addView(seriesPreview,new LinearLayout.LayoutParams(-1,SidebarHeading.HEIGHT));
        }
        previewVisible=true;
        PlexClient.Film film=episodes.get(0);
        seriesFilm=film;
        button.setContentDescription(sideLabels.get(2).getText()+". "+seriesPreview.bind(episodes));
        captionTitle.setVisibility(GONE);captionDetail.setVisibility(GONE);
        captionService.setVisibility(GONE);captionProgress.setVisibility(GONE);
        seriesPreview.setVisibility(VISIBLE);
        sidebarCaption.animate().cancel();sidebarCaption.setAlpha(1);sidebarCaption.setVisibility(VISIBLE);
        sharedHeader.setAlpha(0f);surface.setAlpha(0f);
        boolean art=!VelaStyle.minimal(activity)&&!rowsOnly()&&!android.text.TextUtils.isEmpty(heroPath(film));
        scrim.setBackground(art?cinemaShade:sectionShade);
        if(art){
            // Expand the same image layer. Never retain a second decoded backdrop,
            // and never use selectFilm here: it owns the return position and title.
            setBounds(backdrop,96,0,1824,1080);
            setBounds(backdropLeft,96,0,1500,1080);
            setBounds(backdropBottom,96,640,1824,440);
            boolean shared=selected!=null&&hasHero(selected)&&Objects.equals(selected.packageName,film.packageName)
                    &&Objects.equals(heroArtPath,heroPath(film));
            if(!shared&&!hasHero(film)){
                borrowedBackdrop=true;
                if(heroRequest!=null)heroRequest.cancel();
                retireBackdrop();
                loadBackdrop(film,heroPath(film),imageGeneration);
            }
        }
        if(!film.tvSource&&!android.text.TextUtils.isEmpty(film.logo)){
            Drawable loaded=titleLogo.getDrawable();
            if(selected!=null&&Objects.equals(film.packageName,selected.packageName)
                    &&film.logo.equals(selected.logo)&&loaded instanceof BitmapDrawable){
                seriesPreview.logo(((BitmapDrawable)loaded).getBitmap());
            }else{
                seriesLogo=images.loadLogo(film.logo,b->{
                    if(active&&!closed&&token==previewGeneration&&seriesFilm==film&&button.hasFocus())
                        seriesPreview.logo(b);
                });
            }
        }
    }

    private void endPreview(boolean restore){
        boolean showingSeries=seriesFilm!=null;
        if(moviePreview!=null&&moviePreview.getVisibility()==VISIBLE){
            moviePreview.clear();
            sideButtons.get(1).setContentDescription(sideLabels.get(1).getText());
            captionTitle.setVisibility(VISIBLE);
        }
        if(seriesLogo!=null){seriesLogo.cancel();seriesLogo=null;}
        if(seriesFilm!=null){
            seriesFilm=null;
            seriesPreview.clear();
            sideButtons.get(2).setContentDescription(sideLabels.get(2).getText());
            captionTitle.setVisibility(VISIBLE);
            boolean cinema=nightHome||sectionArtwork;
            setBounds(backdrop,cinema?435:96,0,cinema?1485:1824,cinema?816:1080);
            setBounds(backdropLeft,cinema?216:96,0,cinema?1260:1440,cinema?820:1080);
            int bottom=cinema?(queueHero()?430:300):535;
            setBounds(backdropBottom,96,bottom,1824,(cinema?820:1080)-bottom);
        }
        anchorPreview();
        if(borrowedBackdrop&&(restore||showingSeries)){
            borrowedBackdrop=!restore;
            if(heroRequest!=null)heroRequest.cancel();
            if(!hasHero(selected)){
                retireBackdrop();
                if(restore&&active&&!closed&&!artReleased&&selected!=null&&heroLoad==null&&!rowsOnly())
                    loadBackdrop(selected,heroPath(selected),imageGeneration);
            }
        }
    }
    private void anchorPreview(){
        LayoutParams p=(LayoutParams)sidebarCaption.getLayoutParams();
        if(p.gravity!=Gravity.BOTTOM){
            p.gravity=Gravity.BOTTOM;p.topMargin=0;p.bottomMargin=132;sidebarCaption.setLayoutParams(p);
        }
    }
    private void pausePreview(){
        previewGeneration++;
        if(contextJob!=null){main.removeCallbacks(contextJob);contextJob=null;}
        if(!previewVisible)return;
        endPreview(false);
        borrowedBackdrop=false;
        previewVisible=false;
        syncSidebarScene();
    }
    private static boolean duplicate(List<PlexClient.Film> items,PlexClient.Film value){
        for(PlexClient.Film item:items)if(Objects.equals(item.key,value.key)&&Objects.equals(item.packageName,value.packageName))return true;
        return false;
    }
    private String contextLine(int index){
        if(index==6){
            String source=LiveTvData.source(activity);
            List<LiveTvData.Channel> history=TvChannelLibrary.recent(activity,source);
            if(history.isEmpty())return L10n.text("Programme guide");
            List<LiveTvData.Channel> recent=history.subList(0,Math.min(history.size(),3));
            Map<String,LiveTvData.Guide> epg=Collections.emptyMap();
            try{epg=new XmlTvGuide(activity).cached(recent);}catch(Exception unavailable){}
            long now=System.currentTimeMillis()/1000;
            List<String> rows=new ArrayList<>(3);
            java.text.DateFormat clock=android.text.format.DateFormat.getTimeFormat(activity);
            for(LiveTvData.Channel ch:recent){
                LiveTvData.Guide guide=epg.get(ch.id);
                LiveTvData.Programme p=guide==null?null:guide.current(now);
                String current=p==null?LiveTvPlayer.preview(activity,ch.id):clock.format(new java.util.Date(p.start*1000))+"   ·   "+p.title;
                rows.add(TvChannelNames.display(ch.name)+(current.isEmpty()?"":"   ·   "+current));
            }
            return android.text.TextUtils.join("\n",rows);
        }
        if(index==5){
            List<String> connected=new ArrayList<>();
            for(TvInputs.Entry entry:TvInputs.list(activity))if(entry.state==TvInputs.CONNECTED){
                connected.add(entry.title.equals(entry.port)?entry.port:entry.port+"   ·   "+entry.title);
                if(connected.size()==3)break;
            }
            return android.text.TextUtils.join("\n",connected);
        }
        List<String> names=new ArrayList<>(3);
        PackageManager pm=activity.getPackageManager();
        for(String pkg:VelaRecentActivity.apps(activity)){
            try{names.add(pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString());}
            catch(PackageManager.NameNotFoundException ignored){}
            if(names.size()==3)break;
        }
        return android.text.TextUtils.join("   ·   ",names);
    }
    private void preview(int token,View button,String name,String line){
        if(token!=previewGeneration||!sidebarOpen||!button.hasFocus()||closed||!active)return;
        endPreview(false);
        previewVisible=true;
        captionService.setVisibility(GONE);captionProgress.setVisibility(GONE);
        captionDetail.setSingleLine(false);captionDetail.setMaxLines(3);captionDetail.setLineSpacing(12,1f);
        captionTitle.setText(name);captionDetail.setText(line);
        captionDetail.setVisibility(line.isEmpty()?GONE:VISIBLE);
        Rect row=new Rect();
        stage.offsetDescendantRectToMyCoords(button,row);
        LayoutParams p=(LayoutParams)sidebarCaption.getLayoutParams();
        p.gravity=Gravity.TOP;p.bottomMargin=0;p.topMargin=Math.max(110,Math.min(644,row.top-16));
        sidebarCaption.setLayoutParams(p);
        sidebarCaption.animate().cancel();sidebarCaption.setAlpha(1);sidebarCaption.setVisibility(VISIBLE);
        surface.setAlpha(0f);sharedHeader.setAlpha(0f);
        scrim.setBackground(sectionShade);
    }
    private void updateCaption(PlexClient.Film film){
        captionDetail.setSingleLine(true);captionDetail.setLineSpacing(0,1f);
        captionTitle.setText(film.title);
        Drawable service=providerBrand(film);
        captionService.setImageDrawable(service);
        captionService.setVisibility(service==null?GONE:VISIBLE);
        String line=movieInfo(film,service);
        boolean timed=film.continuing&&film.remainingMs()>0;
        if(timed)line+=(line.isEmpty()?"":"  ·  ")+ContinueWatching.remaining(film);
        captionDetail.setText(line);
        captionDetail.setVisibility(line.isEmpty()?GONE:VISIBLE);
        captionProgress.setVisibility(timed&&film.progress>=0?VISIBLE:GONE);
        if(captionProgress.getVisibility()==VISIBLE)showProgress(captionProgress,film);
    }
    private static String movieInfo(PlexClient.Film film,Drawable service){
        String info=previewMetadata(film);
        if(service==null)return film.provider+(info.isEmpty()?"":"  ·  "+info);
        return info;
    }
    static String previewMetadata(PlexClient.Film film){
        String info=film.episodeLabel.isEmpty()?film.meta:episodeCoordinates(film.episodeLabel);
        info=info==null?"":info.trim();
        int separator=info.indexOf('·');
        if(info.equals(film.provider))info="";
        else if(separator>=0&&info.substring(0,separator).trim().equals(film.provider))info=info.substring(separator+1).trim();
        return humanDuration(film,info);
    }
    private void showProgress(ProgressBar bar,PlexClient.Film film){
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(VelaTheme.cue(Appearance.accent(activity))));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x43F1F4F1));
        bar.setProgress(Math.round(bar.getMax()*Math.min(1,film.progress)));
    }
    private void searchFromRail(){
        if(!sidebarOpen||closed||toolsLayer!=null||menuPackage!=null||reorderOriginal!=null
                ||overlay.getVisibility()==VISIBLE||watchedBusy||confirmHeld)return;
        ((VelaHub.Owner)activity).tools(0);
        if(toolsLayer!=null)toolsLayer.focusNavigation();
    }
    private void leaveSidebar(){
        setSidebar(false);
        if(toolsLayer!=null){toolsLayer.focusNavigation();return;}
        if(panels!=null){panels.focusContent();return;}
        View v=lastContent;
        if(v!=null&&v.isAttachedToWindow()&&v.isShown()&&v.requestFocus())return;
        if(livePage)liveTv.focusContent();else focusPrimary();
    }
    void mountTools(VelaHub tools){toolsLayer=tools;toolsHeading=pageTitle.getText();toolsHidden.clear();for(View view:new View[]{surface,panels,liveTv,overlay})if(view!=null){toolsHidden.put(view,view.getVisibility());view.setVisibility(INVISIBLE);}pageTitle.setText(L10n.text(tools.page()==0?"Search":tools.page()==VelaHub.SEARCH_SETTINGS?"Settings":tools.page()==8?"What to watch":"Personalisation"));updateHint.setVisibility(GONE);LayoutParams bounds=new LayoutParams(1790,940);bounds.leftMargin=112;bounds.topMargin=116;stage.addView(tools,stage.indexOfChild(scrim),bounds);sidebar.setVisibility(VISIBLE);setSidebar(false);startHeader();styleSidebar();}
    void unmountTools(){toolsLayer=null;for(Map.Entry<View,Integer> item:toolsHidden.entrySet())item.getKey().setVisibility(item.getValue());toolsHidden.clear();if(toolsHeading!=null)pageTitle.setText(toolsHeading);toolsHeading=null;styleSidebar();}
    void resumeTools(){if(toolsLayer!=null)startHeader();}
    /** Search shares Home's bounded loader; cancelling a result releases only that consumer. */
    Runnable searchArtwork(VelaHub.Hit hit,ImageView target,int width,int height){
        if(closed||!(hit.value instanceof PlexClient.Film))return null;
        PlexClient.Film film=(PlexClient.Film)hit.value;if(film.thumb==null||film.thumb.isEmpty())return null;
        CinemaImages.Request request=film.tvSource?images.loadTv(film.thumb,width,height,target::setImageBitmap):images.load(film.thumb,width,height,target::setImageBitmap);
        return request::cancel;
    }
    void toolsContent(){setSidebar(false);}
    boolean focusHeader(View from){headerStatus.returnTo(from);return headerStatus.focusFirst();}
    void toolsTitle(String title){if(toolsLayer!=null){pageTitle.setText(title);styleSidebar();}}
    void toolsNavigation(){sideButtons.get(toolsLayer!=null&&toolsLayer.page()==8?6:7).requestFocus();}
    int navigationDestination(){if(panels!=null)return panels.navigationIndex();if(livePage)return liveHome?0:6;return filter==1?1:filter==2?2:filter==4?3:0;}
    void navigateSection(int destination){activateSide(destination);}
    private void activateSide(int i){
        if(toolsLayer!=null){((HomeActivity)activity).afterTools(v->v.activateSide(i));return;}if(i==7&&VelaSessions.blocked(activity)){((VelaHub.Owner)activity).tools(4);return;}
        int kind=i==3?4:i;
        if(sidebarOpen&&((panels==null&&!livePage&&i<=3&&filter==kind)
                ||(panels!=null&&(i==4||i==5)&&panels.navigationIndex()==i)
                ||(livePage&&i==navigationDestination()))){
            leaveSidebar();
            return;
        }
        rememberHome();
        if(i==0&&openStart())return;
        if(i<=3){
            boolean entering=panels!=null||livePage||filter!=kind;
            if(panels!=null){closePanel(false);resume();}
            if(livePage){leaveLiveTv();resume();}
            if(filter!=kind)changeFilter(kind);
            setSidebar(false);
            focusSection(entering);
            return;
        }
        if(i==4)showApps(sideButtons.get(i));else if(i==5)showInputs(sideButtons.get(i));else if(i==6)openLiveTv();else openPanel(new Intent(activity,SettingsActivity.class));
    }
    boolean openStart(){
        String start=VelaLayout.start(activity);
        if(VelaLayout.TELEVISION.equals(start)){openLiveTv(true);return true;}
        if(VelaLayout.DEVICES.equals(start)){openPanel(new Intent(HomeScreenHost.INPUTS).putExtra("velaHome",true));return true;}
        return false;
    }
    private void openLiveTv(){openLiveTv(false);}
    private void openLiveTv(boolean home){openLiveTv(home,false);}
    private void openLiveTv(boolean home,boolean forceGuide){
        if(panels!=null)closePanel(false);
        if(livePage&&liveHome==home&&liveGuide==forceGuide){setSidebar(false);liveTv.focusContent();return;}
        if(livePage)leaveLiveTv();
        liveHome=home;liveGuide=forceGuide;
        pause();releaseImages();surface.setVisibility(INVISIBLE);livePage=true;updateHint.setVisibility(GONE);pageTitle.setText(home?L10n.text("Home"):forceGuide||LiveTvData.guideView(activity)?L10n.text("Guide"):Ui.tr("TV em direto","Live TV","TV en directo"));
        // The same header and navigation stay attached; TV is a lazy section in this HomeActivity.
        liveTv=new HomeLiveTvView(activity,this,new HomeLiveTvView.Host(){
            public void focusNavigation(){sideButtons.get(home?0:6).requestFocus();}
            public void guide(){openLiveTv(false,true);}
            public void guideMode(boolean showing){
                if(!home){
                    pageTitle.setText(L10n.text(showing?"Guide":"Live TV"));
                    setBounds(pageTitle,190,50,552,60);
                    pageTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,41);
                }
            }
            public void contentFocused(View view){lastContent=view;setSidebar(false);}
            // The catalogue can finish after the viewer has moved up to a shared header widget.
            public boolean ownsFocus(){return getVisibility()==VISIBLE&&!sidebarOpen&&!headerStatus.hasFocus();}
            public boolean header(View from){if(focusHeader(from))return true;focusNavigation();return true;}
            public void modal(boolean open){sidebar.setDescendantFocusability(open?FOCUS_BLOCK_DESCENDANTS:FOCUS_AFTER_DESCENDANTS);}
        },home,forceGuide);stage.addView(liveTv,stage.indexOfChild(sharedHeader),new LayoutParams(1920,1080));startHeader();setSidebar(false);styleSidebar();liveTv.resume();
        // Hiding Home can move Android focus to a widget before the guide is attached.
        if(!home&&(forceGuide||LiveTvData.guideView(activity)))liveTv.focusContent();
        if(!sidebarOpen)liveTv.enterContent();
    }
    private void leaveLiveTv(){
        if(!livePage)return;livePage=false;HomeLiveTvView old=liveTv;liveTv=null;old.destroy();stage.removeView(old);surface.setVisibility(VISIBLE);pageTitle.setText(filter==0?L10n.text("Home"):filter==1?L10n.text("Movies"):filter==2?L10n.text("Series"):L10n.text("Library"));lastContent=play;styleSidebar();
    }
    private boolean sidebarFocused(){View focus=activity.getCurrentFocus();for(View v=focus;v!=null;){if(v==sidebar)return true;android.view.ViewParent p=v.getParent();v=p instanceof View?(View)p:null;}return false;}
    boolean route(Intent intent){if(!HomeScreenHost.handles(intent))return false;if(panels==null)openPanel(intent);else panels.open(panels.screen,intent);return true;}
    void settings(){if(VelaSessions.blocked(activity)){((VelaHub.Owner)activity).tools(4);return;}openPanel(new Intent(activity,SettingsActivity.class));}
    void searchChannel(LiveTvData.Channel channel){openLiveTv();if(liveTv!=null)liveTv.openSearch(channel);}
    boolean showingUpdates(){return panels!=null&&panels.showingUpdates();}
    boolean canShowInstaller(){return panels!=null&&panels.updatesActive();}
    private void startHeader(){
        if(panels!=null&&panels.fullscreen())return;
        headerStatus.start();
        main.removeCallbacks(tick);
        main.postDelayed(tick,60_000-System.currentTimeMillis()%60_000);
    }
    private void openPanel(Intent intent){openPanel(intent,null);}
    private void openPanel(Intent intent,Bundle saved){
        if(panels!=null){panels.root(intent);setSidebar(false);styleSidebar();return;}
        closeOverlay();closeShortcutMenu(false);finishReorder(false);panelReturnLive=livePage;panelReturnLiveHome=liveHome;pause();if(livePage)leaveLiveTv();releaseImages();surface.setVisibility(INVISIBLE);updateHint.setVisibility(GONE);
        panels=new HomeScreenHost(activity,new HomeScreenHost.Actions(){
            public void navigation(){sideButtons.get(panels.navigationIndex()).requestFocus();}
            public View navigationTarget(){return sideButtons.get(panels.navigationIndex());}
            public void contentFocused(){setSidebar(false);styleSidebar();}
            public void changed(){refreshSidebarApps();styleSidebar();if(((HomeActivity)activity).foreground()){headerStatus.stop();startHeader();}}
            public void title(String text){pageTitle.setText(text);refreshSidebarApps();styleSidebar();}
            public void fullscreen(boolean enabled){sidebar.setVisibility(enabled?GONE:VISIBLE);pageTitle.setVisibility(enabled?GONE:VISIBLE);headerStatus.setVisibility(enabled?GONE:VISIBLE);if(enabled){main.removeCallbacks(tick);headerStatus.stop();}else if(!closed&&((HomeActivity)activity).foreground())startHeader();}
            public void exit(){boolean tv=panelReturnLive;closePanel(false);if(tv)openLiveTv(panelReturnLiveHome);else if(!openStart()){resume();if(!sidebarOpen)VelaFocus.enter(surface,true);}}
        });stage.addView(panels,stage.indexOfChild(sharedHeader),new LayoutParams(1920,1080));setSidebar(false);
        if(saved==null)panels.root(intent);else panels.restore(saved);if(((HomeActivity)activity).foreground())panels.resume();startHeader();styleSidebar();
    }
    private void closePanel(boolean restore){if(panels==null)return;HomeScreenHost old=panels;old.destroy();stage.removeView(old);panels=null;surface.setVisibility(VISIBLE);sidebar.setVisibility(VISIBLE);pageTitle.setVisibility(VISIBLE);headerStatus.setVisibility(VISIBLE);pageTitle.setText(filter==0?L10n.text("Home"):filter==1?L10n.text("Movies"):filter==2?L10n.text("Series"):filter==3?"YouTube":L10n.text("Library"));styleSidebar();if(restore)resume();}
    Bundle savePanels(){if(panels==null)return null;Bundle out=new Bundle();out.putBundle("screens",panels.save());out.putBoolean("returnLive",panelReturnLive);out.putBoolean("returnLiveHome",panelReturnLiveHome);out.putInt("filter",filter);return out;}
    void restorePanels(Bundle saved){if(saved==null)return;filter=saved.getInt("filter",0);openPanel(null,saved.getBundle("screens"));panelReturnLive=saved.getBoolean("returnLive");panelReturnLiveHome=saved.getBoolean("returnLiveHome");}
    boolean permissionResult(int request,String[] names,int[] results){return panels!=null&&panels.permissionResult(request,names,results);}
    void activityResult(int request,int result,Intent data){if(panels!=null)panels.activityResult(request,result,data);}
    private boolean sidebarPackagesChanged;
    // HomeActivity watches package changes even while covered by another app.
    // Reuse the current rail on a short return, never across profiles or edits.
    // The timeout covers devices that sometimes miss package broadcasts.
    private String sidebarProfile,sidebarDocument;
    private long sidebarCheckedAt;
    private void resumeSidebarApps(){
        String document=SidebarApps.savedDocument(activity);
        if(!sidebarPackagesChanged&&sidebarProfile!=null&&(document!=null||!isLaidOut())
                &&Objects.equals(document,sidebarDocument)&&VelaWorkspace.active(activity).equals(sidebarProfile)
                &&SystemClock.elapsedRealtime()-sidebarCheckedAt<15_000){
            if(firstHome!=null&&!firstHidden.equals(VelaLayout.hiddenApps(activity)))firstPins();
            return;
        }
        refreshSidebarApps(document);
    }
    void packagesChanged(String pkg,boolean visible){
        sidebarProfile=sidebarDocument=null;
        if(headerStatus!=null)headerStatus.packageChanged(pkg);
        if(sidePackages==null||Arrays.asList(sidePackages).contains(pkg))sidebarPackagesChanged=true;
        if(!visible)return;
        refreshSidebarApps();
        if(panels!=null&&panels.screen instanceof InputsScreen)((InputsScreen)panels.screen).packagesChanged();
        if(panels!=null&&panels.screen instanceof AppsScreen)((AppsScreen)panels.screen).packagesChanged(pkg);
    }
    private void refreshSidebarApps(){
        refreshSidebarApps(SidebarApps.savedDocument(activity));
    }
    private void refreshSidebarApps(String document){
        if(reorderOriginal!=null||menuPackage!=null)return;
        SidebarApps.Selection pins=SidebarApps.resolve(activity,document);
        sidebarProfile=VelaWorkspace.active(activity);
        sidebarDocument=document;
        sidebarCheckedAt=SystemClock.elapsedRealtime();
        String[] selected=pins.packages;
        boolean[] available=pins.available;
        if(!sidebarPackagesChanged&&Arrays.equals(selected,sidePackages)&&Arrays.equals(available,availableApps)){
            if(firstHome!=null&&!firstHidden.equals(VelaLayout.hiddenApps(activity)))firstPins();
            return;
        }
        int previousFocus=appButtons.indexOf(activity.getCurrentFocus());
        String focusedPackage=sidebarPackagesChanged&&previousFocus>=0?sidePackages[previousFocus]:null;
        boolean refreshIcons=sidebarPackagesChanged;
        sidebarPackagesChanged=false;
        if(previousFocus>=0)play.requestFocus();
        appPanel.removeAllViews();appButtons.clear();appLabels.clear();appIcons.clear();sidePackages=selected;availableApps=available;
        int visible=0;List<View> focusOrder=new ArrayList<>();
        for(int slot=0;slot<selected.length;slot++){
            final String pkg=selected[slot];
            SidebarApps.Pin pin=slot<12?SidebarApps.pin(activity,pkg,available[slot],refreshIcons,io)
                :new SidebarApps.Pin(SidebarApps.label(activity,pkg),available[slot]?SidebarApps.icon(activity,pkg):null);
            String name=pin.label;
            FrameLayout button=new FrameLayout(activity);focusable(button,name);appButtons.add(button);
            LayoutParams position=new LayoutParams(sidebarOpen?VelaNavigation.OPEN_ROW:VelaNavigation.ROW,54);position.leftMargin=VelaNavigation.INSET;position.topMargin=VelaNavigation.APP_STEP*visible;appPanel.addView(button,position);button.setVisibility(available[slot]?VISIBLE:GONE);
            if(available[slot]){visible++;focusOrder.add(button);}
            ImageView icon=new ImageView(activity);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);if(available[slot])icon.setImageDrawable(pin.icon);LayoutParams ip=new LayoutParams(34,34,Gravity.CENTER_VERTICAL);ip.leftMargin=13;button.addView(icon,ip);appIcons.add(icon);
            TextView label=text(name,23,WHITE,Ui.medium);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setAlpha(sidebarOpen?1:0);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);LayoutParams lp=new LayoutParams(VelaNavigation.LABEL,54);lp.leftMargin=69;button.addView(label,lp);appLabels.add(label);
            button.setOnFocusChangeListener((v,f)->{if(f)sidebarFocus(v,-1);styleApp(appButtons.indexOf(v),f);});
            button.setOnLongClickListener(v->openShortcutMenu(v));
            button.setOnClickListener(v->{if(reorderOriginal!=null||menuPackage!=null)return;openPackage(pkg,name);});
            button.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(v.hasFocus()&&sidebarOpen)v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()),true);});
            button.setOnKeyListener((v,key,event)->{
                if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){if(SidebarApps.YOUTUBE.equals(pkg))openYouTubeContent();else leaveSidebar();}return true;}
                if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN)moveSidebarApp(appButtons.indexOf(v),key==KeyEvent.KEYCODE_DPAD_DOWN);return true;}
                return false;
            });
        }
        appPanel.setLayoutParams(new ScrollView.LayoutParams(-1,visible*VelaNavigation.APP_STEP));
        appScroll.scrollTo(0,0);
        LayoutParams appsLayout=(LayoutParams)appScroll.getLayoutParams();
        appsLayout.height=VelaNavigation.pinHeight(visible);appScroll.setLayoutParams(appsLayout);
        int footer=VelaNavigation.footerTop(visible);
        int row=0;
        for(int i:new int[]{4,5,7}){
            View nav=sideButtons.get(i);LayoutParams lp=(LayoutParams)nav.getLayoutParams();
            lp.topMargin=footer+row++*VelaNavigation.FOOT_STEP;nav.setLayoutParams(lp);
        }
        sidebar.fit(footer,row,visible>0);
        focusOrder.add(0,sideButtons.get(3));focusOrder.add(sideButtons.get(4));
        for(int i=0;i+1<focusOrder.size();i++){focusOrder.get(i).setNextFocusDownId(focusOrder.get(i+1).getId());focusOrder.get(i+1).setNextFocusUpId(focusOrder.get(i).getId());}
        if(focusedPackage!=null){
            int slot=Arrays.asList(selected).indexOf(focusedPackage);
            focusNearbyApp(slot>=0?slot:previousFocus);
        }
        if(filter==3&&activeSide()==sideButtons.get(0)){filter=0;showFilms();}
        if(firstHome!=null)firstPins();
        styleSidebar();
    }
    private void layoutSidebarApps(){
        int visible=0;List<View> order=new ArrayList<>();order.add(sideButtons.get(3));
        for(int i=0;i<appButtons.size();i++)if(availableApps[i]){
            FrameLayout button=appButtons.get(i);LayoutParams p=(LayoutParams)button.getLayoutParams();p.topMargin=56*visible++;button.setLayoutParams(p);order.add(button);
        }
        order.add(sideButtons.get(4));
        for(int i=0;i+1<order.size();i++){order.get(i).setNextFocusDownId(order.get(i+1).getId());order.get(i+1).setNextFocusUpId(order.get(i).getId());order.get(i+1).setAccessibilityTraversalAfter(order.get(i).getId());}
        styleSidebar();
    }
    // A long press is the first time we need the actions and help text.
    // Keep their original stacking order below the modal overlay.
    private void ensureShortcutActions(){
        if(shortcutMenu!=null)return;
        reorderHint=text("",22,WHITE,Ui.medium);reorderHint.setPadding(26,0,26,0);reorderHint.setBackground(round(0xFF222325,24));reorderHint.setVisibility(GONE);reorderHint.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);LayoutParams rh=new LayoutParams(1320,64);rh.leftMargin=VelaNavigation.LEFT+VelaNavigation.DRAWER+30;rh.topMargin=128;stage.addView(reorderHint,stage.indexOfChild(overlay),rh);
        shortcutMenu=new FrameLayout(activity);shortcutMenu.setBackground(round(0xFF222325,26));shortcutMenu.setElevation(28);shortcutMenu.setVisibility(GONE);LayoutParams sm=new LayoutParams(940,224);sm.leftMargin=VelaNavigation.LEFT+VelaNavigation.DRAWER+30;sm.topMargin=128;stage.addView(shortcutMenu,stage.indexOfChild(overlay),sm);
        shortcutTitle=text("",27,WHITE,Ui.displaySemibold);LayoutParams st=new LayoutParams(888,40);st.leftMargin=26;st.topMargin=17;shortcutMenu.addView(shortcutTitle,st);
        shortcutMove=button(Ui.tr("Mover","Move","Mover"),22);shortcutRemove=button(Ui.tr("Remover da barra","Remove from sidebar","Quitar de la barra"),22);
        TextView[] actions={shortcutMove,shortcutRemove};for(int i=0;i<actions.length;i++){
            final int action=i;TextView item=actions[i];LayoutParams p=new LayoutParams(438,62);p.leftMargin=24+i*454;p.topMargin=70;shortcutMenu.addView(item,p);
            item.setOnFocusChangeListener((v,f)->{if(f){menuAction=action;styleShortcutMenu();}});item.setOnClickListener(v->{if(menuPackage!=null){if(action==0)moveFromShortcutMenu();else removeFromShortcutMenu();}});
        }
        TextView controls=text(Ui.tr("←→ Escolher · OK Aceitar · ↑↓ Mover · Voltar Cancelar","←→ Choose · OK Select · ↑↓ Move · Back Cancel","←→ Elegir · OK Aceptar · ↑↓ Mover · Atrás Cancelar"),19,0xFFD1D8E1,Ui.medium);LayoutParams sc=new LayoutParams(888,30);sc.leftMargin=26;sc.topMargin=144;shortcutMenu.addView(controls,sc);
        TextView explanation=text(Ui.tr("Remover o acesso mantém o app instalado.","Removing the shortcut keeps the app installed.","Al quitar el acceso, la aplicación sigue instalada."),18,DIM,Ui.regular);LayoutParams se=new LayoutParams(888,28);se.leftMargin=26;se.topMargin=180;shortcutMenu.addView(explanation,se);
    }
    private boolean beginReorder(View view){
        int slot=appButtons.indexOf(view);
        if(closed||!((HomeActivity)activity).foreground()||slot<0||!availableApps[slot])return false;
        if(reorderOriginal!=null)return true;
        ensureShortcutActions();
        reorderOriginal=sidePackages.clone();reorderSlot=slot;consumeConfirmUp=confirmHeld;reorderConfirmArmed=false;
        view.cancelLongPress();view.setPressed(false);setSidebar(true);view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        reorderHint.setVisibility(VISIBLE);updateReorderHint();styleSidebar();return true;
    }
    private boolean openShortcutMenu(View view){
        int slot=appButtons.indexOf(view);if(toolsLayer!=null&&slot>=0){String pkg=sidePackages[slot];((HomeActivity)activity).afterTools(v->{for(int n=0;n<v.sidePackages.length;n++)if(pkg.equals(v.sidePackages[n])){v.openShortcutMenu(v.appButtons.get(n));break;}});return true;}if(closed||!((HomeActivity)activity).foreground()||slot<0||!availableApps[slot])return false;
        if(reorderOriginal!=null||menuPackage!=null)return true;
        ensureShortcutActions();
        menuPackage=sidePackages[slot];menuSnapshot=sidePackages.clone();menuAction=0;menuConfirmArmed=false;consumeConfirmUp=confirmHeld;
        view.cancelLongPress();view.setPressed(false);view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);setSidebar(true);
        shortcutTitle.setText(SidebarApps.label(activity,menuPackage));shortcutMenu.setVisibility(VISIBLE);shortcutMove.requestFocus();styleShortcutMenu();styleSidebar();return true;
    }
    private void styleShortcutMenu(){
        TextView[] items={shortcutMove,shortcutRemove};for(int i=0;i<items.length;i++){items[i].setBackground(round(i==menuAction?WHITE:VelaTheme.RAISED,20));items[i].setTextColor(i==menuAction?BG:WHITE);}
    }
    private void closeShortcutMenu(boolean restoreFocus){
        if(menuPackage==null)return;String pkg=menuPackage;menuPackage=null;menuSnapshot=null;menuConfirmArmed=false;shortcutMenu.setVisibility(GONE);styleSidebar();
        if(restoreFocus){refreshSidebarApps();int slot=Arrays.asList(sidePackages).indexOf(pkg);focusNearbyApp(slot);}
    }
    private void focusNearbyApp(int slot){
        int start=Math.max(0,Math.min(slot,sidePackages.length));
        for(int i=start;i<sidePackages.length;i++)if(availableApps[i]){appButtons.get(i).requestFocus();return;}
        for(int i=start-1;i>=0;i--)if(availableApps[i]){appButtons.get(i).requestFocus();return;}
        sideButtons.get(4).requestFocus();
    }
    private boolean moveFromShortcutMenu(){
        if(menuPackage==null)return false;String pkg=menuPackage;boolean current=Arrays.equals(menuSnapshot,SidebarApps.slots(activity));closeShortcutMenu(false);refreshSidebarApps();
        int slot=Arrays.asList(sidePackages).indexOf(pkg);
        if(!current||slot<0||!availableApps[slot]){focusNearbyApp(slot);note(Ui.tr("Os acessos mudaram. Tente novamente.","Shortcuts changed. Please try again.","Los accesos han cambiado. Vuelve a intentarlo."));return false;}
        View button=appButtons.get(slot);button.requestFocus();return beginReorder(button);
    }
    private void removeFromShortcutMenu(){
        if(menuPackage==null)return;int slot=Arrays.asList(menuSnapshot).indexOf(menuPackage);
        boolean removed=SidebarApps.remove(activity,menuSnapshot,menuPackage);closeShortcutMenu(false);refreshSidebarApps();focusNearbyApp(slot);
        note(removed?Ui.tr("Acesso removido. O app continua instalado.","Shortcut removed. The app stays installed.","Acceso quitado. La app sigue instalada."):Ui.tr("Os acessos mudaram. Tente novamente.","Shortcuts changed. Please try again.","Los accesos han cambiado. Vuelve a intentarlo."));
    }
    private void updateReorderHint(){
        int count=0,position=0;for(int i=0;i<availableApps.length;i++)if(availableApps[i]){count++;if(i==reorderSlot)position=count;}
        reorderHint.setText(Ui.tr("Ordenar apps · ↑↓ Mover · OK Salvar · Voltar Cancelar", "Reorder apps · ↑↓ Move · OK Save · Back Cancel", "Ordenar apps · ↑↓ Mover · OK Guardar · Atrás Cancelar")+"   "+position+" / "+count);
    }
    private void swapSidebarApps(int from,int to){
        String pkg=sidePackages[from];sidePackages[from]=sidePackages[to];sidePackages[to]=pkg;
        boolean available=availableApps[from];availableApps[from]=availableApps[to];availableApps[to]=available;
        Collections.swap(appButtons,from,to);Collections.swap(appLabels,from,to);Collections.swap(appIcons,from,to);
    }
    private void moveReorder(boolean down){
        int next=reorderSlot+(down?1:-1);while(next>=0&&next<sidePackages.length&&!availableApps[next])next+=down?1:-1;
        if(next<0||next>=sidePackages.length)return;
        swapSidebarApps(reorderSlot,next);reorderSlot=next;layoutSidebarApps();updateReorderHint();
    }
    private void finishReorder(boolean save){
        if(reorderOriginal==null)return;
        String[] original=reorderOriginal;String moved=sidePackages[reorderSlot];
        boolean saved=save&&SidebarApps.reorder(activity,original,sidePackages);
        reorderOriginal=null;reorderSlot=-1;reorderConfirmArmed=false;reorderHint.setVisibility(GONE);
        if(!saved)for(int i=0;i<original.length;i++)if(!original[i].equals(sidePackages[i])){
            for(int j=i+1;j<sidePackages.length;j++)if(original[i].equals(sidePackages[j])){swapSidebarApps(i,j);break;}
        }
        layoutSidebarApps();refreshSidebarApps();
        if(firstHome!=null)firstPins();
        for(int i=0;i<sidePackages.length;i++)if(sidePackages[i].equals(moved)&&availableApps[i]){appButtons.get(i).requestFocus();appButtons.get(i).requestRectangleOnScreen(new Rect(0,0,appButtons.get(i).getWidth(),appButtons.get(i).getHeight()),true);break;}
        if(active&&!closed)note(saved?Ui.tr("Ordem salva.","Order saved.","Orden guardado."):save?Ui.tr("Os acessos mudaram. Tente novamente.","Shortcuts changed. Please try again.","Los accesos han cambiado. Vuelve a intentarlo."):Ui.tr("Ordem anterior mantida.","Previous order kept.","Orden anterior conservado."));
    }
    private void moveSidebarApp(int slot,boolean down){
        int next=slot+(down?1:-1);while(next>=0&&next<sidePackages.length&&!availableApps[next])next+=down?1:-1;
        View target=next>=0&&next<sidePackages.length?appButtons.get(next):sideButtons.get(down?4:3);target.requestFocus();
    }
    private void openYouTubeContent(){
        if(toolsLayer!=null){((HomeActivity)activity).afterTools(v->v.openYouTubeContent());return;}
        boolean entering=panels!=null||livePage||filter!=3;
        if(panels!=null){closePanel(false);resume();}
        if(livePage){leaveLiveTv();resume();}
        changeFilter(3);setSidebar(false);focusSection(entering);loadYouTube();
    }
    private void enableYouTube(){if(activity.checkSelfPermission(TvSuggestions.PERMISSION)!=PackageManager.PERMISSION_GRANTED)activity.requestPermissions(new String[]{TvSuggestions.PERMISSION},80);else loadYouTube();}
    private void updateAccount(){
        String name=plex.connected()?plex.name():Ui.tr("Conectar biblioteca","Connect library","Conectar biblioteca");
        String top=plex.connected()?name:L10n.text("Library");
        String bottom=plex.connected()?plex.provider()+Ui.tr(" · Conectado"," · Connected"," · Conectado"):L10n.text("Choose server");
        if(plex.both()){
            top=plex.serverName(false);
            bottom=plex.serverName(true);
        }
        accountTitle.setText(top);accountInitial.setText(name.isEmpty()?"P":name.substring(0,name.offsetByCodePoints(0,1)).toUpperCase(Ui.locale()));
        serverLabel.setText(bottom);
        account.setContentDescription(name+" · "+Ui.tr("Alterar biblioteca","Change library","Cambiar biblioteca"));
        if(!active)return;
        String key=plex.profileKey();
        if(key.equals(accountImageKey)&&accountIcon.getDrawable()!=null)return;
        if(key.equals(accountRequestKey)&&avatarRequest!=null&&avatarRequest.pending())return;
        if(avatarRequest!=null)avatarRequest.cancel();
        int epoch=++accountGeneration;accountIcon.setImageDrawable(null);accountInitial.setVisibility(VISIBLE);accountImageKey="";
        if(key.isEmpty())return;
        accountRequestKey=key;
        avatarRequest=images.loadAvatar(bitmap->{if(active&&!closed&&epoch==accountGeneration&&key.equals(plex.profileKey())){accountIcon.setImageBitmap(bitmap);accountInitial.setVisibility(GONE);accountImageKey=key;}});
    }
    private String libraryIdentity(){return plex.home("both").identity()+"|home:"+homeLibrary.identity();}
    private boolean applyAppearance(){
        comfortable=Visuals.prefs(activity).getBoolean("comfortable",false)||VelaReading.scale(activity)>1.05f;
        cinemaEnabled=Visuals.prefs(activity).getBoolean("cinemaIdle",false);
        String key=Appearance.signature(activity)+"|"+comfortable+"|"+Visuals.light(activity)
                +"|"+Visuals.prefs(activity).getBoolean("cleanPosters",false);if(key.equals(appearanceKey))return false;appearanceKey=key;
        int shade=Appearance.backdropIndex(activity);backdrop.setAlpha(VelaStyle.minimal(activity)?0f:1f);backdropShade.setAlpha(shade==0?.30f:0);backdropLeft.setAlpha(shade==2?.75f:1);backdropBottom.setAlpha(shade==2?.82f:1);

        play.setBackground(round(Appearance.accent(activity),30));styleSidebar();
        return true;
    }
    void resume(){
        if(panels!=null){startHeader();resumeSidebarApps();panels.resume();styleSidebar();return;}
        if(livePage){startHeader();resumeSidebarApps();liveTv.resume();return;}
        active=true;
        Updates.observe(updateListener);updateAvailable();
        boolean rebuild=applyAppearance();
        startHeader();
        resumeSidebarApps();
        String id=libraryIdentity();
        if(!id.equals(displayedServer)){homePoster=homeResume=null;cancelCatalog();catalogError=false;catalogSections=Collections.emptyList();catalogSection=null;resetCatalogPage();catalogQueries.clear();catalogQuery=new CatalogFilters.Query();requestedSection="";requestedOffset=0;selected=null;images.clear();displayedServer=id;collectionGeneration++;if(collectionWork!=null)collectionWork.cancel(true);collectionRows.clear();homeRows.clear();extraResume=Collections.emptyList();collectionSignature="";films=homeLibrary.cached();refreshedAt=0;libraryDirty=false;rebuild=true;}
        // The completed request has already replaced films. A resume-only refresh
        // does not rewrite the poster cache, which can still hold older progress.
        else if(libraryDirty){libraryDirty=false;rebuild|=!browsing();}
        if(rebuild)showFilms();
        else if(artReleased||heroBitmap==null||(selected!=null&&!hasHero(selected))){artReleased=false;if(selected!=null)selectFilm(selected);requestPostersNow();}
        else{
            // A short interruption can pause callbacks without releasing the backdrop.
            // Rebind only missing artwork, leaving visible and in-flight requests alone.
            if(selected!=null&&!selected.tvSource&&!android.text.TextUtils.isEmpty(selected.logo)
                    &&titleLogo.getDrawable()==null&&(logoRequest==null||!logoRequest.pending()))
                loadTitleLogo(selected,imageGeneration);
            if(queueHero()&&resumeStrip!=null&&resumeStrip.getVisibility()==GONE)resumeStrip.bind(resumeQueue,resumeIndex);
            requestPostersNow();
        }
        if(nightHome&&!queueHero()&&synopsis.getVisibility()!=VISIBLE){
            main.removeCallbacks(synopsisJob);
            main.postDelayed(synopsisJob,190);
        }
        updateAccount();loadCollections();
        loadWatchNext();
        if(sidebarOpen&&sidebarFocused()){
            View focus=activity.getCurrentFocus();
            if(focus==account||sideButtons.contains(focus)||appButtons.contains(focus))
                sidebarFocus(focus,sideButtons.indexOf(focus));
        }
        updatePager();
        if(homeLibrary.connected()&&(films.isEmpty()||SystemClock.elapsedRealtime()-refreshedAt>60_000))refresh();
        if(browsing()&&plex.connected()&&catalogPage==null&&!catalogLoading)loadCatalog(requestedSection,requestedOffset,false);
    }
    void pause(){finishEntry();if(resumeStrip!=null)resumeStrip.clear();wakeCinema();clearSynopsis();pausePreview();stopShelfMotion();main.removeCallbacks(tick);if(detailSheet!=null)closeOverlay();cancelDetails();collectionGeneration++;if(collectionWork!=null){collectionWork.cancel(true);collectionWork=null;}if(panels!=null){closeShortcutMenu(false);finishReorder(false);confirmHeld=false;consumeConfirmUp=false;headerStatus.stop();panels.pause();return;}if(livePage){headerStatus.stop();liveTv.pause();return;}if(filterSheet!=null)closeOverlay();active=false;Updates.forget(updateListener);if(installedApps!=null)closeOverlay();accountGeneration++;if(avatarRequest!=null)avatarRequest.cancel();avatarRequest=null;accountRequestKey="";headerStatus.stop();cancelCatalog();closeShortcutMenu(false);finishReorder(false);confirmHeld=false;consumeConfirmUp=false;for(View button:appButtons){button.cancelLongPress();button.setPressed(false);}main.removeCallbacks(tick);cancelPosterPass();if(heroLoad!=null){main.removeCallbacks(heroLoad);heroLoad=null;}}
    private void updateAvailable(){
        if(!active)return;ReleaseFeed.Release release=Updates.available(activity);
        updateHint.setVisibility(release==null?GONE:VISIBLE);
        if(release!=null)updateHint.setText("Vela "+release.version+Ui.tr(" disponível · Ajustes → Informações → Atualizações"," available · Settings → Information → Updates"," disponible · Ajustes → Información → Actualizaciones"));
    }
    void releaseImages(){
        if(previewVisible)pausePreview();
        cancelPosterPass();imageGeneration++;posterGeneration++;artReleased=true;if(heroLoad!=null){main.removeCallbacks(heroLoad);heroLoad=null;}
        if(resumeStrip!=null)resumeStrip.clear();
        backdrop.animate().cancel();images.clear();heroBitmap=null;heroKey="";heroArtPath="";heroServer="";backdrop.setImageDrawable(null);if(sidebarOpen)syncSidebarScene();titleLogo.setImageDrawable(null);titleLogo.setVisibility(GONE);title.setVisibility(VISIBLE);
        accountGeneration++;avatarRequest=null;accountImageKey="";accountRequestKey="";accountIcon.setImageDrawable(null);accountInitial.setVisibility(VISIBLE);
        for(ImageView image:posterImages)image.setImageDrawable(null);
        for(int i=0;i<posterRequests.size();i++)posterRequests.set(i,null);
        releaseAppsGrid();overlay.removeAllViews();overlay.setVisibility(GONE);overlayReturn=null;
        surface.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);sidebar.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);if(panels!=null)panels.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
    }
    void trimMemory(){if(liveTv!=null)liveTv.trimMemory();if(panels!=null){panels.trimMemory();releaseImages();return;}if(!active)releaseImages();else{images.trim();if(installedApps!=null)installedApps.trim();}}
    static int cardWidth(int width,int pixels){
        if(pixels<=0||pixels>=1920)return width;
        // Allow 8% above the physical width for focus zoom (up to 5.5%) and rounding.
        return Math.min(width,(int)Math.ceil(width*(pixels/1920.0)*1.08));
    }
    private void loadVisiblePosters(){
        if(!active||closed)return;
        int epoch=posterGeneration,pixels=getResources().getDisplayMetrics().widthPixels;
        for(int i=0;i<posterImages.size();i++){
            ImageView image=posterImages.get(i);
            if(!posterVisible(i)){
                if(posterRequests.get(i)!=null){posterRequests.get(i).cancel();posterRequests.set(i,null);}
                if(image.getDrawable()!=null)image.setImageDrawable(null);
                continue;
            }
            CinemaImages.Request request=posterRequests.get(i);
            if(image.getDrawable()!=null||(request!=null&&request.pending()))continue;
            PlexClient.Film film=posterFilms.get(i);boolean external=film.tvSource;
            final int slot=i;
            CinemaImages.Ready ready=b->{if(active&&!closed&&epoch==posterGeneration&&slot<posterImages.size()&&posterImages.get(slot)==image&&posterVisible(slot))image.setImageBitmap(b);};
            ViewGroup.LayoutParams picture=((View)image.getParent()).getLayoutParams();
            int width=cardWidth(picture.width,pixels);
            int height=(picture.height*width+picture.width-1)/picture.width;
            String path=filter==0&&film.continuing&&film.art!=null&&!film.art.isEmpty()?film.art:film.thumb;
            posterRequests.set(i,external?images.loadTv(path,width,height,ready):images.load(path,width,height,ready));
        }
    }
    private boolean posterVisible(int i){
        HorizontalScrollView rail=posterRails.get(i);View card=cards.get(i),row=(View)rail.getParent();
        int ahead=nightHome?48:200;
        int left=rail.getScrollX()-ahead,right=rail.getScrollX()+rail.getWidth()+ahead;
        int top=shelvesScroll.getScrollY(),bottom=top+shelvesScroll.getHeight();
        int cardTop=row.getTop()+rail.getTop()+card.getTop(),cardBottom=row.getTop()+rail.getTop()+card.getBottom();
        return card.getRight()>=left&&card.getLeft()<=right&&cardBottom>top&&cardTop<bottom;
    }
    private void cancelPosterPass(){main.removeCallbacks(visiblePosters);postersScheduled=false;}
    private void requestPostersNow(){cancelPosterPass();postersScheduled=main.post(visiblePosters);}
    private void schedulePosters(){
        // Repeated D-pad events must not keep pushing the first visible load into the future.
        if(active&&!closed&&!postersScheduled)postersScheduled=main.postDelayed(visiblePosters,48);
    }
    void destroy(){closed=true;pause();if(panels!=null){panels.destroy();panels=null;}if(liveTv!=null){liveTv.destroy();liveTv=null;}images.close();io.shutdownNow();main.removeCallbacksAndMessages(null);}
    void reset(){reset(true);}
    void reset(boolean resumeNow){
        homePoster=homeResume=null;
        closeShortcutMenu(false);finishReorder(false);closeOverlay();
        if(openStart())return;
        boolean entering=resumeNow&&(panels!=null||livePage||filter!=0);
        if(panels!=null)closePanel(false);
        if(livePage)leaveLiveTv();
        // An intent delivered to a paused activity is followed by onResume.
        // Leave that callback in charge of the single refresh, including any
        // changes made while another app was on top.
        if(resumeNow||filter!=0||firstHome==null)changeFilter(0);
        if(resumeNow)resume();
        setSidebar(false);
        focusSection(entering);
    }
    void loadYouTube(){loadWatchNext();io.execute(()->{List<PlexClient.Film> fresh=TvSuggestions.youtube(activity);main.post(()->{if(!closed){youtube=fresh;if(filter==3&&active)showFilms();}});});}
    private List<PlexClient.Film> extraResume=Collections.emptyList();
    private void loadWatchNext(){
        int epoch=++watchGeneration;
        if(!VelaLayout.visible(activity,"resume")||!VelaLayout.appResume(activity)){
            applyWatchNext(Collections.emptyList());
            return;
        }
        Set<String> linked=new HashSet<>();
        for(String key:Arrays.asList(VelaLayout.PLEX,VelaLayout.JELLYFIN))if(plex.linked(key))linked.add(key);
        io.execute(()->{
            List<PlexClient.Film> fresh=ContinueWatching.read(activity,linked);
            main.post(()->{if(!closed&&active&&epoch==watchGeneration)applyWatchNext(fresh);});
        });
    }
    private void applyWatchNext(List<PlexClient.Film> fresh){
        if(ContinueWatching.sameEntries(watchNext,fresh))return;
        watchNext=fresh;
        if(filter==0&&active)showFilms();
    }
    private boolean basePosters(){return VelaLayout.visible(activity,"recent")||VelaLayout.visible(activity,"library");}
    private boolean baseResume(){return VelaLayout.visible(activity,"resume")&&((homeLibrary.uses(VelaLayout.PLEX)&&VelaLayout.service(activity,VelaLayout.PLEX,true))||(homeLibrary.uses(VelaLayout.JELLYFIN)&&VelaLayout.service(activity,VelaLayout.JELLYFIN,true)));}
    private void applyLibrary(List<PlexClient.Film> fresh){
        // Keep the focused card and its pending artwork when the cache was already
        // current. An empty successful response must still clear any loading error.
        if(!fresh.isEmpty()&&ContinueWatching.sameEntries(films,fresh)){
            retryMissingArt();
            return;
        }
        films=fresh;
        if(active&&filter==0)showFilms();
        else libraryDirty=true;
    }
    private void refresh(){
        if(loading)return;
        refreshedAt=SystemClock.elapsedRealtime();
        boolean posters=basePosters();
        if(!posters&&!baseResume()){
            if(!films.isEmpty())applyLibrary(Collections.emptyList());
            return;
        }
        loading=true;
        String server=libraryIdentity();
        // Resume and the periodic tick already scheduled the extra rows. A fast
        // library response must not cancel and restart their network requests.
        io.execute(()->{
            List<PlexClient.Film> result;
            try{result=posters?homeLibrary.library():homeLibrary.resume();}
            catch(Exception unavailable){result=null;}
            List<PlexClient.Film> fresh=result;
            main.post(()->{
                loading=false;
                if(closed||watchedBusy)return;
                // Both servers can remain linked when the user changes provider.
                // A resume that raced this load may have skipped its refresh.
                if(!server.equals(libraryIdentity())){
                    refreshedAt=0;
                    if(active&&filter==0&&homeLibrary.connected())refresh();
                    return;
                }
                if(fresh!=null)applyLibrary(fresh);
                else if(films.isEmpty()&&filter==0)rowNote.setText(Ui.tr("Não foi possível ler sua biblioteca. Confira o servidor ou conecte novamente.","Could not read your library. Check the server or link again.","No se ha podido leer tu biblioteca. Comprueba el servidor o vuelve a vincularlo."));
            });
        });
    }

    private static <K> boolean sameRows(Map<K,List<PlexClient.Film>> old,Map<K,List<PlexClient.Film>> fresh){
        if(old.size()!=fresh.size())return false;
        if(old.isEmpty())return true;
        Iterator<Map.Entry<K,List<PlexClient.Film>>> before=old.entrySet().iterator();
        for(Map.Entry<K,List<PlexClient.Film>> row:fresh.entrySet()){
            Map.Entry<K,List<PlexClient.Film>> previous=before.next();
            if(row.getKey() instanceof LibraryCollection){
                LibraryCollection a=(LibraryCollection)row.getKey(),b=(LibraryCollection)previous.getKey();
                if(!a.key.equals(b.key)||!a.title.equals(b.title)||!a.account.equals(b.account)||!a.provider.equals(b.provider))return false;
            }else if(!row.getKey().equals(previous.getKey()))return false;
            if(!ContinueWatching.sameEntries(previous.getValue(),row.getValue()))return false;
        }
        return true;
    }

    private void loadCollections(){
        if(!active||closed||filter!=0)return;
        List<LibraryCollection> pins=homeLibrary.connected()&&VelaLayout.visible(activity,"library")?homeLibrary.pinnedCollections():Collections.emptyList();
        List<String> extra=new ArrayList<>();for(String key:VelaLayout.order(activity))if(VelaLayout.visible(activity,key)&&(VelaLayout.EXTRA_ROWS.contains(key)||Arrays.asList("recent","library").contains(key)&&!VelaLayout.rowSource(activity,key).equals(VelaLayout.source(activity))))extra.add(key);
        List<String> resumes=new ArrayList<>();if(VelaLayout.visible(activity,"resume"))for(String key:Arrays.asList(VelaLayout.PLEX,VelaLayout.JELLYFIN))if(homeLibrary.linked(key)&&VelaLayout.service(activity,key,homeLibrary.uses(key))&&!homeLibrary.uses(key))resumes.add(key);
        String signature=homeLibrary.home("both").identity()+"|"+extra+"|"+resumes;for(String key:extra)signature+="|"+VelaLayout.rowSource(activity,key);for(LibraryCollection p:pins)signature+="|"+p.identity();
        if(signature.equals(collectionSignature)&&SystemClock.elapsedRealtime()-collectionAt<300_000)return;
        collectionGeneration++;if(collectionWork!=null)collectionWork.cancel(true);final int token=collectionGeneration;
        final String requested=signature,account=homeLibrary.home("both").identity();
        if(pins.isEmpty()&&extra.isEmpty()&&resumes.isEmpty()){
            boolean changed=!extraResume.isEmpty()||!collectionRows.isEmpty()||!homeRows.isEmpty();
            extraResume=Collections.emptyList();collectionRows.clear();homeRows.clear();
            collectionSignature=signature;collectionAt=SystemClock.elapsedRealtime();
            if(changed)showFilms();
            return;
        }
        collectionWork=io.submit(()->{
            Map<LibraryCollection,List<PlexClient.Film>> found=new LinkedHashMap<>();Map<String,List<PlexClient.Film>> rows=new LinkedHashMap<>();List<PlexClient.Film> continuing=new ArrayList<>();boolean complete=true;
            for(String key:extra){if(Thread.currentThread().isInterrupted())return;rows.put(key,Collections.emptyList());try{List<PlexClient.Film> values=homeLibrary.home(VelaLayout.rowSource(activity,key)).homeFeed(key);rows.put(key,values);}catch(Exception unavailable){if(Thread.currentThread().isInterrupted())return;complete=false;}}
            for(String key:resumes){if(Thread.currentThread().isInterrupted())return;try{continuing.addAll(homeLibrary.home(key.equals(VelaLayout.PLEX)?"plex":"jellyfin").resume());}catch(Exception unavailable){if(Thread.currentThread().isInterrupted())return;complete=false;}}
            for(LibraryCollection p:pins){if(Thread.currentThread().isInterrupted())return;try{List<PlexClient.Film> values=homeLibrary.collectionHome(p);if(!values.isEmpty())found.put(p,values);}catch(Exception unavailable){if(Thread.currentThread().isInterrupted())return;complete=false;}}
            boolean success=complete;main.post(()->{
                if(!active||closed||token!=collectionGeneration||!account.equals(homeLibrary.home("both").identity()))return;
                collectionSignature=success?requested:"";
                collectionAt=SystemClock.elapsedRealtime();
                if(ContinueWatching.sameEntries(extraResume,continuing)&&sameRows(collectionRows,found)&&sameRows(homeRows,rows)){
                    if(success)retryMissingArt();
                    return;
                }
                extraResume=continuing;
                collectionRows.clear();collectionRows.putAll(found);
                homeRows.clear();homeRows.putAll(rows);
                if(filter==0)showFilms();
            });
        });
    }
    void resumeActivity(org.json.JSONObject item){
        String profile=VelaWorkspace.active(activity);if(!profile.equals(item.optString("profile")))return;
        Intent intent=VelaRecentActivity.intent(activity,item);if(intent!=null){launch(intent);return;}
        if(!item.optString("kind").equals("channel")){note(L10n.text("This activity is no longer available."));return;}
        String source=item.optString("scope");if(!source.equals(LiveTvData.source(activity))){note(L10n.text("This channel belongs to another source."));return;}
        VelaScreen requested=panels==null?null:panels.screen;
        io.execute(()->{LiveTvData.Channel found=null;try{found=TvChannelLibrary.resolveActivity(activity,source,item.optString("key"),item.optString("title"));}catch(Exception unavailable){}
            LiveTvData.Channel result=found;main.post(()->{
                if(closed||!((HomeActivity)activity).foreground()||!profile.equals(VelaWorkspace.active(activity))||(panels==null?null:panels.screen)!=requested)return;
                if(!source.equals(LiveTvData.source(activity))){note(L10n.text("This channel belongs to another source."));return;}
                if(result!=null)searchChannel(result);else note(L10n.text("This channel is no longer available."));
            });
        });
    }
    private boolean emptyFilter(){
        return browsing()&&catalogPage!=null&&catalogPage.films.isEmpty()&&catalogPage.offset==0&&
                catalogSection!=null&&catalogQuery.count()>0&&!catalogError&&!catalogLoading;
    }
    private boolean inlineCatalogue(){
        return browsing()&&catalogSection!=null&&pager.getVisibility()==VISIBLE;
    }
    private int sectionPosterWidth(){return Appearance.posterWidth(activity)+46;}
    private boolean browsing(){return filter==1||filter==2||filter==4;}
    private boolean accepts(PlexClient.Section section,int kind){return kind==4||(kind==1&&section.type.equals("movie"))||(kind==2&&section.type.equals("show"));}
    private void resetCatalogPage(){catalogPage=null;catalogHistory.clear();}
    private void cancelCatalog(){catalogGeneration++;catalogLoading=false;if(catalogWork!=null){catalogWork.cancel(true);catalogWork=null;}}
    private void changeFilter(int kind){
        if(filterSheet!=null)closeOverlay();cancelCatalog();
        if(kind!=filter){lastCatalogControl=null;resetCatalogPage();requestedOffset=0;requestedSection=catalogSection!=null&&accepts(catalogSection,kind)?catalogSection.key:"";}
        if(catalogSection!=null&&!accepts(catalogSection,kind))catalogSection=null;
        filter=kind;catalogError=false;showFilms();if(kind==0)loadCollections();
        if(browsing()&&plex.connected()&&catalogPage==null)loadCatalog(requestedSection,0,false);
    }
    private void loadCatalog(String sectionKey,int offset,boolean focusCards){
        if(!active||closed||!browsing()||!plex.connected())return;
        cancelCatalog();catalogLoading=true;catalogError=false;requestedSection=sectionKey;requestedOffset=offset;updatePager();
        final int epoch=catalogGeneration,kind=filter;final String server=plex.identity();
        final List<PlexClient.Section> known=catalogSections;final Map<String,CatalogFilters.Query> queries=new HashMap<>();for(Map.Entry<String,CatalogFilters.Query> e:catalogQueries.entrySet())queries.put(e.getKey(),e.getValue().copy());
        catalogWork=io.submit(()->{
            try{
                List<PlexClient.Section> sections=known.isEmpty()?plex.sections():known;
                PlexClient.Section chosen=null;
                for(PlexClient.Section s:sections)if(accepts(s,kind)){if(chosen==null)chosen=s;if(s.key.equals(sectionKey)){chosen=s;break;}}
                final PlexClient.Section section=chosen;
                final CatalogFilters.Query query=section==null?new CatalogFilters.Query():queries.getOrDefault(section.key,new CatalogFilters.Query());
                final PlexClient.LibraryPage page=section==null?null:plex.page(section,offset,query);
                main.post(()->{
                    if(closed||!active||epoch!=catalogGeneration||filter!=kind||!server.equals(plex.identity()))return;
                    if(catalogPage!=null&&page!=null&&section.key.equals(catalogSection.key))
                        catalogHistory.arrived(catalogPage.offset,page.offset);
                    else catalogHistory.clear();
                    catalogLoading=false;catalogWork=null;catalogSections=sections;catalogSection=section;catalogPage=page;catalogQuery=query;
                    if(section!=null)requestedSection=section.key;
                    selected=null;showFilms();
                    if(section==null)rowNote.setText(Ui.tr("Não há bibliotecas de filmes ou séries disponíveis nesta categoria.","No movie or series libraries available in this category.","No hay bibliotecas de películas o series disponibles en esta categoría."));
                    if(focusCards&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE){
                        if(!cards.isEmpty())cards.get(0).requestFocus();
                        else if(emptyFilter()||!libraryChooser.isEnabled())play.requestFocus();
                        else libraryChooser.requestFocus();
                    }
                });
            }catch(Exception ignored){main.post(()->{if(!closed&&active&&epoch==catalogGeneration){catalogLoading=false;catalogWork=null;catalogError=true;updatePager();if(catalogPage==null)rowNote.setText(Ui.tr("Não foi possível carregar. Selecione Tentar novamente.","Could not load. Select Retry.","No se ha podido cargar. Selecciona Reintentar."));}});}
        });
    }
    // Home and direct TV starts need no library controls. Keep the pager's
    // position in the surface, and build its children only on entering a catalogue.
    private void ensureCatalogControls(){
        if(catalogControls!=null)return;
        libraryChooser=button("",21);libraryChooser.setOnClickListener(v->showLibrarySections());
        catalogFilter=button("",20);catalogFilter.setOnClickListener(v->showCatalogFilters(false));
        catalogSort=button("",20);catalogSort.setOnClickListener(v->showCatalogFilters(true));
        pageStatus=text("",20,DIM,Ui.medium);pageStatus.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        pagePrevious=button(L10n.text("‹ Previous"),20);
        pagePrevious.setOnClickListener(v->{
            if(!catalogLoading&&catalogPage!=null&&catalogHistory.hasPrevious())
                loadCatalog(catalogSection.key,catalogHistory.previous(),true);
        });
        pageNext=button(L10n.text("Next ›"),20);
        pageNext.setOnClickListener(v->{
            if(catalogLoading)return;
            if(catalogError)loadCatalog(requestedSection,requestedOffset,true);
            else if(catalogPage!=null&&catalogPage.hasNext())loadCatalog(catalogSection.key,catalogPage.nextOffset(),true);
        });
        catalogControls=new TextView[]{libraryChooser,catalogFilter,catalogSort,pagePrevious,pageNext};
        for(TextView control:catalogControls){
            pager.addView(control,new LayoutParams(1,1));
            control.setNextFocusUpId(play.getId());
            control.setOnKeyListener(this::catalogKey);
        }
        pager.addView(pageStatus,new LayoutParams(1,1));
        // A continuous command strip sits above the artwork. Page actions remain
        // separate so the source, filters and order are easy to scan together.
        View strip=new View(activity);
        GradientDrawable base=VelaTheme.shape(0xB6212225,30);
        base.setStroke(1,VelaTheme.LINE);strip.setBackground(base);
        pager.addView(strip,0,new LayoutParams(954,58));
        setBounds(libraryChooser,2,2,362,54);
        setBounds(catalogFilter,372,2,208,54);
        setBounds(catalogSort,588,2,364,54);
        for(int x:new int[]{367,583}){
            View line=new View(activity);line.setBackgroundColor(0x32FFFFFF);
            pager.addView(line,new LayoutParams(1,24));setBounds(line,x,17,1,24);
        }
        pageStatus.setSingleLine();pageStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pageStatus.setAutoSizeTextTypeUniformWithConfiguration(17,23,1,TypedValue.COMPLEX_UNIT_PX);
        pageStatus.setTypeface(Ui.medium);pageStatus.setFontFeatureSettings("tnum");
        setBounds(pagePrevious,1244,2,180,54);setBounds(pageNext,1436,2,210,54);
        pageButton(pagePrevious);pageButton(pageNext);
        catalogueButton(libraryChooser,VelaTheme.Mark.LIBRARY);
        catalogueButton(catalogFilter,VelaTheme.Mark.TUNE);
        catalogueButton(catalogSort,VelaTheme.Mark.SORT);
    }
    private void updatePager(){
        if(browsing())ensureCatalogControls();
        boolean visible=browsing()&&plex.connected();pager.setVisibility(visible?VISIBLE:GONE);if(!visible)return;
        libraryChooser.setText(catalogSection==null?Ui.tr("Escolher biblioteca ▾","Choose library ▾","Elegir biblioteca ▾"):catalogSection.title+" ▾");
        catalogFilter.setText(Ui.tr("Filtros","Filters","Filtros")+(catalogQuery.count()==0?" ▾":" · "+catalogQuery.count()+" ▾"));catalogSort.setText((catalogQuery.descending&&(catalogQuery.sort.isEmpty()||catalogQuery.sort.equals("addedAt")||catalogQuery.sort.equals("DateCreated"))?Ui.tr("Últimas adições","Latest additions","Últimas subidas"):CatalogFilterSheet.sortLabel(catalogQuery.sort,catalogQuery.sort)+(catalogQuery.descending?" ↓":" ↑"))+" ▾");catalogFilter.setEnabled(!catalogLoading&&catalogSection!=null);catalogSort.setEnabled(!catalogLoading&&catalogSection!=null);catalogFilter.setAlpha(catalogFilter.isEnabled()?1:.55f);catalogSort.setAlpha(catalogSort.isEnabled()?1:.55f);
        boolean available=false;
        for(PlexClient.Section candidate:catalogSections)if(accepts(candidate,filter)){available=true;break;}
        libraryChooser.setEnabled(!catalogLoading&&available);libraryChooser.setAlpha(libraryChooser.isEnabled()?1:.55f);
        String status=catalogLoading?Ui.tr("Carregando…","Loading…","Cargando…"):catalogError?Ui.tr("Sem conexão · Tentar novamente","Offline · Retry","Sin conexión · Reintentar"):"";
        if(status.isEmpty()&&catalogPage!=null){int start=catalogPage.received==0?0:catalogPage.offset+1,end=catalogPage.offset+catalogPage.received;status=start+"–"+end+(catalogPage.total<0?"":Ui.tr(" de "," of "," de ")+catalogPage.total);}
        boolean pages=catalogPage!=null&&(catalogHistory.hasPrevious()||catalogPage.hasNext());
        if(!catalogLoading&&!catalogError&&pages&&status.length()<=15)status="CH +/−    ·    "+status;
        pageStatus.setText(status);
        pagePrevious.setEnabled(!catalogLoading&&catalogPage!=null&&catalogHistory.hasPrevious());pagePrevious.setAlpha(pagePrevious.isEnabled()?1:.4f);
        pageNext.setText(catalogError?Ui.tr("Tentar novamente","Retry","Reintentar"):Ui.tr("Seguinte ›","Next ›","Siguiente ›"));
        pageNext.setEnabled(!catalogLoading&&(catalogError||(catalogPage!=null&&catalogPage.hasNext())));pageNext.setAlpha(pageNext.isEnabled()?1:.4f);
        boolean paging=pageNext.isEnabled()||pagePrevious.isEnabled()||
                (catalogLoading&&catalogPage!=null&&(catalogHistory.hasPrevious()||catalogPage.hasNext()));
        pagePrevious.setVisibility(paging?VISIBLE:GONE);
        pageNext.setVisibility(paging?VISIBLE:GONE);
        boolean singlePage=!paging&&!catalogLoading&&catalogPage!=null&&!catalogPage.films.isEmpty();
        setBounds(pageStatus,paging?964:1000,0,paging?262:632,58);
        if(singlePage&&!catalogError){
            int index=cards.indexOf(activity.getCurrentFocus());
            pageStatus.setText((1+Math.max(0,index))+" / "+catalogPage.films.size());
        }
        pageStatus.setVisibility(paging||catalogLoading||singlePage?VISIBLE:GONE);
    }
    private void showCatalogFilters(boolean sorting){
        if(catalogLoading||catalogSection==null)return;final String identity=plex.identity(),section=catalogSection.key;PlexClient.Section source=catalogSection;
        startDetailOverlay(sorting?catalogSort:catalogFilter);
        pageTitle.setText(sorting?Ui.tr("Ordenar biblioteca","Sort library","Ordenar biblioteca"):Ui.tr("Filtrar biblioteca","Filter library","Filtrar biblioteca"));
        filterSheet=new CatalogFilterSheet(activity,plex,source,catalogQuery,sorting,io,query->{if(!active||closed||!identity.equals(plex.identity())||catalogSection==null||!section.equals(catalogSection.key))return;catalogQueries.put(section,query.copy());catalogQuery=query;closeOverlay();resetCatalogPage();selected=null;showFilms();loadCatalog(section,0,true);},this::closeOverlay);LayoutParams p=new LayoutParams(1790,870);p.topMargin=38;overlay.addView(filterSheet,p);
    }
    private void releaseFilterSheet(){if(filterSheet!=null){filterSheet.release();filterSheet=null;}}
    private boolean firstPoster(View view){for(Shelf row:shelves)if(!row.items.isEmpty()&&view==row.items.get(0))return true;return false;}
    private void showLibrarySections(){
        if(catalogLoading||!libraryChooser.isEnabled())return;
        TextView close=startDetailOverlay(libraryChooser);close.setVisibility(VISIBLE);
        pageTitle.setText(Ui.tr("Suas bibliotecas","Your libraries","Tus bibliotecas"));
        ScrollView scroll=new ScrollView(activity);LayoutParams sp=new LayoutParams(1000,812);sp.leftMargin=72;sp.topMargin=44;overlay.addView(scroll,sp);
        LinearLayout list=new LinearLayout(activity);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(8,8,32,16);scroll.addView(list);
        View chosen=null;
        for(PlexClient.Section section:catalogSections)if(accepts(section,filter)){
            boolean current=catalogSection!=null&&section.key.equals(catalogSection.key);
            TextView item=button(section.title+" · "+(section.type.equals("movie")?Ui.tr("Filmes","Movies","Películas"):Ui.tr("Séries","Series","Series")),23);
            VelaTheme.toolbar(item,current?VelaTheme.Mark.CHECK:VelaTheme.Mark.LIBRARY);
            item.setSelected(current);item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            item.setPadding(26,0,26,0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,78);p.bottomMargin=8;list.addView(item,p);
            item.setOnClickListener(v->{
                closeOverlay();
                if(!current||catalogPage==null||catalogError)loadCatalog(section.key,0,true);
            });
            if(chosen==null||current)chosen=item;
        }
        if(chosen!=null)chosen.requestFocus();
    }
    // Text views have no font padding. Match the baseline of their centred
    // single lines even when Reading enlarges the label and count differently.
    private static int rowBaselineShift(TextView heading,TextView secondary){
        Paint a=heading.getPaint(),b=secondary.getPaint();
        return Math.round((b.ascent()+b.descent()-a.ascent()-a.descent())*.5f);
    }
    private final class Shelf {
        final FrameLayout root=new FrameLayout(activity);
        final HorizontalScrollView rail=new HorizontalScrollView(activity);
        final LinearLayout posters=new LinearLayout(activity);
        final List<View> items=new ArrayList<>();final TextView headingLabel,counter;final View marker;private boolean rowActive;private int position=-1;
        void focus(boolean active,int slot){
            if(rowActive==active&&(!active||position==slot))return;
            int previous=position;
            position=active?slot:-1;
            if(rowActive!=active){
                rowActive=active;
                int accent=Appearance.accent(activity);
                headingLabel.setTextColor(active?(filter==0?accent:VelaTheme.cue(accent)):VelaTheme.WHITE);
                int duration=Visuals.duration(activity,130);
                if(marker!=null){
                    marker.animate().cancel();
                    marker.animate().alpha(active?.85f:0).scaleX(active?1:.6f).setDuration(duration).start();
                }
                counter.animate().cancel();
                counter.animate().alpha(active?1:0).setDuration(duration).start();
            }
            if(active)counter.setText((slot+1)+" / "+items.size());
            if(active&&inlineCatalogue()&&!catalogLoading&&!catalogError&&pagePrevious.getVisibility()!=VISIBLE&&pageNext.getVisibility()!=VISIBLE){
                pageStatus.setText(counter.getText());
            }
            if(active&&previous>=0){
                ((VelaPosterCard)items.get(previous)).context(true,true);
                ((VelaPosterCard)items.get(slot)).context(false,true);
                return;
            }
            int left=rail.getScrollX(),right=left+rail.getWidth();
            for(int i=0;i<items.size();i++){
                VelaPosterCard card=(VelaPosterCard)items.get(i);
                card.context(active&&i!=slot,card.getRight()>left&&card.getLeft()<right);
            }
        }
        Shelf(String heading,int railHeight,boolean actionFoot){
            rail.setTag(heading);
            boolean home=filter==0;
            int headingSize=nightHome?34:30;
            TextView label=text(heading,headingSize,VelaTheme.WHITE,Ui.displaySemibold);
            headingLabel=label;label.setPadding(16,0,16,0);
            label.setSingleLine();label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            VelaReading.textSize(label,headingSize);
            int measured=(int)Math.ceil(label.getPaint().measureText(heading));
            int labelWidth=Math.min(nightHome?874:1470,measured+32);
            LayoutParams lp=new LayoutParams(labelWidth,home?54:46);
            lp.leftMargin=8;lp.topMargin=home?ROW_LABEL_CENTER-27:9;root.addView(label,lp);
            counter=text("",home?23:21,VelaTheme.SECONDARY,Ui.medium);
            counter.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);counter.setAlpha(0);
            LayoutParams cp=new LayoutParams(132,38);
            if(home){
                // The row position itself is the active indicator on Home.
                marker=null;
                counter.setFontFeatureSettings("tnum");VelaReading.textSize(counter,23);
                cp.leftMargin=labelWidth+12;cp.topMargin=ROW_LABEL_CENTER-19+rowBaselineShift(label,counter);
            }else{
                cp.leftMargin=labelWidth+18;cp.topMargin=13;
                marker=new View(activity);marker.setBackground(round(VelaTheme.cue(Appearance.accent(activity)),2));
                marker.setAlpha(0);marker.setPivotX(0);
                LayoutParams mp=new LayoutParams(4,24);mp.leftMargin=7;mp.topMargin=21;root.addView(marker,mp);
            }
            root.addView(counter,cp);
            // Let the largest high-contrast frame grow into the empty area
            // above the pictures, without moving the artwork or other rows.
            int headroom=actionFoot?8:0;
            railHeight+=headroom;
            posters.setOrientation(LinearLayout.HORIZONTAL);posters.setClipChildren(false);posters.setClipToPadding(false);posters.setPadding(24,18+headroom,32,20);
            rail.setHorizontalScrollBarEnabled(false);rail.setSmoothScrollingEnabled(false);rail.setClipChildren(true);rail.setClipToPadding(true);rail.setOverScrollMode(OVER_SCROLL_NEVER);
            rail.setHorizontalFadingEdgeEnabled(true);rail.setFadingEdgeLength(64);rail.addView(posters,new HorizontalScrollView.LayoutParams(-2,railHeight));
            // The shelf viewport's single tree listener also observes horizontal scrolling.
            // The library selector already names this shelf. Keep controls and position on a single baseline.
            boolean integrated=inlineCatalogue();
            if(integrated){headingLabel.setVisibility(GONE);if(marker!=null)marker.setVisibility(GONE);counter.setVisibility(GONE);}
            LayoutParams rp=new LayoutParams(-1,railHeight);rp.topMargin=integrated?0:54-headroom;root.addView(rail,rp);
            shelfList.addView(root,new LinearLayout.LayoutParams(-1,railHeight+rp.topMargin+8));shelves.add(this);
        }
    }
    private void showFilms(){
        wakeCinema();clearSynopsis();duplicates.clear();hiddenCard=null;
        if(closed)return;LibraryClient displayedLibrary=filter==0?homeLibrary:plex;
        boolean restoreFocus=cards.contains(activity.getCurrentFocus());int previousScroll=restoreFocus?shelvesScroll.getScrollY():0;stopShelfMotion();PlexClient.Film restoreFilm=restoreFocus?selected:null;View restored=null;
        // A refresh behind the sidebar or a detail sheet must not keep an old
        // card (and its entire detached rail) alive just to restore focus.
        boolean returnToCard=overlayReturn instanceof VelaPosterCard;
        boolean lastWasCard=lastContent instanceof VelaPosterCard;
        int previousSlot=returnToCard||lastWasCard?cards.indexOf(returnToCard?overlayReturn:lastContent):-1;
        Position previousCard=previousSlot<0?null:new Position(posterFilms.get(previousSlot),previousSlot);
        if(returnToCard)overlayReturn=play;
        if(lastWasCard)lastContent=play;
        pageTitle.setText(filter==0?L10n.text("Home"):filter==1?L10n.text("Movies"):filter==2?L10n.text("Series"):filter==4?L10n.text("Library"):"YouTube");
        if(emptyHome!=null)emptyHome.setVisibility(GONE);
        if(firstHome!=null)releaseFirstHome();
        posterGeneration++;
        for(CinemaImages.Request request:posterRequests)if(request!=null)request.cancel();
        for(ImageView image:posterImages)image.setImageDrawable(null);
        shelfList.removeAllViews();shelves.clear();cards.clear();catalogCardId=View.NO_ID;posterImages.clear();posterFilms.clear();posterRequests.clear();posterRails.clear();shelvesScroll.scrollTo(0,previousScroll);updatePager();
        List<PlexClient.Film> visible=new ArrayList<>();
        if(filter==3)visible.addAll(youtube);else if(browsing()){if(catalogPage!=null)visible.addAll(catalogPage.films);}else visible.addAll(ContinueWatching.personalized(activity,films,extraResume,watchNext));
        String presentation=VelaLayout.hero(activity);
        boolean hasMedia=!visible.isEmpty()||filter==0&&(!collectionRows.isEmpty()||!homeRows.isEmpty());
        compactHero=false;
        Position previousResume=resumeQueue.isEmpty()?homeResume:new Position(resumeQueue.get(resumeIndex),resumeIndex);
        resumeQueue.clear();resumeIndex=0;queueReturnId=View.NO_ID;returnHeading=null;
        if(resumeStrip!=null)resumeStrip.clear();
        // Home always shows the original framing, including provider labels.
        cleanPosters=filter!=0&&Visuals.prefs(activity).getBoolean("cleanPosters",false);
        posterAction=null;posterTop=POSTER_TOP;
        shelvesScroll.animate().cancel();shelvesScroll.setTranslationY(0);
        nightHome=filter==0&&presentation.equals("night")&&hasMedia;
        sectionArtwork=filter!=0&&hasMedia;
        styleSidebar();layoutHero();detailsButton.setVisibility(selected==null?GONE:VISIBLE);
        int viewport=nightHome?1080-NIGHT_TOP:filter==0?(presentation.equals("rows")?910:presentation.equals("compact")?650:570):(sectionArtwork&&browsing()?sectionPosterWidth()*3/2:Appearance.posterHeight(activity))+(inlineCatalogue()?72:104);LayoutParams shelfBounds=(LayoutParams)shelvesScroll.getLayoutParams();shelfBounds.height=viewport;shelfBounds.topMargin=1080-viewport;shelvesScroll.setLayoutParams(shelfBounds);shelvesScroll.setClipBounds(new Rect(0,0,shelfBounds.width,viewport));
        if(browsing())setBounds(pager,194,shelfBounds.topMargin-71,1646,58);
        libraryApps.setVisibility(GONE);
        rowNote.setVisibility(hasMedia?GONE:VISIBLE);shelvesScroll.setVisibility(hasMedia?VISIBLE:GONE);
        link.setContentDescription(filter==3?L10n.text("Enable TV rows"):Ui.tr("Opções de biblioteca","Library options","Opciones de biblioteca"));
        if(filter==0){
            boolean noSections=true;
            for(String key:VelaLayout.ROWS){
                if("inputs".equals(key)||"tv".equals(key)||"apps".equals(key))continue;
                if(VelaLayout.visible(activity,key)){noSections=false;break;}
            }
            if(noSections){emptyHome();return;}
        }
        if(!hasMedia){
            if(rowsOnly()){emptyHome();return;}
            detailsButton.setVisibility(GONE);
            play.setNextFocusDownId(browsing()?(pageNext.isEnabled()?pageNext:libraryChooser).getId():play.getId());
            link.setNextFocusDownId(play.getNextFocusDownId());
            selected=null;if(sidebarOpen)syncSidebarScene();imageGeneration++;heroBitmap=null;backdrop.setImageDrawable(null);titleLogo.setVisibility(GONE);title.setVisibility(VISIBLE);
            if(filter==0&&!displayedLibrary.connected()){showFirstHome();return;}
            if(emptyFilter()){
                providerMark.setVisibility(GONE);connection.setVisibility(GONE);
                rowNote.setVisibility(GONE);link.setVisibility(GONE);
                title.setText(L10n.text("No results"));meta.setVisibility(GONE);
                summary.setText(L10n.text("Change the filters or clear them to see all titles."));
                setBounds(summary,194,419,960,110);
                VelaReading.textSize(summary,26);
                play.setText(L10n.text("Clear filters"));layoutPlaybackAction();stylePlaybackAction();return;
            }
            title.setText(filter==3?L10n.text("Everything you love."):displayedLibrary.connected()?L10n.text("Your library, larger than life."):L10n.text("Your cinema starts here."));
            providerMark.setVisibility(VISIBLE);providerMark.setImageDrawable(filter==3?brand(1):displayedLibrary.isJellyfin()?activity.getDrawable(R.drawable.brand_jellyfin):brand(0));connection.setText(filter==3?"YouTube":L10n.text("Your library · ")+displayedLibrary.provider());meta.setText(filter==3?L10n.text("Videos on your television"):"Plex · Jellyfin · YouTube · Prime Video");
            summary.setText(filter==3?L10n.text("Rows shared by YouTube with your television appear here."):displayedLibrary.connected()?L10n.text("No titles are available in this category."):Ui.tr("Conecte Plex ou Jellyfin para ver seus filmes e séries.","Connect Plex or Jellyfin to see your movies and series.","Conecta Plex o Jellyfin para ver tus películas y series."));
            play.setText(filter==3?L10n.text("Open YouTube"):displayedLibrary.connected()?Ui.tr("Abrir ","Open ","Abrir ")+displayedLibrary.provider():Ui.tr("Conectar biblioteca","Connect library","Conectar biblioteca"));layoutPlaybackAction();rowNote.setText(filter==3?L10n.text("Enable access to TV rows from Options."):!displayedLibrary.connected()?L10n.text("Your posters appear automatically when you connect your account."):browsing()&&catalogPage==null?Ui.tr("Carregando bibliotecas…","Loading libraries…","Cargando bibliotecas…"):Ui.tr("Não há títulos nesta página ou biblioteca.","No titles in this page or library.","No hay títulos en esta página o biblioteca."));return;
        }
        if(filter==0){
            List<PlexClient.Film> continuing=new ArrayList<>(),library=new ArrayList<>(),recent=new ArrayList<>();
            for(PlexClient.Film film:visible)(film.continuing?continuing:film.recentlyAdded?recent:library).add(film);
            continuing.sort((a,b)->Long.compare(b.lastPlayedMs,a.lastPlayedMs));
            org.json.JSONObject layout=VelaLayout.read(activity);
            List<String> order=VelaLayout.order(layout);
            for(String key:order){
                if(!VelaLayout.visible(layout,key))continue;
                List<PlexClient.Film> values=key.equals("resume")?continuing:key.equals("recent")?recent:key.equals("library")?(recent.isEmpty()?library:Collections.emptyList()):homeRows.getOrDefault(key,Collections.emptyList());
                if(homeRows.containsKey(key))values=homeRows.get(key);
                if(nightHome&&shelves.isEmpty()&&"resume".equals(key)&&!values.isEmpty()){
                    resumeQueue.addAll(values.subList(0,Math.min(12,values.size())));
                    resumeHeading=VelaLayout.title(layout,key);
                    android.text.SpannableString up=new android.text.SpannableString("↑  "+resumeHeading);
                    up.setSpan(new android.text.style.RelativeSizeSpan(.84f),0,up.length(),0);
                    up.setSpan(new android.text.style.ForegroundColorSpan(VelaTheme.SECONDARY),0,up.length(),0);
                    returnHeading=up;
                    if(previousResume!=null)resumeIndex=Math.max(0,previousResume.find(resumeQueue));
                    homeResume=null;
                    continue;
                }
                if(!values.isEmpty())addShelf(VelaLayout.title(layout,key),values,false,12,key);
                if(key.equals("library"))for(Map.Entry<LibraryCollection,List<PlexClient.Film>> collection:collectionRows.entrySet())if(!collection.getValue().isEmpty())addShelf(collection.getKey().title,collection.getValue(),false,8,"library");
            }

        }else addShelf(filter==3?Ui.tr("Do YouTube","From YouTube","Desde YouTube"):catalogSection==null?Ui.tr("Sua biblioteca","Your library","Tu biblioteca"):catalogSection.title,visible,filter==3,browsing()?PlexClient.PAGE_SIZE:12);
        if(filter==0&&shelves.isEmpty()&&resumeQueue.isEmpty()){emptyHome();return;}
        if(queueHero()){
            queueStyle(true);
            viewport=1080-QUEUE_TOP;
            shelfBounds.height=viewport;shelfBounds.topMargin=QUEUE_TOP;
            shelvesScroll.setLayoutParams(shelfBounds);
            shelvesScroll.setClipBounds(new Rect(0,0,shelfBounds.width,viewport));
            if(!restoreFocus)shelvesScroll.scrollTo(0,0);
        }
        List<PlexClient.Film> shown=posterFilms.isEmpty()?visible:posterFilms;PlexClient.Film keep=null;
        if(selected!=null)for(PlexClient.Film film:shown)if(sameFilm(film,selected))keep=film;
        if(queueHero())keep=resumeQueue.get(resumeIndex);
        if(keep==null&&!shown.isEmpty())keep=shown.get(0);
        if(keep!=null){selectFilm(keep);detailsButton.setVisibility(rowsOnly()||queueHero()?GONE:VISIBLE);}
        shelfList.setPadding(0,0,0,shelves.isEmpty()?0:Math.max(0,viewport-shelves.get(shelves.size()-1).root.getLayoutParams().height));
        // Each shelf appends its cards to posterFilms in display order.
        int flatIndex=0;
        for(int r=0;r<shelves.size();r++){
            Shelf row=shelves.get(r);
            for(int c=0;c<row.items.size();c++){
                View card=row.items.get(c);card.setNextFocusUpId(r==0?(browsing()?libraryChooser:play).getId():shelves.get(r-1).items.get(Math.min(c,shelves.get(r-1).items.size()-1)).getId());
                card.setNextFocusDownId(r+1<shelves.size()?shelves.get(r+1).items.get(Math.min(c,shelves.get(r+1).items.size()-1)).getId():card.getId());
                if(restoreFilm!=null&&sameFilm(posterFilms.get(flatIndex),restoreFilm))restored=card;
                flatIndex++;
            }
        }
        if(!cards.isEmpty()){
            int replacement=previousCard==null?-1:previousCard.find(posterFilms);
            if(replacement>=0){
                if(returnToCard)overlayReturn=cards.get(replacement);
                if(lastWasCard)lastContent=cards.get(replacement);
            }
            int first=cards.get(0).getId();
            int down=browsing()?libraryChooser.getId():first;
            play.setNextFocusDownId(down);link.setNextFocusDownId(down);detailsButton.setNextFocusDownId(down);
            if(browsing()){
                catalogCardId=first;
                for(View control:catalogControls)control.setNextFocusDownId(first);
            }
        }
        if(queueHero()){
            queueDownTarget();
            if(restoreFocus&&cards.isEmpty())play.requestFocus();
        }
        if(restoreFocus&&!cards.isEmpty())(restored==null?cards.get(0):restored).requestFocus();
        if(active){artReleased=false;requestPostersNow();}if(rowsOnly()){hideHero();if(activity.getCurrentFocus()==null||!activity.getCurrentFocus().isShown())focusPrimary();}
    }
    private static boolean sameFilm(PlexClient.Film a,PlexClient.Film b){
        return a==b||a!=null&&b!=null&&a.continuing==b.continuing
                &&Objects.equals(a.packageName,b.packageName)&&Objects.equals(a.key,b.key);
    }
    private void addShelf(String heading,List<PlexClient.Film> films,boolean wide,int limit){addShelf(heading,films,wide,limit,null);}
    private void addShelf(String heading,List<PlexClient.Film> films,boolean wide,int limit,String rowKey){
        boolean resumeRow=false;for(PlexClient.Film film:films)if(film.continuing){resumeRow=true;break;}
        boolean resume=filter==0&&resumeRow;
        String layoutKey=rowKey!=null?rowKey:resume?"resume":films.isEmpty()||!films.get(0).recentlyAdded?"library":"recent";float layoutScale=filter==0?new float[]{.82f,1,1.12f}[VelaLayout.size(activity,layoutKey,1)]:1;
        int baseWidth=nightHome&&!resume?(queueHero()?QUEUE_POSTER_WIDTH:NIGHT_POSTER_WIDTH)[Appearance.sizeIndex(activity)]
                :sectionArtwork&&browsing()?sectionPosterWidth():Appearance.posterWidth(activity);
        int rowPosterWidth=Math.round(baseWidth*layoutScale);
        if(nightHome)rowPosterWidth=Math.min(resume?192:queueHero()?232:278,rowPosterWidth);
        int rowPosterHeight=rowPosterWidth*3/2,resumeHeight=rowPosterWidth*2*9/16;int contentHeight=resume?resumeHeight+(nightHome?0:60):rowPosterHeight;
        // Reserve the footer before focus changes. No change to the poster's
        // 2:3 bounds, its decoded dimensions, or the height of captioned rows.
        boolean actionFoot=filter==0&&!wide&&(!resume||nightHome);
        if(actionFoot&&posterAction==null)posterAction=new VelaPosterCard.Action(activity);
        int extra=actionFoot?VelaPosterCard.Action.HEIGHT:0;
        int railHeight=wide?294:contentHeight+(resume?36:42)+extra;
        if(nightHome)posterTop=Math.min(posterTop,1080-railHeight-78);
        Shelf row=new Shelf(heading,railHeight,actionFoot);int count=0;
        for(PlexClient.Film film:films){
            if(count++==limit)break;
            boolean captioned=wide||(resume&&!nightHome);
            // Continue watching uses one shared 16:9 layout; the library keeps portrait posters.
            final int pictureHeight=wide?180:resume?resumeHeight:contentHeight;
            final int width=wide?320:resume?rowPosterWidth*2:rowPosterWidth;
            final int height=wide?230:contentHeight;
            VelaPosterCard card=new VelaPosterCard(activity,pictureHeight,nightHome||sectionArtwork);focusable(card,film.title+", "+film.provider+(film.continuing?", "+ContinueWatching.remaining(film):""));card.setClipChildren(false);card.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),pictureHeight,19);o.setAlpha(1);}});card.setOutlineAmbientShadowColor(0x99000000);card.setOutlineSpotShadowColor(0xDD000000);
            FrameLayout picture=new FrameLayout(activity);picture.setBackground(round(VelaTheme.PANEL,19));picture.setClipToOutline(true);card.addView(picture,new LayoutParams(width,pictureHeight));
            ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setCropToPadding(true);picture.addView(image,new LayoutParams(-1,-1));
            if(cleanPosters&&!wide&&!resume&&!film.landscape){
                card.cleanArtwork(image);
            }
            if(captioned){TextView caption=text(film.title,19,0xFFE2E2E9,Ui.medium);caption.setMaxLines(wide?1:2);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setGravity(Gravity.TOP);LayoutParams cp=new LayoutParams(width,wide?36:50);cp.topMargin=pictureHeight+10;card.addView(caption,cp);}
            List<View> repeat=nightHome&&resume?new ArrayList<>(4):null;
            if(resume){
                // Readability is drawn by small native overlays, not a second artwork bitmap.
                View shade=new View(activity);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,nightHome&&comfortable?new int[]{0x00090A0D,0x99090A0D,0xE9090A0D,0xFF090A0D}:nightHome?new int[]{0x00090A0D,0x53090A0D,0xBE090A0D,0xE9090A0D,0xFA090A0D}:new int[]{0x00000000,0xC9000000}));picture.addView(shade,new LayoutParams(-1,nightHome?comfortable?168:141:88,Gravity.BOTTOM));
                if(nightHome){
                    TextView caption=text(film.title,comfortable?28:25,VelaTheme.WHITE,Ui.semibold);
                    caption.setSingleLine();caption.setHorizontallyScrolling(false);caption.setAutoSizeTextTypeUniformWithConfiguration(comfortable?22:20,comfortable?28:25,1,TypedValue.COMPLEX_UNIT_PX);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    caption.setShadowLayer(4,0,1,Color.BLACK);
                    LayoutParams cp=new LayoutParams(width-36,comfortable?34:30,Gravity.BOTTOM);
                    cp.leftMargin=18;cp.bottomMargin=comfortable?58:54;picture.addView(caption,cp);
                    repeat.add(caption);
                }
                Drawable provider=providerBrand(film);int markWidth=provider==null?Math.min(width-48,(int)Math.ceil(meta.getPaint().measureText(film.provider))+20):film.packageName.equals(JellyfinClient.PACKAGE)?24:film.packageName.equals(TvSuggestions.YOUTUBE)?82:film.packageName.equals("com.amazon.amazonvideo.livingroom")?64:44;
                FrameLayout badge=new FrameLayout(activity);badge.setBackground(round(0xE4101214,12));LayoutParams bp=new LayoutParams(markWidth+20,34);bp.leftMargin=16;bp.topMargin=14;picture.addView(badge,bp);
                if(provider!=null){ImageView mark=new ImageView(activity);mark.setScaleType(ImageView.ScaleType.FIT_CENTER);mark.setImageDrawable(provider);LayoutParams mp=new LayoutParams(markWidth,20,Gravity.CENTER);badge.addView(mark,mp);}else{TextView name=text(film.provider,14,WHITE,Ui.medium);name.setSingleLine();name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER);badge.addView(name,new LayoutParams(-1,-1));}
                if(!film.episodeLabel.isEmpty()){TextView episode=text(episodeCoordinates(film.episodeLabel),17,WHITE,Ui.semibold);episode.setSingleLine();episode.setEllipsize(android.text.TextUtils.TruncateAt.END);episode.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);episode.setShadowLayer(5,0,1,Color.BLACK);LayoutParams ep=new LayoutParams(Math.max(1,width-markWidth-56),32,Gravity.TOP|Gravity.RIGHT);ep.rightMargin=12;ep.topMargin=12;picture.addView(episode,ep);}
                TextView remaining=text(ContinueWatching.remaining(film),nightHome?comfortable?23:19:18,VelaTheme.WHITE,Ui.medium);remaining.setSingleLine();remaining.setEllipsize(android.text.TextUtils.TruncateAt.END);remaining.setShadowLayer(4,0,1,Color.BLACK);LayoutParams rp=new LayoutParams(width-(nightHome?36:24),nightHome&&comfortable?30:26,Gravity.BOTTOM);rp.leftMargin=nightHome?18:12;rp.bottomMargin=nightHome?26:12;picture.addView(remaining,rp);
                if(repeat!=null){repeat.add(remaining);duplicates.put(film,repeat);}
            }
            if(film.progress>=0){
                int inset=nightHome&&resume?18:0,trackWidth=width-2*inset;
                View track=new View(activity);track.setBackground(round(0x44FFFFFF,4));
                LayoutParams tp=new LayoutParams(trackWidth,6,Gravity.BOTTOM);
                tp.leftMargin=inset;tp.bottomMargin=inset==0?0:15;picture.addView(track,tp);
                View progress=new View(activity);progress.setBackground(round(VelaTheme.cue(Appearance.accent(activity)),4));
                LayoutParams pp=new LayoutParams(tp);pp.width=Math.round(trackWidth*Math.min(1f,film.progress));
                picture.addView(progress,pp);
                if(repeat!=null){repeat.add(track);repeat.add(progress);}
            }
            int slot=row.items.size();
            card.setOnFocusChangeListener((v,f)->{
                card.focus(f);
                if(!f){
                    main.post(()->{if(!closed&&!cards.contains(activity.getCurrentFocus()))for(Shelf shelf:shelves)shelf.focus(false,0);});
                    return;
                }
                if(browsing())catalogCardId=v.getId();
                for(Shelf shelf:shelves)shelf.focus(shelf==row,slot);
                lastContent=v;setSidebar(false);compactHero(actionFoot);
                if(nightHome&&returnHeading!=null){
                    CharSequence nextHeading=row==shelves.get(0)?returnHeading:L10n.text("Home");
                    if(!android.text.TextUtils.equals(nextHeading,pageTitle.getText()))pageTitle.setText(nextHeading);
                }
                revealCard(row,v);
                main.post(()->{if(v.hasFocus()&&v.isAttachedToWindow())revealCard(row,v);});
                selectFilm(film);
                if(actionFoot){
                    boolean continuing=film.continuing&&!film.nextEpisode;
                    String full=nightHome?play.getText().toString():continuing?L10n.text("Resume"):L10n.text("Watch in ")+film.provider;
                    posterAction.bind(width,full,continuing);
                    card.action(posterAction);
                }
                schedulePosters();
            });
            card.setOnClickListener(v->{selectFilm(film);openFilm();});card.setOnLongClickListener(v->showWatchedMenu(film,v));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height);p.rightMargin=count==Math.min(limit,films.size())?0:queueHero()?18:nightHome&&resume?24:28;row.posters.addView(card,p);row.items.add(card);cards.add(card);
            posterImages.add(image);posterFilms.add(film);posterRequests.add(null);posterRails.add(row.rail);
        }
    }
    private void wakeCinema(){
        main.removeCallbacks(idleCinema);
        if(!quiet)return;
        quiet=false;
        if(resumeStrip!=null){resumeStrip.animate().cancel();resumeStrip.setAlpha(1f);}
        for(View v:new View[]{headerStatus,pageTitle,link,detailsButton,shelvesScroll}){
            v.animate().cancel();v.setAlpha(1f);
        }
    }
    private void armCinema(){
        wakeCinema();
        if(cinemaEnabled&&nightHome&&active&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE)
            main.postDelayed(idleCinema,8000);
    }
    private void enterCinema(){
        View focus=activity.getCurrentFocus();
        if(!cinemaEnabled||!active||closed||!nightHome||sidebarOpen||!hasWindowFocus()||
                overlay.getVisibility()==VISIBLE||livePage||panels!=null||toolsLayer!=null||
                (focus!=play&&!cards.contains(focus)))return;
        android.view.accessibility.AccessibilityManager access=activity.getSystemService(android.view.accessibility.AccessibilityManager.class);
        if(access!=null&&access.isTouchExplorationEnabled())return;
        quiet=true;
        if(resumeStrip!=null)resumeStrip.animate().alpha(0f).setDuration(Visuals.duration(activity,220)).start();
        for(View v:new View[]{headerStatus,pageTitle,link,detailsButton,shelvesScroll}){
            if(v==shelvesScroll&&focus!=play)continue;
            v.animate().alpha(0f).setDuration(Visuals.duration(activity,220)).start();
        }
    }
    private void clearSynopsis(){
        main.removeCallbacks(synopsisJob);
        synopsis.animate().cancel();synopsis.setVisibility(GONE);
    }
    private void showSynopsis(){
        if(!active||!nightHome||queueHero()||sidebarOpen||selected==null||shelves.isEmpty()||
                overlay.getVisibility()==VISIBLE||panels!=null||livePage||toolsLayer!=null)return;
        // Share the synopsis delay on entry. Horizontal moves leave the hint
        // in place, including films with no synopsis.
        if(compactHero)connection.setVisibility(VISIBLE);
        // The text belongs to the selected film. Keep the shelf and action stationary while it changes.
        String info=selected.summary==null?"":selected.summary.trim().replace('\n',' ');
        String genre=selected.genres;
        if(!genre.isEmpty()&&genre.length()<=32)info=genre+(info.isEmpty()?"":"   ·   "+info);
        if(info.isEmpty())return;
        synopsis.setText(info);
        synopsis.setVisibility(VISIBLE);
        int duration=Visuals.duration(activity,115);
        synopsis.setAlpha(duration==0?1f:0f);
        if(duration>0)synopsis.animate().alpha(1f).setDuration(duration).start();
    }
    private void progressOwner(PlexClient.Film film){
        if(hiddenCard==film)return;
        List<View> old=duplicates.get(hiddenCard);
        showCardTiming(old,true);
        hiddenCard=film;
        List<View> current=duplicates.get(film);
        showCardTiming(current,false);
    }
    private void showCardTiming(List<View> row,boolean visible){
        if(row==null)return;
        // The title stays in the card. Lower it when the header owns the time and progress.
        row.get(0).setTranslationY(visible?0:comfortable?34:32);
        for(int i=1;i<row.size();i++)row.get(i).setVisibility(visible?VISIBLE:INVISIBLE);
    }
    private void positionNightCopy(){
        int offset=compactHero?POSTER_COPY_OFFSET:0;
        setBounds(title,190,130+offset,870,134);
        setBounds(titleLogo,194,132+offset,540,130);
        setBounds(synopsis,194,340+offset,772,88);
    }
    private void compactHero(boolean compact){
        if(compactHero==compact||filter!=0||play.getVisibility()==GONE)return;
        compactHero=compact;
        play.setVisibility(compact?INVISIBLE:VISIBLE);
        if(!nightHome){
            // Cinema and Compact retain their header geometry. Captioned
            // landscape rows still use the toolbar instead of a second footer.
            link.setVisibility(compact?INVISIBLE:VISIBLE);
            detailsButton.setVisibility(compact?INVISIBLE:VISIBLE);
            return;
        }
        clearSynopsis();
        int height=1080-(queueHero()?QUEUE_TOP:compact?posterTop:NIGHT_TOP);
        LayoutParams p=(LayoutParams)shelvesScroll.getLayoutParams();
        float previousTop=p.topMargin+shelvesScroll.getTranslationY();
        p.height=height;p.topMargin=1080-height;
        shelvesScroll.setLayoutParams(p);
        shelvesScroll.setClipBounds(new Rect(0,0,p.width,height));
        if(!shelves.isEmpty())shelfList.setPadding(0,0,0,Math.max(0,height-shelves.get(shelves.size()-1).root.getLayoutParams().height));
        positionNightCopy();
        connection.setVisibility(compact?INVISIBLE:GONE);
        if(compact){
            link.setVisibility(GONE);detailsButton.setVisibility(GONE);
            connection.setText(L10n.text("Hold OK for details"));
            VelaReading.textSize(connection,comfortable?24:22);
            connection.setTextColor(VelaTheme.SILVER);
            connection.setShadowLayer(5,0,2,0xE6000000);
            connection.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            int shift=shelves.isEmpty()?0:rowBaselineShift(shelves.get(0).headingLabel,connection);
            setBounds(connection,1220,posterTop+ROW_LABEL_CENTER-23+shift,590,46);
        }else if(resumeQueue.isEmpty()){
            link.setVisibility(VISIBLE);detailsButton.setVisibility(selected==null?GONE:VISIBLE);
        }
        if(!resumeQueue.isEmpty()){
            queueStyle(!compact);
            if(compact){
                if(resumeStrip!=null)resumeStrip.clear();
                styleSidebar();
            }else{
                stopShelfMotion();
                shelvesScroll.scrollTo(0,0);
                selectFilm(resumeQueue.get(resumeIndex));
            }
        }else if(!compact&&selected!=null){
            layoutMovieInfo(selected,providerMark.getDrawable());
            layoutPlaybackAction();
            main.post(synopsisJob);
        }
        shelvesScroll.animate().cancel();
        int duration=Visuals.duration(activity,155);
        // Interruption keeps the actual visual position. Never cover the returning preview strip.
        float offset=previousTop-p.topMargin;
        if(!compact)offset=Math.max(-16,offset);
        shelvesScroll.setTranslationY(duration>0?offset:0);
        if(duration>0&&offset!=0)shelvesScroll.animate().translationY(0).setDuration(duration).setInterpolator(EASE).start();
        schedulePosters();
    }
    private void revealCard(Shelf row,View card){
        revealShelf(row.root.getTop());
        int x=row.rail.getScrollX(),margin=row.rail.getHorizontalFadingEdgeLength()+16;
        if(card.getLeft()-margin<x)row.rail.scrollTo(Math.max(0,card.getLeft()-margin),0);
        else if(card.getRight()+margin>x+row.rail.getWidth())row.rail.scrollTo(card.getRight()+margin-row.rail.getWidth(),0);
    }
    private void stopShelfMotion(){
        if(shelfMotion!=null){shelfMotion.cancel();shelfMotion=null;}shelfTarget=-1;
    }
    private void revealShelf(int target){
        if(shelfTarget==target&&shelfMotion!=null&&shelfMotion.isRunning())return;
        // A reversal can arrive before the first scroll frame. The old
        // destination must be cancelled even if we are already at the new one.
        int from=shelvesScroll.getScrollY();
        if(shelfMotion!=null)stopShelfMotion();
        if(from==target)return;
        int duration=Visuals.duration(activity,170);
        if(duration==0){shelvesScroll.scrollTo(0,target);return;}
        if(nightHome&&compactHero)connection.setVisibility(INVISIBLE);
        shelfTarget=target;
        shelfMotion=android.animation.ValueAnimator.ofFloat(0,1);
        shelfMotion.setDuration(duration);shelfMotion.setInterpolator(EASE);
        shelfMotion.addUpdateListener(a->shelvesScroll.scrollTo(0,Math.round(from+(target-from)*a.getAnimatedFraction())));
        shelfMotion.start();
    }
    private void heroBounds(View view,int top,int height){LayoutParams p=(LayoutParams)view.getLayoutParams();p.topMargin=top;p.height=height;view.setLayoutParams(p);}
    private boolean rowsOnly(){return filter==0&&VelaLayout.hero(activity).equals("rows");}
    private void hideHero(){for(View view:new View[]{providerMark,connection,title,titleLogo,meta,summary,play,link,detailsButton,remainingTime,heroProgress})view.setVisibility(GONE);}
    // Account-free landing. No network, package scan or duplicate bitmap. The artwork is
    // owned by the rail and shared through ConstantState only while the shelf exists.
    private void firstAction(TextView button){
        button.setSingleLine();button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setOnFocusChangeListener((v,focus)->{
            if(focus){lastContent=v;setSidebar(false);}
            button.setTextColor(focus?VelaTheme.INK:WHITE);
            button.setBackground(VelaTheme.pill(focus,Appearance.accent(activity)));
        });
        button.setOnKeyListener((v,k,e)->{
            if(k!=KeyEvent.KEYCODE_DPAD_UP)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN){headerStatus.returnTo(v);return headerStatus.focusFirst();}
            return headerStatus.hasFocus();
        });
    }
    private int firstBounds(TextView action,int left){
        VelaReading.textSize(action,26);
        int width=Math.min(560,(int)Math.ceil(action.getPaint().measureText(action.getText().toString()))+(action==play?116:84));
        setBounds(action,left,478,width,76);
        return left+width+20;
    }
    private void showFirstHome(){
        firstHome=new FrameLayout(activity);
        firstHome.setClipChildren(false);
        place(firstHome,0,0,1920,1080);
        firstHome.setAlpha(sidebarOpen?0:1);
        styleSidebar();
        meta.setVisibility(GONE);connection.setVisibility(GONE);rowNote.setVisibility(GONE);
        providerMark.setVisibility(GONE);link.setVisibility(GONE);
        title.setText(L10n.text("Your cinema starts here."));
        title.setAutoSizeTextTypeUniformWithConfiguration(42,94,2,TypedValue.COMPLEX_UNIT_PX);
        setBounds(title,190,195,1470,147);
        VelaReading.textSize(summary,30);
        summary.setText(L10n.text("Connect Plex or Jellyfin to see your movies and series."));
        summary.setGravity(Gravity.TOP);setBounds(summary,194,350,1120,104);
        play.setText(L10n.text("Connect library"));stylePlaybackAction();
        int x=firstBounds(play,194);
        firstTelevision=button(L10n.text("Live TV"),26);firstAction(firstTelevision);
        firstTelevision.setOnClickListener(v->navigateSection(6));
        firstHome.addView(firstTelevision,new LayoutParams(1,1));
        if(VelaLayout.visible(activity,"tv"))x=firstBounds(firstTelevision,x);
        else firstTelevision.setVisibility(GONE);
        libraryApps.setVisibility(VelaLayout.visible(activity,"apps")?VISIBLE:GONE);
        libraryApps.setAlpha(sidebarOpen?0:1);firstBounds(libraryApps,x);
        firstPins();
    }
    private void firstPins(){
        View focus=activity.getCurrentFocus();
        boolean restore=focus!=null&&focus.getParent()==firstHome&&focus!=firstTelevision;
        if(firstHome.getChildCount()>1)firstHome.removeViews(1,firstHome.getChildCount()-1);
        firstHidden=VelaLayout.hiddenApps(activity);
        int count=0;firstAppId=View.NO_ID;
        if(libraryApps.getVisibility()==VISIBLE)for(int slot=0;slot<sidePackages.length&&count<7;slot++){
            String pkg=sidePackages[slot];
            if(!availableApps[slot]||firstHidden.contains(pkg))continue;
            Drawable original=appIcons.get(slot).getDrawable();
            Drawable.ConstantState state=original==null?null:original.getConstantState();
            if(state==null)continue;
            if(count==0){
                TextView heading=text(L10n.text("Pinned apps"),32,WHITE,Ui.displaySemibold);
                firstHome.addView(heading,new LayoutParams(1,1));setBounds(heading,194,667,940,52);
            }
            String name=appLabels.get(slot).getText().toString();
            TextView item=text(name,comfortable?26:23,WHITE,Ui.medium);
            focusable(item,name);item.setSingleLine();item.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.setGravity(Gravity.CENTER_HORIZONTAL|Gravity.TOP);
            Drawable icon=state.newDrawable(getResources()).mutate();icon.setBounds(0,0,142,142);
            item.setCompoundDrawables(null,icon,null,null);item.setCompoundDrawablePadding(20);
            item.setPadding(10,18,10,10);
            item.setOnClickListener(v->openPackage(pkg,name));
            item.setOnFocusChangeListener((v,f)->{
                if(f){lastContent=v;setSidebar(false);play.setNextFocusDownId(v.getId());}
                item.setBackground(f?VelaTheme.shape(VelaTheme.pearl(Appearance.accent(activity)),32):null);
                item.setTextColor(f?VelaTheme.INK:WHITE);
                lift(item,f?1.035f:1,0,0);
            });
            item.setNextFocusUpId(play.getId());item.setNextFocusDownId(item.getId());
            if(count==0){firstAppId=item.getId();item.setNextFocusLeftId(sideButtons.get(0).getId());}
            firstHome.addView(item,new LayoutParams(1,1));setBounds(item,180+count*235,730,218,228);count++;
        }
        for(View action:new View[]{play,firstTelevision,libraryApps})
            action.setNextFocusDownId(count==0?action.getId():firstAppId);
        if(restore)play.requestFocus();
    }
    private void releaseFirstHome(){
        if(lastContent!=null&&lastContent.getParent()==firstHome)lastContent=play;
        headerStatus.replaceReturnTarget(firstHome,play);
        surface.removeView(firstHome);firstHome=null;firstTelevision=null;firstAppId=View.NO_ID;
        firstHidden=Collections.emptySet();
        play.setContentDescription(null);
        libraryApps.setVisibility(GONE);
        play.setNextFocusDownId(View.NO_ID);
    }
    private FrameLayout emptyHome;private TextView emptyEdit;
    private void focusPrimary(){
        if(emptyHome!=null&&emptyHome.getVisibility()==VISIBLE){emptyEdit.requestFocus();return;}
        if(rowsOnly()&&!cards.isEmpty()){cards.get(0).requestFocus();return;}
        if(compactHero)play.setVisibility(VISIBLE);
        play.requestFocus();
    }
    private void emptyHome(){
        if(emptyHome==null){emptyHome=new FrameLayout(activity);place(emptyHome,194,250,1400,550);TextView heading=text(L10n.text("A Home that is yours."),42,WHITE,Ui.displaySemibold);emptyHome.addView(heading,new LayoutParams(1300,80));TextView description=text(L10n.text("Choose sections and services to fill your Home."),24,DIM,Ui.medium);LayoutParams dp=new LayoutParams(1300,84);dp.topMargin=100;emptyHome.addView(description,dp);emptyEdit=button(L10n.text("Edit home sections"),22);LayoutParams ep=new LayoutParams(430,64);ep.topMargin=220;emptyHome.addView(emptyEdit,ep);emptyEdit.setOnClickListener(v->((VelaHub.Owner)activity).toolsLayout());}
        selected=null;if(sidebarOpen)syncSidebarScene();hideHero();rowNote.setVisibility(GONE);shelvesScroll.setVisibility(GONE);emptyHome.setVisibility(VISIBLE);imageGeneration++;if(heroRequest!=null)heroRequest.cancel();if(logoRequest!=null)logoRequest.cancel();heroBitmap=null;backdrop.setImageDrawable(null);titleLogo.setImageDrawable(null);
    }
    private void layoutHero(){
        boolean home=filter==0,large=Appearance.sizeIndex(activity)==2,compact=home&&VelaLayout.hero(activity).equals("compact");
        remainingTime.setVisibility(GONE);heroProgress.setVisibility(GONE);
        connection.setTextSize(TypedValue.COMPLEX_UNIT_PX,17);
        connection.setShadowLayer(0,0,0,0);
        connection.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        synopsis.setTextSize(TypedValue.COMPLEX_UNIT_PX,comfortable?28:26);
        queueStyle(false);
        boolean cinematic=nightHome||sectionArtwork;
        // End the still just inside the fade (820). At 720p coincident edges
        // otherwise expose a single row of bright pixels at fractional scale.
        setBounds(backdrop,cinematic?435:96,0,cinematic?1485:1824,cinematic?816:1080);
        // Both the translated image edge and fractional pixels stay under the first opaque stop.
        // 216 + 1260/5 = 468, beyond the furthest edge at 435 + 12.
        setBounds(backdropLeft,cinematic?216:96,0,cinematic?1260:1440,cinematic?820:1080);
        backdropLeft.setAlpha(cinematic?1f:Appearance.backdropIndex(activity)==2?.75f:1f);
        setBounds(backdropBottom,96,cinematic?300:535,1824,cinematic?520:545);
        backdropBottom.setAlpha(cinematic?1f:Appearance.backdropIndex(activity)==2?.82f:1f);
        title.setTypeface(Ui.displaySemibold);
        if(cinematic){
            if(title.getAutoSizeTextType()==TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                title.setAutoSizeTextTypeUniformWithConfiguration(42,84,2,TypedValue.COMPLEX_UNIT_PX);
        }else{
            title.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX,54);
        }
        styleSecondaryAction(link,link.hasFocus(),true);styleSecondaryAction(detailsButton,detailsButton.hasFocus(),false);
        for(View view:new View[]{providerMark,connection,title,meta,summary,play,link})view.setVisibility(rowsOnly()?GONE:VISIBLE);wallpaper.setVisibility(rowsOnly()?GONE:VISIBLE);if(rowsOnly()){titleLogo.setVisibility(GONE);detailsButton.setVisibility(GONE);return;}
        if(nightHome){
            connection.setVisibility(GONE);
            positionNightCopy();
            setBounds(providerMark,194,NIGHT_META_Y+2,72,31);setBounds(meta,278,NIGHT_META_Y,720,35);
            summary.setVisibility(GONE);
            for(View action:new View[]{play,link,detailsButton})heroBounds(action,NIGHT_ACTION_Y,58);
            syncMovieTitle();
            return;
        }
        summary.setTextSize(TypedValue.COMPLEX_UNIT_PX,sectionArtwork&&browsing()?comfortable?28:25:21);
        setBounds(summary,194,470,760,70);
        if(sectionArtwork&&browsing()){
            // Keep the title, provider and description on the same baseline as Home.
            // The library name remains in the selector, even for mixed Plex/Jellyfin libraries.
            connection.setVisibility(GONE);
            setBounds(title,190,130,920,134);setBounds(titleLogo,194,132,540,130);
            setBounds(providerMark,194,NIGHT_META_Y,76,35);setBounds(meta,292,NIGHT_META_Y,760,35);
            setBounds(summary,194,333,800,88);summary.setMaxLines(2);summary.setGravity(Gravity.TOP);
            summary.setShadowLayer(5,0,2,0xAC000000);
            for(View action:new View[]{play,link,detailsButton})heroBounds(action,LIBRARY_ACTION_Y,62);
            syncMovieTitle();return;
        }
        summary.setGravity(Gravity.CENTER_VERTICAL);summary.setShadowLayer(0,0,0,0);
        if(sectionArtwork){
            setBounds(connection,194,135,880,36);connection.setTextColor(VelaTheme.cue(Appearance.accent(activity)));
            setBounds(title,190,172,878,136);setBounds(titleLogo,194,178,552,128);
            setBounds(providerMark,194,330,72,32);setBounds(meta,278,328,730,36);
            heroBounds(summary,376,70);summary.setMaxLines(2);
            for(View action:new View[]{play,link,detailsButton})heroBounds(action,LIBRARY_ACTION_Y,58);
            syncMovieTitle();return;
        }
        connection.setTextColor(VelaTheme.SECONDARY);setBounds(connection,292,home?132:218,700,home?32:38);
        setBounds(title,190,home?178:280,860,compact?88:home?128:136);
        setBounds(titleLogo,194,home?178:280,650,compact?88:home?128:136);
        setBounds(providerMark,194,home?132:218,80,home?32:38);
        setBounds(meta,194,compact?276:home?310:426,800,home?30:34);
        heroBounds(summary,compact?312:home?350:470,compact?32:home?56:large?40:70);summary.setMaxLines(compact?1:home?2:large?1:2);
        for(View action:new View[]{play,link,detailsButton})heroBounds(action,compact?362:home?426:large?530:574,home?56:60);
        syncMovieTitle();
    }
    private void syncMovieTitle(){
        Drawable mark=titleLogo.getDrawable();
        boolean logo=selected!=null&&mark!=null&&!rowsOnly();
        if(logo&&queueHero()){
            int height=Math.max(1,Math.min(286,Math.round(620f*mark.getIntrinsicHeight()/Math.max(1,mark.getIntrinsicWidth()))));
            setBounds(titleLogo,194,154+(286-height)/2,620,height);
        }
        titleLogo.setVisibility(logo?VISIBLE:GONE);
        title.setVisibility(rowsOnly()?GONE:logo?INVISIBLE:VISIBLE);
    }
    private void setBounds(View view,int left,int top,int width,int height){
        LayoutParams p=(LayoutParams)view.getLayoutParams();
        if(p.leftMargin==left&&p.topMargin==top&&p.width==width&&p.height==height)return;
        p.leftMargin=left;p.topMargin=top;p.width=width;p.height=height;view.setLayoutParams(p);
    }
    private void catalogueButton(TextView button,VelaTheme.Mark mark){
        button.setPadding(22,0,22,0);
        button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        button.setSingleLine();button.setHorizontallyScrolling(false);button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setAutoSizeTextTypeUniformWithConfiguration(17,23,1,TypedValue.COMPLEX_UNIT_PX);
        VelaTheme.command(button,mark,false,Appearance.accent(activity));
        button.setOnFocusChangeListener((v,f)->{
            if(f)rememberCatalogControl(button);
            VelaTheme.command(button,mark,f,Appearance.accent(activity));
        });
    }
    private void pageButton(TextView button){
        button.setSingleLine();button.setAutoSizeTextTypeUniformWithConfiguration(16,22,1,TypedValue.COMPLEX_UNIT_PX);
        button.setOnFocusChangeListener((v,focus)->{
            if(focus)rememberCatalogControl(button);
            button.setTextColor(focus?VelaTheme.INK:WHITE);
            button.setBackground(VelaTheme.pill(focus,Appearance.accent(activity)));
        });
    }
    private void rememberCatalogControl(TextView control){
        lastContent=lastCatalogControl=control;
        setSidebar(false);
    }
    private View catalogEntry(){
        if(lastCatalogControl!=null&&lastCatalogControl.isShown()&&lastCatalogControl.isEnabled())return lastCatalogControl;
        for(View control:catalogControls)if(control.isShown()&&control.isEnabled())return control;
        return null;
    }
    private boolean catalogKey(View button,int key,KeyEvent e){
        if(key!=KeyEvent.KEYCODE_DPAD_DOWN&&key!=KeyEvent.KEYCODE_DPAD_UP)return false;
        // Never let geometric focus search choose a different film or the side menu.
        if(e.getAction()==KeyEvent.ACTION_DOWN){
            View target=key==KeyEvent.KEYCODE_DPAD_UP?play:catalogCardId==View.NO_ID?null:shelfList.findViewById(catalogCardId);
            if(target!=null&&target.isShown())target.requestFocus();
        }
        return true;
    }
    private boolean catalogNavigation(KeyEvent e){
        int key=e.getKeyCode();
        boolean next=key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_PAGE_DOWN;
        boolean prev=key==KeyEvent.KEYCODE_CHANNEL_DOWN||key==KeyEvent.KEYCODE_PAGE_UP;
        if(!next&&!prev&&key!=KeyEvent.KEYCODE_DPAD_UP&&key!=KeyEvent.KEYCODE_DPAD_DOWN)return false;
        View current=activity.getCurrentFocus();
        boolean poster=cards.contains(current);
        if(next||prev){
            if(!poster&&!pager.hasFocus())return false;
            TextView target=next?pageNext:pagePrevious;
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0&&!catalogLoading&&!catalogError
                    &&target.isShown()&&target.isEnabled())target.performClick();
            return true;
        }
        boolean fromCard=poster&&key==KeyEvent.KEYCODE_DPAD_UP;
        if(!fromCard&&!(key==KeyEvent.KEYCODE_DPAD_DOWN&&(current==play||current==link||current==detailsButton)))return false;
        View target=catalogEntry();
        if(target==null&&!fromCard)return false;
        if(e.getAction()==KeyEvent.ACTION_DOWN)(target!=null?target:play).requestFocus();
        return true;
    }
    private void styleSecondaryAction(TextView action,boolean focused,boolean options){
        action.setTextColor(focused?VelaTheme.INK:WHITE);
        action.setBackground(focused?VelaTheme.pill(true,Appearance.accent(activity))
                :VelaTheme.shape(options?0x2CFFFFFF:0x24FFFFFF,40));
        if(options)action.setPadding(0,0,0,2);
        else{
            action.setPadding(18,0,18,0);
            VelaTheme.icon(action,VelaTheme.Mark.INFO,24,focused?VelaTheme.INK:VelaTheme.WHITE);
        }
    }
    private void stylePlaybackAction(){
        boolean focused=play.hasFocus();
        int accent=Appearance.accent(activity);
        play.setBackground(VelaTheme.pill(focused,accent));
        play.setTypeface(Ui.semibold);play.setPadding(queueHero()?29:19,4,queueHero()?29:19,4);play.setGravity(Gravity.CENTER);
        if(playArrow!=null)playArrow.setTint(focused?VelaTheme.INK:VelaTheme.cue(accent));
        play.setTextColor(focused?VelaTheme.INK:WHITE);
        play.setCompoundDrawablePadding(10);
        if(firstHome!=null)VelaTheme.icon(play,VelaTheme.Mark.LIBRARY,28,focused?VelaTheme.INK:WHITE);
        else if(emptyFilter())VelaTheme.icon(play,VelaTheme.Mark.TUNE,26,focused?VelaTheme.INK:WHITE);
        else play.setCompoundDrawables(playArrow,null,null,null);
    }
    private void queueHeading(){
        String count="   "+(resumeIndex+1)+" / "+resumeQueue.size();
        android.text.SpannableString caption=new android.text.SpannableString(resumeHeading+count);
        if(resumeQueue.size()>1&&resumeQueue.size()<=7
                &&pageTitle.getPaint().measureText(resumeHeading)+36+17*resumeQueue.size()<570){
            caption.setSpan(new VelaResumeStrip.Steps(resumeIndex,resumeQueue.size()),resumeHeading.length(),caption.length(),0);
        }else{
            caption.setSpan(new android.text.style.RelativeSizeSpan(.78f),resumeHeading.length(),caption.length(),0);
            caption.setSpan(new android.text.style.ForegroundColorSpan(VelaTheme.SECONDARY),resumeHeading.length(),caption.length(),0);
        }
        pageTitle.setText(caption);
    }
    private void queueDownTarget(){
        List<View> row=shelves.isEmpty()?Collections.emptyList():shelves.get(0).items;
        int target=queueReturnId;
        if(target==View.NO_ID)target=row.isEmpty()?play.getId():row.get(Math.min(resumeIndex,row.size()-1)).getId();
        play.setNextFocusDownId(target);
    }
    private void queueStyle(boolean expanded){
        play.setTextSize(TypedValue.COMPLEX_UNIT_PX,expanded?28:nightHome||sectionArtwork?25:22);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_PX,expanded||nightHome||sectionArtwork?25:23);
        remainingTime.setTextSize(TypedValue.COMPLEX_UNIT_PX,expanded?24:22);
        heroProgress.setScaleY(expanded?1.7f:1f);
        remainingTime.setTextColor(expanded?WHITE:VelaTheme.SECONDARY);
        if(playArrow!=null)playArrow.setBounds(0,0,expanded?28:22,expanded?28:22);
        title.setAutoSizeTextTypeUniformWithConfiguration(42,expanded?110:84,2,TypedValue.COMPLEX_UNIT_PX);
        setBounds(backdropBottom,96,expanded?430:300,1824,expanded?390:520);
        setBounds(updateHint,194,expanded?126:104,540,22);
        if(!expanded)play.setContentDescription(null);
        stylePlaybackAction();
    }
    // A held D-pad key often changes the title without changing the action
    // or metadata. Keep the existing TextView layout for identical labels.
    private static void bindLabel(TextView view,String value){
        if(!android.text.TextUtils.equals(value,view.getText()))view.setText(value);
    }
    private void layoutQueue(PlexClient.Film film,Drawable service){
        connection.setVisibility(GONE);
        if(toolsLayer==null&&panels==null&&!livePage&&overlay.getVisibility()!=VISIBLE){
            queueHeading();
            pageTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,35);
            setBounds(pageTitle,190,HOME_HEADING_Y,580,60);
        }
        queueDownTarget();
        detailsButton.setVisibility(GONE);link.setVisibility(GONE);
        setBounds(title,190,154,780,286);
        setBounds(titleLogo,194,154,620,286);
        String info=movieInfo(film,service);
        // Keep a long video subtitle with the service instead of orphaning a separator.
        if(film.tvSource&&info.isEmpty()&&film.title.length()>24){
            int split=film.title.indexOf(" · ");
            if(split>0&&split+3<film.title.length()){
                bindLabel(title,film.title.substring(0,split));
                info=film.title.substring(split+3);
            }
        }
        if(!film.episodeLabel.isEmpty()&&film.detailTitle!=null&&!film.detailTitle.isEmpty()&&!film.detailTitle.equals(film.title))
            info+="  ·  "+film.detailTitle;
        int left=194;
        if(service!=null){
            int width=film.packageName.equals(TvSuggestions.YOUTUBE)?134:film.packageName.equals(JellyfinClient.PACKAGE)?42:
                    film.packageName.equals("com.amazon.amazonvideo.livingroom")?116:84;
            setBounds(providerMark,left,470,width,39);
            left+=width+30;
        }
        bindLabel(meta,info);
        setBounds(meta,left,469,1088-left,42);
        int width=Math.min(440,Math.max(244,(int)Math.ceil(play.getPaint().measureText(play.getText().toString()))+108));
        setBounds(play,194,QUEUE_ACTION,width,68);
        boolean timed=film.remainingMs()>0;
        String until=timed?ContinueWatching.remaining(film):"";
        int room=Math.min(310,(int)Math.ceil(remainingTime.getPaint().measureText(until))+12);
        int start=194+width+40;
        boolean progress=timed&&film.progress>=0;
        if(progress){
            int length=Math.min(350,1126-start-room-26);
            setBounds(heroProgress,start,QUEUE_ACTION+30,length,8);
            start+=length+26;
            showProgress(heroProgress,film);
        }
        bindLabel(remainingTime,until);
        setBounds(remainingTime,start,QUEUE_ACTION+11,room,46);
        remainingTime.setVisibility(timed?VISIBLE:GONE);heroProgress.setVisibility(progress?VISIBLE:GONE);
        play.setContentDescription(play.getText()+", "+film.title+", "+film.provider+", "+info+(timed?", "+until:"")+", "+(resumeIndex+1)+" / "+resumeQueue.size());
        if(resumeQueue.size()>1&&active){
            if(resumeStrip==null){
                resumeStrip=new VelaResumeStrip(activity,images,symbol("chevron_right",32),this::providerBrand);
                place(resumeStrip,1143,QUEUE_ACTION-25,VelaResumeStrip.SPAN,118);
            }
            resumeStrip.setAlpha(sidebarOpen?0f:1f);
            resumeStrip.bind(resumeQueue,resumeIndex);
        }
    }
    private void layoutPlaybackAction(){
        if(queueHero()||firstHome!=null||nightHome&&compactHero)return;
        // A single row and traversal order for all hero layouts, including empty libraries.
        boolean cinema=nightHome||sectionArtwork;
        LayoutParams action=(LayoutParams)play.getLayoutParams();
        int height=cinema?62:action.height;
        int top=cinema?(sectionArtwork?LIBRARY_ACTION_Y:NIGHT_ACTION_Y):action.topMargin;
        int width=Math.min(470,Math.max(cinema?202:256,(int)Math.ceil(play.getPaint().measureText(play.getText().toString()))+90));
        setBounds(play,194,top,width,height);
        int left=194+width+16;
        if(selected!=null){
            int detailWidth=Math.min(320,Math.max(190,(int)Math.ceil(detailsButton.getPaint().measureText(detailsButton.getText().toString()))+88));
            setBounds(detailsButton,left,top,detailWidth,height);
            left+=detailWidth+16;
        }
        int linkWidth=link.hasFocus()?Math.min(390,(int)Math.ceil(link.getPaint().measureText(link.getText().toString()))+54):height;
        setBounds(link,left,top,linkWidth,height);
    }
    private String appendInfo(String info,String value,int limit){
        if(value.isEmpty())return info;
        String candidate=info.isEmpty()?value:info+"  ·  "+value;
        return meta.getPaint().measureText(candidate)+10<=limit?candidate:info;
    }
    private void layoutMovieInfo(PlexClient.Film film,Drawable service){
        int top=nightHome||browsing()?NIGHT_META_Y:328;
        if(nightHome&&compactHero)top+=POSTER_COPY_OFFSET;
        int start=194;
        if(service!=null){
            int w=film.packageName.equals(TvSuggestions.YOUTUBE)?119:film.packageName.equals(JellyfinClient.PACKAGE)?36:
                    film.packageName.equals("com.amazon.amazonvideo.livingroom")?99:76;
            setBounds(providerMark,start,top,w,35);
            start+=w+22;
        }
        boolean timed=nightHome&&!compactHero&&film.continuing&&film.remainingMs()>0;
        progressOwner(timed?film:null);
        String until=timed?ContinueWatching.remaining(film):"";
        int length=timed?Math.min(298,8+(int)Math.ceil(remainingTime.getPaint().measureText(until))):0;
        int bar=timed&&film.progress>=0?144:0;
        int available=(timed?1200-length-bar-50:1060)-start;
        String info=appendInfo(movieInfo(film,service),film.videoQuality,available);
        String audio=film.audioFormat;
        if(timed&&audio.startsWith("Dolby Digital"))audio="DD"+audio.substring("Dolby Digital".length());
        info=appendInfo(info,audio,available);
        if(film.homeRating>0){
            int tenths=(int)Math.round(10*film.homeRating);
            info=appendInfo(info,"★ "+tenths/10+"."+tenths%10,available);
        }
        bindLabel(meta,info);
        if(timed){
            bindLabel(remainingTime,until);
            int textWidth=Math.min(available,10+(int)Math.ceil(meta.getPaint().measureText(info)));
            int x=start+(info.isEmpty()?0:textWidth+22);
            if(bar>0){
                setBounds(heroProgress,x,top+15,bar,6);
                x+=bar+16;
                showProgress(heroProgress,film);
            }
            setBounds(remainingTime,x,top,length,35);
            available=textWidth;
        }
        setBounds(meta,start,top,Math.max(1,available),35);
        remainingTime.setVisibility(timed?VISIBLE:GONE);
        heroProgress.setVisibility(timed&&film.progress>=0?VISIBLE:GONE);
    }
    private Drawable providerBrand(PlexClient.Film film){return film.packageName.equals(JellyfinClient.PACKAGE)?activity.getDrawable(R.drawable.brand_jellyfin):film.packageName.equals("com.plexapp.android")?brand(0):film.packageName.equals(TvSuggestions.YOUTUBE)?brand(1):film.packageName.equals("com.amazon.amazonvideo.livingroom")?brand(2):null;}
    static int backdropWidth(int preferred,int pixels,boolean cinema){
        if(pixels<=0||pixels>=1920)return preferred;
        // The layout is a 1920-wide stage. Round up for the 16:9 image pipeline.
        int needed=(pixels*(cinema?1485:1824)+1919)/1920;
        return Math.min(preferred,Math.max(CinemaImages.MIN_BACKDROP_WIDTH,((needed+15)/16)*16));
    }
    private String heroPath(PlexClient.Film film){
        return film.tvSource&&(nightHome||sectionArtwork)&&film.landscape&&android.text.TextUtils.isEmpty(film.art)
                ?film.thumb:film.art;
    }
    private boolean hasHero(PlexClient.Film film){
        return film!=null&&heroBitmap!=null&&!artReleased&&heroServer.equals(displayedServer)
                &&heroKey.equals(film.provider+film.key)&&Objects.equals(heroArtPath,heroPath(film));
    }
    private void retireBackdrop(){
        if(heroBitmap==null)return;
        heroBitmap=null;
        backdrop.animate().cancel();
        int duration=sidebarOpen||!nightHome?0:Visuals.duration(activity,145);
        if(duration==0){backdrop.setImageDrawable(null);return;}
        // Fade the already displayed frame while the next one decodes. No second wallpaper layer.
        backdrop.animate().alpha(0f).setDuration(duration).withEndAction(()->{
            if(heroBitmap==null)backdrop.setImageDrawable(null);
        }).start();
    }
    private void selectFilm(PlexClient.Film film){
        clearSynopsis();armCinema();
        if(nightHome&&!queueHero())main.postDelayed(synopsisJob,190);
        final String artPath=heroPath(film);
        boolean same=hasHero(film);
        // Two episodes can share one server image. Keep the existing bitmap in its
        // view instead of fading it out, decoding it again and sampling brightness.
        boolean shared=!same&&selected!=null&&!film.tvSource&&!selected.tvSource
                &&heroCinematic==(nightHome||sectionArtwork)&&!android.text.TextUtils.isEmpty(artPath)
                &&artPath.equals(heroArtPath)&&Objects.equals(film.provider,selected.provider)
                &&Objects.equals(film.packageName,selected.packageName)
                &&Objects.equals(film.type,selected.type)&&hasHero(selected);
        if(shared)heroKey=film.provider+film.key;
        boolean reuseBackdrop=same||shared;
        boolean sameTitle=(shared||same&&sameFilm(selected,film))&&Objects.equals(film.logo,selected.logo)
                &&(film.logo==null||film.logo.isEmpty()||titleLogo.getDrawable()!=null);
        // The header owns this drawable. Keep it across titles from the same
        // service instead of rebuilding a vector or bitmap wrapper on each key.
        Drawable provider=selected!=null&&Objects.equals(film.packageName,selected.packageName)
                ?providerMark.getDrawable():null;
        selected=film;
        if(sidebarOpen)syncSidebarScene();
        bindLabel(title,film.title);
        if(provider==null){
            provider=providerBrand(film);
            providerMark.setImageDrawable(provider);
        }
        providerMark.setVisibility(provider==null?GONE:VISIBLE);
        // Night Home has its own short description and action, bound to the selected poster.
        if(nightHome){
            bindLabel(play,film.continuing&&!film.nextEpisode?L10n.text("Resume"):Ui.tr("Ver em ","Watch in ","Ver en ")+film.provider);
        }else if(browsing()){
            bindLabel(summary,film.summary);
            bindLabel(play,film.continuing&&!film.nextEpisode?L10n.text("Resume"):L10n.text("Open in ")+film.provider);
        }else{
            bindLabel(connection,(film.packageName.equals(JellyfinClient.PACKAGE)?film.continuing?Ui.tr("Continuar assistindo","Continue watching","Seguir viendo"):film.recentlyAdded?Ui.tr("Adicionados recentemente","Recently added","Últimas subidas"):Ui.tr("Sua biblioteca","Your library","Tu biblioteca"):film.section)+(!film.tvSource?" · "+(filter==0?homeLibrary:plex).nameFor(film):provider==null?" · "+film.provider:""));
            bindLabel(summary,film.summary);
            bindLabel(play,film.nextEpisode?Ui.tr("Ver em ","Watch in ","Ver en ")+film.provider:film.continuing?Ui.tr("Continuar em ","Resume in ","Continuar en ")+film.provider:Ui.tr("Abrir ","Open ","Abrir ")+film.provider);
        }
        if(queueHero())layoutQueue(film,provider);
        else if(nightHome||sectionArtwork)layoutMovieInfo(film,provider);
        else{
            String metadata=film.meta==null?"":film.meta;
            meta.setText(metadata+(film.continuing&&film.remainingMs()>0?(metadata.isEmpty()?"":"  ·  ")+ContinueWatching.remaining(film):""));
        }
        if(!queueHero())layoutPlaybackAction();
        if(rowsOnly()){hideHero();imageGeneration++;if(heroRequest!=null)heroRequest.cancel();if(logoRequest!=null)logoRequest.cancel();heroBitmap=null;backdrop.setImageDrawable(null);return;}
        titleLogo.setContentDescription(film.title);
        if(sameTitle){syncMovieTitle();return;}
        title.setVisibility(VISIBLE);titleLogo.setVisibility(GONE);titleLogo.setImageDrawable(null);
        int generation=++imageGeneration;if(heroLoad!=null){main.removeCallbacks(heroLoad);heroLoad=null;}
        if(heroRequest!=null)heroRequest.cancel();if(logoRequest!=null)logoRequest.cancel();
        if(!active)return;
        heroLoad=()->{
            heroLoad=null;
            if(!active||closed||generation!=imageGeneration)return;
            // A quick return may still have the original backdrop while its logo was cleared.
            if(reuseBackdrop){loadTitleLogo(film,generation);return;}
            loadBackdrop(film,artPath,generation);
            loadTitleLogo(film,generation);
        };
        main.postDelayed(heroLoad,90);
    }
    // A successful metadata refresh may be the first since a network outage.
    // Retry just the missing artwork without restarting the current selection.
    private void retryMissingArt(){
        if(!active||closed||filter!=0||artReleased)return;
        schedulePosters();
        if(selected==null||rowsOnly()||heroLoad!=null)return;
        String path=heroPath(selected);
        if(!android.text.TextUtils.isEmpty(path)&&!hasHero(selected)
                &&(heroRequest==null||!heroRequest.pending()))loadBackdrop(selected,path,imageGeneration);
        if(titleLogo.getDrawable()==null&&(logoRequest==null||!logoRequest.pending()))
            loadTitleLogo(selected,imageGeneration);
    }
    private void loadBackdrop(PlexClient.Film film,String artPath,int generation){
        // A refresh in the background must not paint the current shelf behind a different series.
        if(seriesFilm!=null&&seriesFilm!=film&&borrowedBackdrop)return;
        if(VelaStyle.minimal(activity))return;
        if(nightHome||sectionArtwork)retireBackdrop();
        CinemaImages.Ready art=b->{if(active&&!closed&&generation==imageGeneration){
            boolean switching=backdrop.getDrawable()!=null;
            heroBitmap=b;heroKey=film.provider+film.key;heroArtPath=artPath;
            heroServer=displayedServer;heroCinematic=nightHome||sectionArtwork;
            backdrop.setImageBitmap(b);
            boolean minimal=VelaStyle.minimal(activity);
            if(nightHome||sectionArtwork){
                int kind=film.tvSource?1:"movie".equals(film.type)?2:0;
                if(kind!=backdropKind){
                    ((GradientDrawable)backdropLeft.getBackground()).setColors(SHADES[kind]);
                    backdropKind=kind;
                }
                int shade=Appearance.backdropIndex(activity);
                float strength=Math.max(0,images.brightness()-.42f);
                backdropBottom.setAlpha(1f);
                backdropShade.setAlpha(Math.max(shade==0?.30f:0,strength*(shade==2?.20f:.39f)));
            }
            backdrop.animate().cancel();
            int duration=minimal||sidebarOpen?0:Visuals.duration(activity,230);
            boolean drift=duration>0&&(nightHome||sectionArtwork);
            backdrop.setTranslationX(drift?12f:0f);
            float entry=switching?Math.max(.40f,Math.min(.78f,backdrop.getAlpha())):.40f;
            backdrop.setAlpha(minimal?0:duration>0?entry:1f);
            if(duration>0)backdrop.animate().alpha(1f).translationX(0).setDuration(duration).start();
            if(sidebarOpen)syncSidebarScene();}};
        boolean light=Visuals.light(activity);
        int artWidth=nightHome||sectionArtwork?(light?960:1440):(light?1280:1920);
        if(VelaPerformance.balanced(activity))artWidth=Math.min(1280,artWidth);
        artWidth=backdropWidth(artWidth,getResources().getDisplayMetrics().widthPixels,nightHome||sectionArtwork);
        int artHeight=artWidth*9/16;
        heroRequest=film.tvSource?images.loadTv(artPath,artWidth,artHeight,art)
                :images.load(artPath,artWidth,artHeight,art);
    }
    private void loadTitleLogo(PlexClient.Film film,int generation){
        if(film.tvSource||film.logo==null||film.logo.isEmpty())return;
        logoRequest=images.loadLogo(film.logo,b->{
            if(active&&!closed&&generation==imageGeneration){titleLogo.setImageBitmap(b);syncMovieTitle();}
        });
    }
    private static String humanDuration(PlexClient.Film film,String value){
        if(film.durationMs<=3600000||!value.endsWith(" min"))return value;
        long mins=film.durationMs/60000;
        String minutes=mins+" min";
        if(!value.endsWith(minutes))return value;
        int split=value.length()-minutes.length();
        if(split>0&&Character.isDigit(value.charAt(split-1)))return value;
        return value.substring(0,split)+ContinueWatching.duration(mins*60000);
    }
    private static String detailMeta(PlexClient.Film film,String meta){
        String value=android.text.TextUtils.isEmpty(meta)?film.provider:humanDuration(film,meta);
        if(!film.continuing||(!film.nextEpisode&&film.remainingMs()<=0))return value;
        String time=ContinueWatching.remaining(film);
        return android.text.TextUtils.isEmpty(value)?time:value+" · "+time;
    }
    private boolean showWatchedMenu(PlexClient.Film film,View from){
        if(watchedBusy)return true;
        startDetailOverlay(from);
        final int token=++detailGeneration;
        String account=plex.identityFor(film);
        detailSheet=new VelaContentDetails(activity,film.title,detailMeta(film,film.meta),film.summary,film.progress);
        detailSheet.cinema();
        if(film.tvSource)detailSheet.video(film.summary.isEmpty());
        mountLibrarySheet(film);
        VelaContentDetails sheet=detailSheet;sheet.ready=()->!watchedBusy;watchedStatus=sheet.description;watchedMark=null;String path=film.thumb;
        int origin=cards.indexOf(from);
        if(origin>=0&&origin<posterFilms.size()&&origin<posterImages.size()&&posterFilms.get(origin)==film
                &&!(filter==0&&film.continuing&&!film.tvSource)){
            Drawable shown=posterImages.get(origin).getDrawable();
            if(shown instanceof BitmapDrawable)sheet.image.setImageBitmap(((BitmapDrawable)shown).getBitmap());
        }
        if(film.tvSource&&hasHero(film)&&path.equals(heroPath(film))){
            sheet.image.setImageBitmap(heroBitmap);
        }else if(!path.isEmpty()){
            CinemaImages.Ready ready=b->{if(detailSheet==sheet)sheet.image.setImageBitmap(b);};
            detailImage=film.tvSource?images.loadTv(path,film.landscape?608:384,film.landscape?342:480,ready)
                    :images.load(path,320,480,ready);
        }
        TextView primary=sheet.action(VelaTheme.Mark.PLAY,L10n.text("Open in ")+film.provider,"",()->{closeOverlay();selectFilm(film);openFilm();});
        if(!film.tvSource&&(film.type.equals("show")||film.type.equals("season")))sheet.action(VelaTheme.Mark.SEASONS,film.type.equals("show")?L10n.text("Seasons"):L10n.text("Episodes"),L10n.text("Browse without leaving Vela"),()->showChildren(film));
        if(plex.canMarkWatched(film)){watchedMark=sheet.action(VelaTheme.Mark.CHECK,L10n.text("Mark as watched"),L10n.text("Updates your connected server"),()->markWatched(film,account));sheet.actions.removeView(watchedMark);sheet.actions.addView(watchedMark,0);primary=watchedMark;}
        try{org.json.JSONObject ref=plex.reference(film);if(ref!=null)sheet.action(VelaTheme.Mark.BOOKMARK,VelaWatchlist.contains(activity,ref.optString("id"))?L10n.text("Remove from Watch later"):L10n.text("Save for later"),"",()->{try{VelaWatchlist.toggle(activity,ref);showWatchedMenu(film,overlayReturn);}catch(Exception bad){sheet.description.setText(L10n.text("Could not save this item."));}});}catch(Exception ignored){}
        if(filter==0&&film.continuing&&(from==play||cards.contains(from))){
            sheet.action(VelaTheme.Mark.VISIBLE,L10n.text("Hide from Continue watching"),
                    L10n.text("Only in this profile. Progress is kept."),()->{
                if(detailSheet!=sheet||!account.equals(plex.identityFor(film)))return;
                if(!VelaResumeHidden.hide(activity,film,selected)){note(L10n.text("Could not save the change."));return;}
                int slot=resumeIndex;
                closeOverlay();
                showFilms();
                // Stay at the same position if another programme remains in that slot.
                if(queueHero()){
                    int index=Math.min(slot,resumeQueue.size()-1);
                    if(resumeIndex!=index){resumeIndex=index;selectFilm(resumeQueue.get(index));}
                    play.requestFocus();
                }else if(!cards.isEmpty())cards.get(Math.max(0,Math.min(origin,cards.size()-1))).requestFocus();
                else focusPrimary();
                note(L10n.text("Hidden. Restore from Personalisation."));
            });
        }
        if(queueHero()&&from==play){
            sheet.action(VelaTheme.Mark.ORGANIZE,L10n.text("Edit home sections"),"",()->{closeOverlay();((VelaHub.Owner)activity).toolsLayout();});
            sheet.action(VelaTheme.Mark.LIBRARY,link.getContentDescription().toString(),"",()->{closeOverlay();manageLibrary();});
        }
        if(film.alternative!=null)sheet.action(VelaTheme.Mark.PLAY,L10n.text("Also available on ")+film.alternative.provider,"",()->showWatchedMenu(film.alternative,overlayReturn));sheet.action(VelaTheme.Mark.BACK,L10n.text("Back"),"",this::closeOverlay);primary.requestFocus();
        if(!film.tvSource)detailWork=io.submit(()->{try{if(!account.equals(plex.identityFor(film)))return;PlexClient.Film fresh=plex.detail(film);main.post(()->{if(active&&!closed&&detailGeneration==token&&detailSheet==sheet&&!watchedBusy&&account.equals(plex.identityFor(film))&&fresh!=null){sheet.metadata.setText(detailMeta(film,fresh.meta));sheet.description.setText(fresh.summary.isEmpty()?L10n.text("No description supplied by this source."):fresh.summary);}});}catch(Exception unavailable){}});return true;
    }
    private void mountLibrarySheet(PlexClient.Film film){
        if(hasHero(film)&&!VelaStyle.minimal(activity)&&(!film.tvSource||!film.thumb.equals(heroPath(film)))){
            ImageView scene=new ImageView(activity);scene.setScaleType(ImageView.ScaleType.CENTER_CROP);
            scene.setImageBitmap(heroBitmap);scene.setAlpha(.74f);scene.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            detailCanvas.addView(scene,new LayoutParams(-1,-1));
            View shade=new View(activity);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{BG,0xE9090A0D,0xBD090A0D,0x48090A0D}));
            detailCanvas.addView(shade,new LayoutParams(-1,-1));
        }
        LayoutParams sheetBounds=new LayoutParams(1640,824);sheetBounds.leftMargin=46;sheetBounds.topMargin=54;overlay.addView(detailSheet,sheetBounds);
    }
    // Stored values also identify cached episodes. Translate only the displayed season prefix.
    static String episodeCoordinates(String label){
        if(label.length()<2||!Character.isDigit(label.charAt(1))||
                !(label.startsWith("T")||label.startsWith("S")))return label;
        String locale=Ui.locale().getLanguage();
        char prefix=("es".equals(locale)||"pt".equals(locale))?'T':'S';
        return label.charAt(0)==prefix?label:prefix+label.substring(1);
    }
    /** Plex and Jellyfin also append episode coordinates to their metadata. */
    private static String episodeMetadata(PlexClient.Film film){
        if("episode".equals(film.type)&&film.durationMs>0)
            return ContinueWatching.duration(film.durationMs);
        String value=film.meta==null?"":humanDuration(film,film.meta.trim());
        if(film.episodeLabel.isEmpty())return value;
        String suffix=film.episodeLabel;
        if(!value.endsWith(suffix))suffix=suffix.replace(" · "," ");
        if(!value.endsWith(suffix))return value;
        String prefix=value.substring(0,value.length()-suffix.length()).trim();
        if(prefix.isEmpty())return "";
        return prefix.endsWith("·")?prefix.substring(0,prefix.length()-1).trim():value;
    }
    private void showChildren(PlexClient.Film parent){
        loadChildren(parent,0,0,new CatalogFilters.PageHistory());
    }
    private void loadChildren(PlexClient.Film parent,int from,int offset,CatalogFilters.PageHistory history){
        startDetailOverlay(overlayReturn);
        final int token=++detailGeneration;
        String account=plex.identityFor(parent);
        String section=L10n.text(parent.type.equals("show")?"Seasons":"Episodes");
        VelaContentDetails sheet=new VelaContentDetails(activity,parent.title,parent.provider+"   ·   "+section,parent.summary,-1);
        detailSheet=sheet;
        sheet.chapters();mountLibrarySheet(parent);
        if(!parent.thumb.isEmpty())detailImage=images.load(parent.thumb,320,480,b->{if(detailSheet==sheet)sheet.image.setImageBitmap(b);});
        sheet.action(L10n.text("Loading…"),"",()->{}).setEnabled(false);
        detailWork=io.submit(()->{
            try{
                if(!account.equals(plex.identityFor(parent)))return;
                PlexClient.LibraryPage page=plex.children(parent,offset);
                main.post(()->{
                    if(!active||closed||token!=detailGeneration||detailSheet!=sheet||!account.equals(plex.identityFor(parent)))return;
                    history.arrived(from,page.offset);
                    sheet.actions.removeAllViews();TextView first=null;
                    for(PlexClient.Film child:page.films){
                        String label=child.episodeLabel.isEmpty()?child.title:episodeCoordinates(child.episodeLabel)+" · "+(child.detailTitle.isEmpty()?child.title:child.detailTitle);
                        TextView row=sheet.action(child.type.equals("season")?VelaTheme.Mark.SEASONS:VelaTheme.Mark.PLAY,label,episodeMetadata(child),()->{
                            if(child.type.equals("season"))showChildren(child);
                            else showWatchedMenu(child,overlayReturn);
                        });
                        if(first==null)first=row;
                    }
                    if(page.films.isEmpty())sheet.description.setText(L10n.text("No items on this page."));
                    if(history.hasPrevious())sheet.action(VelaTheme.Mark.BACK,L10n.text("‹ Previous"),"",()->loadChildren(parent,page.offset,history.previous(),history));
                    if(page.hasNext())sheet.action(VelaTheme.Mark.NEXT,L10n.text("Next ›"),"",()->loadChildren(parent,page.offset,page.nextOffset(),history));
                    TextView back=sheet.action(VelaTheme.Mark.BACK,L10n.text("Back to details"),"",()->showWatchedMenu(parent,overlayReturn));
                    (first==null?back:first).requestFocus();
                });
            }catch(Exception error){
                main.post(()->{
                    if(!active||closed||token!=detailGeneration||detailSheet!=sheet||!account.equals(plex.identityFor(parent)))return;
                    sheet.actions.removeAllViews();
                    sheet.description.setText(L10n.text("Could not load this page. Your library is unchanged."));
                    sheet.action(L10n.text("Retry"),"",()->loadChildren(parent,from,offset,history)).requestFocus();
                    sheet.action(VelaTheme.Mark.BACK,L10n.text("Back to details"),"",()->showWatchedMenu(parent,overlayReturn));
                });
            }
        });
    }
    private void cancelDetails(){
        detailGeneration++;
        if(detailWork!=null){detailWork.cancel(true);detailWork=null;}
        if(detailImage!=null){detailImage.cancel();detailImage=null;}
        if(detailSheet!=null){detailSheet.image.setImageDrawable(null);detailSheet=null;}
        watchedStatus=null;
        watchedMark=null;
    }
    private void markWatched(PlexClient.Film film,String account){
        if(watchedBusy)return;watchedBusy=true;TextView status=watchedStatus,action=watchedMark;if(action!=null)action.setEnabled(false);status.setText(Ui.tr("Salvando no servidor…","Saving to the server…","Guardando en el servidor…"));
        io.execute(()->{try{
            plex.markWatched(film,account);List<PlexClient.Film> fresh=null;try{fresh=homeLibrary.library();}catch(Exception ignored){}final List<PlexClient.Film> updated=fresh;
            main.post(()->{watchedBusy=false;if(closed||!account.equals(plex.identityFor(film)))return;List<PlexClient.Film> remaining=new ArrayList<>();for(PlexClient.Film f:films)if(!f.continuing||!film.key.equals(f.key)||!film.packageName.equals(f.packageName))remaining.add(f);extraResume=new ArrayList<>(extraResume);extraResume.removeIf(f->film.key.equals(f.key)&&film.packageName.equals(f.packageName));collectionSignature="";films=updated==null?remaining:updated;refreshedAt=updated==null?0:SystemClock.elapsedRealtime();if(!active){libraryDirty=true;return;}boolean same=watchedStatus==status&&overlay.getVisibility()==VISIBLE;if(same)closeOverlay();showFilms();loadCollections();if(same&&!queueHero()&&!cards.isEmpty())cards.get(0).requestFocus();note(Ui.tr("Marcado como assistido","Marked as watched","Marcado como visto"));});
        }catch(Exception failure){main.post(()->{watchedBusy=false;if(closed||watchedStatus!=status||overlay.getVisibility()!=VISIBLE)return;if(action!=null){action.setEnabled(true);action.requestFocus();}status.setText(Ui.tr("Não foi possível confirmar a alteração. Atualize a biblioteca antes de tentar novamente.","Could not confirm the change. Refresh the library before trying again.","No se ha podido confirmar el cambio. Actualiza la biblioteca antes de volver a intentarlo."));});}});
    }
    private void openFilm(){
        if(emptyFilter()){
            CatalogFilters.Query query=catalogQuery.copy();
            query.values.clear();query.search="";
            catalogQueries.put(catalogSection.key,query.copy());
            catalogQuery=query;resetCatalogPage();
            showFilms();loadCatalog(catalogSection.key,0,true);
            return;
        }
        if(selected==null){LibraryClient shown=filter==0?homeLibrary:plex;if(filter==3)openPackage(TvSuggestions.YOUTUBE,"YouTube");else if(!shown.connected()){if(filter==0&&!VelaLayout.source(activity).equals("current"))activity.startActivity(new Intent(activity,shown.linkActivity()));else manageLibrary();}else openPackage(shown.packageName(),shown.provider());return;}
        refreshedAt=0;
        if(selected.tvSource){Intent intent=ContinueWatching.launch(activity,selected);if(intent!=null)launch(intent);else openPackage(selected.packageName,selected.provider);return;}
        Intent intent=plex.open(selected);if(intent!=null)launch(intent);else note(L10n.text("Could not open this option."));
    }
    private void manageLibrary(){if(toolsLayer!=null){((HomeActivity)activity).afterTools(v->v.manageLibrary());return;}activity.startActivity(plex.both()?new Intent(activity,SettingsActivity.class).putExtra("page",21):plex.connected()?new Intent(activity,plex.linkActivity()):new Intent(activity,SettingsActivity.class).putExtra("page",14));}
    private void openPackage(String pkg,String name){if(toolsLayer!=null){((HomeActivity)activity).afterTools(v->v.openPackage(pkg,name));return;}Intent intent=HomeApps.launchIntent(activity.getPackageManager(),pkg);if(intent==null){note(name+L10n.text(" is not installed."));return;}launch(intent);}
    private void launch(Intent intent){try{activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(ActivityNotFoundException|SecurityException e){note(L10n.text("Could not open this option."));}}
    private void note(String s){Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
    private void releaseAppsGrid(){if(installedApps!=null){installedApps.release();installedApps=null;}}
    private void resetOverlayChrome(){if(detailCanvas!=null){stage.removeView(detailCanvas);detailCanvas=null;}LayoutParams full=new LayoutParams(1920,1080);overlay.setLayoutParams(full);if(detailHeading!=null){pageTitle.setText(detailHeading);detailHeading=null;}}
    private TextView startDetailOverlay(View from){TextView close=startOverlay("",from);close.setVisibility(GONE);detailHeading=pageTitle.getText();pageTitle.setText(L10n.text("Details"));LayoutParams content=new LayoutParams(1790,940);content.leftMargin=112;content.topMargin=116;overlay.setLayoutParams(content);overlay.setBackgroundColor(Color.TRANSPARENT);
        detailCanvas=new FrameLayout(activity);detailCanvas.setBackground(VelaTheme.canvas());
        detailCanvas.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        stage.addView(detailCanvas,stage.indexOfChild(sharedHeader),new LayoutParams(1920,1080));LayoutParams button=(LayoutParams)close.getLayoutParams();button.leftMargin=1570;button.topMargin=8;close.setLayoutParams(button);return close;}
    private TextView startOverlay(String heading,View from){wakeCinema();clearSynopsis();resetOverlayChrome();cancelDetails();releaseFilterSheet();releaseAppsGrid();overlayReturn=from;setSidebar(false);surface.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);sidebar.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);if(panels!=null)panels.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);overlay.removeAllViews();overlay.setBackgroundColor(0xFD0C0D12);overlay.setVisibility(VISIBLE);TextView h=text(heading,38,WHITE,Ui.displaySemibold);LayoutParams p=new LayoutParams(1400,70);p.leftMargin=84;p.topMargin=68;overlay.addView(h,p);TextView close=button(Ui.tr("Fechar","Close","Cerrar"),20);p=new LayoutParams(140,56);p.leftMargin=1692;p.topMargin=76;overlay.addView(close,p);close.setOnClickListener(v->closeOverlay());return close;}
    private void closeOverlay(){
        if(overlay.getVisibility()!=VISIBLE)return;
        View target=overlayReturn;
        overlayReturn=null;
        cancelDetails();releaseFilterSheet();releaseAppsGrid();
        overlay.setVisibility(GONE);overlay.removeAllViews();resetOverlayChrome();
        surface.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        sidebar.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if(panels!=null)panels.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if(target==null||!target.isAttachedToWindow()||!target.requestFocus())focusPrimary();
    }
    private void showApps(View from){openPanel(new Intent(HomeScreenHost.APPS));}
    private void option(String label,int y,Runnable action,boolean focus){TextView v=button(label,23);LayoutParams p=new LayoutParams(740,82);p.leftMargin=84;p.topMargin=y;overlay.addView(v,p);v.setOnClickListener(w->action.run());if(focus)v.requestFocus();}
    private void showSettings(View from){openPanel(new Intent(activity,SettingsActivity.class));}
    private void showInputs(View from){openPanel(new Intent(HomeScreenHost.INPUTS));}
    boolean onKey(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            armCinema();
            int key=event.getKeyCode(),step=VelaPerformance.stride(event.getRepeatCount());
            if(step>1&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE&&panels==null&&!livePage&&toolsLayer==null&&
                    (key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)){
                View focus=activity.getCurrentFocus();
                for(Shelf shelf:shelves){
                    int from=shelf.items.indexOf(focus);
                    if(from<0)continue;
                    int to=Math.max(0,Math.min(shelf.items.size()-1,from+(key==KeyEvent.KEYCODE_DPAD_LEFT?-step:step)));
                    if(from!=to&&shelf.items.get(to).requestFocus())return true;
                    break;
                }
            }
        }
        if(event.getKeyCode()==KeyEvent.KEYCODE_INFO&&overlay.getVisibility()!=VISIBLE&&panels==null&&!livePage&&selected!=null){if(event.getAction()==KeyEvent.ACTION_UP)showWatchedMenu(selected,activity.getCurrentFocus());return true;}
        if(panels!=null&&menuPackage==null&&reorderOriginal==null&&overlay.getVisibility()!=VISIBLE&&!sidebarFocused())return panels.onKey(event);
        if(livePage&&overlay.getVisibility()!=VISIBLE&&liveTv.onKey(event))return true;
        int code=event.getKeyCode();boolean confirm=code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER||code==KeyEvent.KEYCODE_BUTTON_A;
        if(confirm&&watchedBusy)return true;if(confirm&&consumeConfirmUp){if(event.getAction()==KeyEvent.ACTION_UP){consumeConfirmUp=false;confirmHeld=false;reorderConfirmArmed=false;menuConfirmArmed=false;}return true;}
        if(menuPackage!=null){
            if(confirm){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)menuConfirmArmed=true;else if(event.getAction()==KeyEvent.ACTION_UP&&menuConfirmArmed){if(menuAction==0)moveFromShortcutMenu();else removeFromShortcutMenu();}return true;}
            if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE){if(event.getAction()==KeyEvent.ACTION_UP)closeShortcutMenu(true);return true;}
            if(code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT){if(event.getAction()==KeyEvent.ACTION_DOWN){menuAction=1-menuAction;(menuAction==0?shortcutMove:shortcutRemove).requestFocus();styleShortcutMenu();}return true;}
            if(code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN&&moveFromShortcutMenu())moveReorder(code==KeyEvent.KEYCODE_DPAD_DOWN);return true;}
        }
        if(reorderOriginal!=null){
            if(confirm){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)reorderConfirmArmed=true;else if(event.getAction()==KeyEvent.ACTION_UP&&reorderConfirmArmed)finishReorder(true);return true;}
            if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE){if(event.getAction()==KeyEvent.ACTION_UP)finishReorder(false);return true;}
            if(code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN)moveReorder(code==KeyEvent.KEYCODE_DPAD_DOWN);return true;}
            if(code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT)return true;
        }
        if(confirm)confirmHeld=event.getAction()==KeyEvent.ACTION_DOWN&&(appButtons.contains(activity.getCurrentFocus())||cards.contains(activity.getCurrentFocus())||queueHero()&&play.hasFocus());
        if(queueHero()&&play.hasFocus()&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE&&!livePage&&panels==null&&toolsLayer==null){
            if(code==KeyEvent.KEYCODE_MENU){
                if(event.getAction()==KeyEvent.ACTION_UP)showWatchedMenu(selected,play);
                return true;
            }
            if(code==KeyEvent.KEYCODE_DPAD_RIGHT||code==KeyEvent.KEYCODE_DPAD_LEFT&&resumeIndex>0){
                if(event.getAction()==KeyEvent.ACTION_DOWN&&resumeQueue.size()>1){
                    queueReturnId=View.NO_ID;
                    resumeIndex=(resumeIndex+(code==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1))%resumeQueue.size();
                    selectFilm(resumeQueue.get(resumeIndex));
                }
                return true;
            }
        }
        int key=event.getKeyCode();if(key==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP){if(overlay.getVisibility()==VISIBLE){if(filterSheet==null||!filterSheet.back())closeOverlay();}else if(sidebarOpen)leaveSidebar();else activeSide().requestFocus();}return true;}
        if(browsing()&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE&&!livePage&&panels==null&&toolsLayer==null
                &&catalogNavigation(event))return true;
        if(firstHome!=null&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE&&!livePage&&panels==null&&toolsLayer==null
                &&(key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_LEFT)){
            View now=activity.getCurrentFocus();
            boolean tv=firstTelevision.getVisibility()==VISIBLE;
            View dest=key==KeyEvent.KEYCODE_DPAD_RIGHT?(now==play&&tv?firstTelevision:
                    (now==play||now==firstTelevision)&&libraryApps.getVisibility()==VISIBLE?libraryApps:null):
                    now==libraryApps&&tv?firstTelevision:now==libraryApps||now==firstTelevision?play:null;
            if(dest!=null){
                if(event.getAction()==KeyEvent.ACTION_DOWN)dest.requestFocus();
                return true;
            }
        }
        if((nightHome||compactHero)&&overlay.getVisibility()!=VISIBLE&&!sidebarOpen&&!livePage&&panels==null&&toolsLayer==null
            &&(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)){
            View current=activity.getCurrentFocus();
            if(cards.contains(current)||(current==play&&key==KeyEvent.KEYCODE_DPAD_DOWN)){
                int dest=key==KeyEvent.KEYCODE_DPAD_UP?current.getNextFocusUpId():current.getNextFocusDownId();
                View target=dest==View.NO_ID?null:surface.findViewById(dest);
                // The card itself owns the action while browsing. Restore the
                // real queue button just before transferring focus back to it.
                if(target==play&&compactHero&&event.getAction()==KeyEvent.ACTION_DOWN)play.setVisibility(VISIBLE);
                if(target!=null&&target.isShown()){
                    if(event.getAction()==KeyEvent.ACTION_DOWN){
                        if(target==play&&key==KeyEvent.KEYCODE_DPAD_UP&&!resumeQueue.isEmpty()
                                &&!shelves.isEmpty()&&shelves.get(0).items.contains(current))queueReturnId=current.getId();
                        target.requestFocus();
                    }
                    return true;
                }
            }
        }
        if(key==KeyEvent.KEYCODE_DPAD_LEFT&&overlay.getVisibility()!=VISIBLE&&!sidebarOpen){View focus=activity.getCurrentFocus();if(focus==play||focus==libraryChooser||firstPoster(focus)){if(event.getAction()==KeyEvent.ACTION_DOWN)activeSide().requestFocus();return true;}}
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&browsing()&&!sidebarOpen&&overlay.getVisibility()!=VISIBLE&&!cards.isEmpty()&&activity.getCurrentFocus()==cards.get(cards.size()-1)&&catalogPage!=null&&catalogPage.hasNext()){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&!catalogLoading)loadCatalog(catalogSection.key,catalogPage.nextOffset(),true);return true;
        }
        return false;
    }
}
