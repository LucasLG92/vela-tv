package tv.vela.launcher;

import android.content.*;
import android.database.ContentObserver;
import android.media.tv.TvContract;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static tv.vela.launcher.LiteTvUi.*;

/** Six canvas rows or twelve channel cards; only that page's EPG and logos are held in memory. */
final class LiteAntennaGuide extends FrameLayout implements AutoCloseable {
    private static final int TIMELINE_TOP=VelaGuideHeader.RULER-LiteHomeActivity.CONTENT_TOP;
    private VelaGuideHeader.Categories drawer;
    private boolean focusFirstProgramme=true;
    private TextView[] toolbar;
    interface Host {void navigation();void permission();void nativeTv();void play(LiveTvData.Channel c,List<LiveTvData.Channel> channels);void longPress();default boolean ownsFocus(){return true;}default boolean header(View from){navigation();return true;}}
    private final Host host;private final LiteAntennaData source;private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Logos logos;private final Favourites favourites;
    private final List<View> categoryViews=new ArrayList<>();private final List<Logo> logoViews=new ArrayList<>();private final FrameLayout body;
    private List<LiveTvData.Channel> all=Collections.emptyList(),filtered=Collections.emptyList(),visible=Collections.emptyList();
    private Map<String,List<LiveTvData.Programme>> programmes=Collections.emptyMap();private final Map<String,android.graphics.Bitmap> pageLogos=new HashMap<>();
    private final VelaGuideBackdrop guideBackdrop;
    private VelaGuideHeader guideHeader;
    private TvTimelineView timeline;private LiveTvData.Channel selected;private TextView status,title,timing,remaining,nextWhen,nextTitle;private Progress progress;private Logo detailLogo;
    private CancellationSignal cancellation;private Future<?> job;private int generation,category=2,page;private long shownFrom=Long.MIN_VALUE,from=TvTimelineView.present(System.currentTimeMillis()/1000),cursor=System.currentTimeMillis()/1000;private boolean closed,observing,readingCatalog,loading,following=true;
    private final Map<View,Integer> organizerUnderlay=new IdentityHashMap<>();private TvChannelOrganizer organizer;private FrameLayout modal;private final boolean grid;
    private final LiteAntennaData.Updates updates=new LiteAntennaData.Updates();
    private final Runnable rescan=()->reload(true);
    private final Runnable epgChanged=()->{if(!readingCatalog&&!closed&&modal==null)loadPage(false);};
    private final ContentObserver channelObserver=new ContentObserver(main){public void onChange(boolean self){main.removeCallbacks(rescan);main.postDelayed(rescan,750);}};
    private final ContentObserver programmeObserver=new ContentObserver(main){public void onChange(boolean self){main.removeCallbacks(epgChanged);main.postDelayed(epgChanged,750);}};
    private final Runnable minute=new Runnable(){public void run(){
        if(closed)return;
        main.postDelayed(this,60000-System.currentTimeMillis()%60000);
        if(organizer!=null||modal!=null||readingCatalog)return;
        long now=System.currentTimeMillis()/1000;
        if(timeline!=null){
            timeline.minute(now);
            if(following){
                long current=TvTimelineView.present(now);
                if(current!=from){from=current;cursor=now;loadPage(false);}
                else timeline.followNow(now);
            }
        }else if(grid&&!loading&&!visible.isEmpty()){
            // Cards always show live programmes. Roll their query window forward too.
            long current=TvTimelineView.present(now);
            if(current!=from){from=current;loadPage(false);}
            refreshGrid(now);
        }
        if(selected!=null)updateDetail(selected,timeline==null?current(programmes,selected,now):timeline.programme());
    }};
    LiteAntennaGuide(Context c,LiteAntennaData source,FrameLayout scene,Host host){super(c);this.source=source;this.host=host;logos=new Logos(c);favourites=new Favourites(c);category=Math.max(0,Math.min(5,VelaWorkspace.prefs(c,"lite_tv").getInt("category",2)));grid=VelaWorkspace.prefs(c,"lite_tv").getBoolean("channel_view",false);
        guideBackdrop=grid?null:new VelaGuideBackdrop(c);
        if(guideBackdrop!=null)scene.addView(guideBackdrop,0,new FrameLayout.LayoutParams(-1,LiteHomeActivity.CONTENT_TOP+TIMELINE_TOP+TvTimelineView.HEADER));
        body=new FrameLayout(c);
        // In Guide the actions share the scene's title row, above CONTENT_TOP.
        if(!grid){setClipChildren(false);body.setClipChildren(false);}
        put(this,body,0,0,1790,940);reload(true);main.postDelayed(minute,60000-System.currentTimeMillis()%60000);}
    private void cancel(){generation++;if(cancellation!=null)cancellation.cancel();if(job!=null)job.cancel(true);cancellation=new CancellationSignal();}
    private void observe(){if(observing)return;getContext().getContentResolver().registerContentObserver(TvContract.Channels.CONTENT_URI,true,channelObserver);getContext().getContentResolver().registerContentObserver(TvContract.Programs.CONTENT_URI,true,programmeObserver);observing=true;}
    void reload(boolean catalogue){
        if(closed)return;
        if(!source.permitted()){permissionPanel();return;}
        try{observe();}catch(SecurityException unavailable){permissionPanel();return;}
        if(!catalogue){loadPage(false);return;}
        cancel();loading=true;readingCatalog=true;
        int token=generation,requestedCategory=category;
        CancellationSignal signal=cancellation;
        if(all.isEmpty())drawPage(false);
        job=worker.submit(()->{
            try{
                List<LiveTvData.Channel> found=source.channels(signal);
                main.post(()->{
                    if(closed||token!=generation)return;
                    readingCatalog=false;
                    // Paging and category changes can move the selection while the tuner scans.
                    boolean restore=selected!=null||requestedCategory==category;
                    String old=selected==null?VelaWorkspace.prefs(getContext(),"lite_tv").getString("selected",""):selected.identity;
                    String alias=selected==null?VelaWorkspace.prefs(getContext(),"lite_tv").getString("selected_alias",""):selected.alias;
                    all=found;selected=null;
                    if(restore)for(LiveTvData.Channel c:all)if(c.identity.equals(old)){selected=c;break;}
                    if(restore&&selected==null&&!alias.isEmpty()){
                        LiveTvData.Channel match=null;int count=0;
                        for(LiveTvData.Channel c:all)if(c.alias.equals(alias)){match=c;count++;}
                        if(count==1)selected=match;
                    }
                    logos.clear();filter(true);
                });
            }catch(Exception e){
                main.post(()->{if(!closed&&token==generation){readingCatalog=false;errorPanel(e instanceof SecurityException);}});
            }
        });
    }
    private void statusPanel(String value){clearViews();body.removeAllViews();put(body,text(getContext(),value,28,VelaTheme.SECONDARY),82,110,1480,70);}
    private void errorPanel(boolean permission){if(permission){permissionPanel();return;}statusPanel(t("The television could not share its channels.","La televisión no ha podido compartir sus canales."));TextView retry=button(getContext(),t("Try again","Reintentar"),()->reload(true));put(body,retry,82,220,320,68);TextView nativeTv=button(getContext(),t("Open television","Abrir televisión"),host::nativeTv);put(body,nativeTv,426,220,420,68);retry.requestFocus();}
    private void permissionPanel(){statusPanel(t("Your antenna guide, inside Vela.","Tu guía de antena, dentro de Vela."));put(body,text(getContext(),t("Allow access to the channels and programmes saved by your television.","Permite leer los canales y programas guardados por tu televisión."),24,VelaTheme.SECONDARY),82,200,1510,58);TextView allow=button(getContext(),t("Allow TV guide access","Permitir acceso a la guía"),host::permission);put(body,allow,82,310,560,74);TextView nativeTv=button(getContext(),t("Open television","Abrir televisión"),host::nativeTv);put(body,nativeTv,668,310,420,74);allow.setOnKeyListener((v,k,e)->{if(k==KeyEvent.KEYCODE_DPAD_LEFT&&e.getAction()==0){host.navigation();return true;}return false;});allow.requestFocus();}
    private void filter(boolean preserve){if(new TvPersonalization(getContext(),"antenna").groupHidden(""+category))category=0;List<LiveTvData.Channel> next=new ArrayList<>();for(LiveTvData.Channel c:LiteChannelPersonal.visible(getContext(),all))if(category==0||category==1&&favourites.has(c,all)||category==2&&!c.radio||category==3&&c.radio||category==4&&c.hd&&!c.radio)next.add(c);if(category==5)next=LiteChannelPersonal.recent(getContext(),all);if(category==1)LiteChannelPersonal.sort(getContext(),next,all);if(preserve&&selected!=null&&all.contains(selected)&&!next.contains(selected)){category=0;next=LiteChannelPersonal.visible(getContext(),all);}filtered=next;int count=grid?12:VelaReading.rows(getContext());if(preserve&&selected!=null){int index=filtered.indexOf(selected);if(index>=0)page=index/count;}page=Math.max(0,Math.min(page,Math.max(0,(filtered.size()-1)/count)));loadPage(true);}
    private void loadPage(boolean focus){loadPage(focus,false);}
    private void loadPage(boolean focus,boolean pageOnly){
        if(organizer!=null||closed||!source.permitted())return;
        // The catalogue and page share one worker. Keep the scan alive, draw
        // cached channels now and fetch the new page's EPG once the scan ends.
        if(!readingCatalog)cancel();
        int count=grid?12:VelaReading.rows(getContext()),start=Math.min(page*count,filtered.size());List<LiveTvData.Channel> nextPage=new ArrayList<>(filtered.subList(start,Math.min(start+count,filtered.size())));
        boolean repaint=focus||!visible.equals(nextPage)||(!grid&&(timeline==null||from!=shownFrom));
        shownFrom=from;
        visible=nextPage;if(selected==null||!visible.contains(selected))selected=visible.isEmpty()?null:visible.get(0);loading=!visible.isEmpty();
        if(repaint){
            programmes=Collections.emptyMap();pageLogos.clear();
            if(pageOnly&&timeline!=null&&timeline.hasFocus()&&!visible.isEmpty()){
                // The remote can deliver repeats and key-up before the next layout.
                // Keep the focused grid attached and only replace the rows and their logos.
                for(Iterator<Logo> it=logoViews.iterator();it.hasNext();){
                    Logo old=it.next();
                    if(old.getParent()==timeline){old.clear();it.remove();}
                }
                timeline.removeAllViews();
                timeline.favorites(stars());
                timeline.data(visible,programmes,from,selected,true);
                addTimelineLogos();
            }else drawPage(focus);
        }
        if(visible.isEmpty()||readingCatalog)return;
        int token=generation;CancellationSignal signal=cancellation;List<LiveTvData.Channel> query=new ArrayList<>(visible),catalog=new ArrayList<>(all);long window=from;VelaAutoTune.GuideRead switches=new VelaAutoTune.GuideRead(getContext(),"antenna");
        job=worker.submit(()->{
            Map<String,List<LiveTvData.Programme>> values;try{values=source.programmes(query,window,window+TvTimelineView.SECONDS,signal);}catch(Exception unavailable){values=Collections.emptyMap();}Map<String,List<LiveTvData.Programme>> result=values;
            // Programmes are usable immediately; a slow logo download never holds up the guide.
            main.post(()->{if(closed||token!=generation)return;switches.apply("antenna",result,catalog);loading=false;programmes=result;
            updates.check(source,all,()->{if(!closed){logos.clear();epgChanged.run();}});
            if(grid){
                long now=System.currentTimeMillis()/1000;
                refreshGrid(now);
                if(selected!=null)updateDetail(selected,current(programmes,selected,now));
            }else if(timeline!=null){
                // data() already reports the live or manually selected slot through
                // Actions.selected. Restoring the request time would undo a rollover.
                timeline.data(visible,programmes,window,selected,false);
            }
            status.setText(t("Antenna","Antena")+" · "+filtered.size()+" "+t("channels","canales"));});
            for(LiveTvData.Channel c:query){if(signal.isCanceled()||Thread.currentThread().isInterrupted())return;android.graphics.Bitmap b=logos.read(c);if(b!=null)main.post(()->{if(closed||token!=generation)return;pageLogos.put(c.id,b);for(Logo v:logoViews)if(c.id.equals(v.getTag()))v.bitmap(b);});}
        });
    }
    private void clearViews(){gridLabels.clear();if(guideBackdrop!=null)guideBackdrop.release();organizerUnderlay.clear();if(organizer!=null){organizer.close();organizer=null;}for(Logo v:logoViews)v.clear();logoViews.clear();detailLogo=null;guideHeader=null;drawer=null;toolbar=null;optionsAction=null;title=timing=remaining=null;progress=null;timeline=null;modal=null;categoryViews.clear();}
    private static TextView tool(Context c,String label,Runnable action){
        TextView v=LiteTvUi.button(c,label,action);
        VelaPlayerUi.control(v,false,true);v.setTextColor(VelaTheme.WHITE);VelaPlayerUi.legible(v);
        v.setOnFocusChangeListener((view,focus)->{
            VelaPlayerUi.control(v,false,true);
            if(focus)v.setShadowLayer(0,0,0,0);else{v.setTextColor(VelaTheme.WHITE);VelaPlayerUi.legible(v);}
        });
        return v;
    }
    private static TextView button(Context c,String label,Runnable action){
        TextView v=LiteTvUi.button(c,label,action);
        VelaPlayerUi.control(v,false,false);
        v.setOnFocusChangeListener((view,focus)->VelaPlayerUi.control(v,false,false));
        return v;
    }
    private void drawPage(boolean focus){boolean mayFocus=host.ownsFocus();
        int toolbarFocus=-1;
        if(toolbar!=null)for(int i=0;i<toolbar.length;i++)if(toolbar[i].hasFocus())toolbarFocus=i;
        boolean restoreToolbar=toolbarFocus>=0;
        boolean hadTimeline=timeline!=null&&timeline.hasFocus();boolean hadCard=body.findFocus()!=null&&body.findFocus().getTag() instanceof String;String focusCategory="";for(int i=0;i<categoryViews.size();i++)if(categoryViews.get(i)!=null&&categoryViews.get(i).hasFocus())focusCategory=""+i;setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);clearViews();body.removeAllViews();Context c=getContext();int cue=VelaTheme.cue(VelaReading.accent(c));status=text(c,t("Antenna","Antena")+" · "+filtered.size()+" "+t("channels","canales"),21,VelaTheme.SECONDARY);if(grid)put(body,status,82,18,258,46);
        else{
            drawer=new VelaGuideHeader.Categories(c);
            put(body,drawer,58,462-LiteHomeActivity.CONTENT_TOP,VelaGuideHeader.Categories.WIDTH,VelaGuideHeader.Categories.HEIGHT);
            put(drawer,status,28,8,368,42);
        }
        TextView manage=tool(c,t("Organize","Organizar"),this::organize);
        TextView discover=tool(c,L10n.text("What to watch"),()->{if(c instanceof VelaHub.Owner)((VelaHub.Owner)c).tools(8);});
        TextView options=tool(c,L10n.text("Options"),this::moreOptions);optionsAction=options;
        TextView[] tools={manage,discover,options};toolbar=tools;
        VelaGuideHeader.action(manage,VelaTheme.Mark.ORGANIZE,0);
        VelaGuideHeader.action(discover,VelaTheme.Mark.PLAY,1);
        VelaGuideHeader.action(options,VelaTheme.Mark.TUNE,2);
        int x=350;
        for(int i=0;i<tools.length;i++){
            TextView control=tools[i];int width=i==1?232:194;
            control.setId(View.generateViewId());
            control.setSingleLine();control.setHorizontallyScrolling(false);
            control.setAutoSizeTextTypeUniformWithConfiguration(16,21,1,android.util.TypedValue.COMPLEX_UNIT_PX);
            put(body,control,x,grid?18:8,width,46);x+=width;
            if(i>0){control.setNextFocusLeftId(tools[i-1].getId());tools[i-1].setNextFocusRightId(control.getId());}
        }
        if(!grid)VelaGuideHeader.toolbar(112,LiteHomeActivity.CONTENT_TOP,manage,discover,options,true);
        for(View control:tools)control.setOnKeyListener((v,k,e)->{
            if(!grid&&k==KeyEvent.KEYCODE_DPAD_DOWN){
                if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)focusCategory();
                return true;
            }
            if(k!=KeyEvent.KEYCODE_DPAD_UP)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN)return host.header(v);
            return true;
        });
        if(grid){
            TextView heading=text(c,t("CATEGORIES","CATEGORÍAS"),19,cue);
            heading.setLetterSpacing(.075f);heading.setTypeface(Ui.semibold);put(body,heading,82,92,264,40);
        }
        ScrollView categories=new ScrollView(c);
        categories.setVerticalScrollBarEnabled(false);
        categories.setClipChildren(true);
        LinearLayout list=new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);categories.addView(list);
        if(grid)put(body,categories,70,140,286,596);
        else put(drawer,categories,12,56,398,VelaGuideHeader.Categories.LIST);
        String[] labels={t("All channels","Todos los canales"),"★ "+t("Favourites","Favoritos"),t("Television","Televisión"),t("Radio","Radio"),t("HD channels","Canales HD"),t("Recent","Recientes")};
        for(int i=0;i<labels.length;i++){final int index=i;if(i!=0&&new TvPersonalization(c,"antenna").groupHidden(""+i)){categoryViews.add(null);continue;}TextView row=button(c,labels[i],()->chooseCategory(index));row.setId(View.generateViewId());row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(18,0,12,0);row.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,22);TvTimelineView.category(row,false,index==category);row.setOnFocusChangeListener((v,f)->{
                if(drawer!=null)drawer.reveal(f);
                TvTimelineView.category(row,f,index==category);
            });row.setOnKeyListener((v,k,e)->{if(e.getAction()!=0)return false;if(k==KeyEvent.KEYCODE_DPAD_LEFT){host.navigation();return true;}if(k==KeyEvent.KEYCODE_DPAD_RIGHT){chooseCategory(index);return true;}
                return !grid&&k==KeyEvent.KEYCODE_DPAD_DOWN&&list.getChildAt(list.getChildCount()-1)==v;
            });LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,grid?66:VelaGuideHeader.Categories.LIST/VelaReading.rows(c));lp.bottomMargin=grid?12:0;list.addView(row,lp);categoryViews.add(row);}
        String instructions=grid?"↑ ↓ ← → "+t("Channels","Canales")+"\nOK · "+t("Watch","Ver")+"   ·   "+t("Hold OK","Mantener OK")+" ★":
                t("↑ ↓ Categories\n→ Channels · OK Choose","↑ ↓ Categorías\n→ Canales · OK Elegir");
        TextView help=text(c,instructions,18,VelaTheme.SECONDARY);
        help.setSingleLine(false);help.setMaxLines(2);help.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(grid)put(body,help,82,770,306,64);
        else{
            put(drawer,help,28,522,368,60);
            categoryViews.get(0).setNextFocusUpId(manage.getId());
        }
        if(visible.isEmpty()){put(body,text(c,readingCatalog?t("Reading tuned channels…","Leyendo canales sintonizados…"):all.isEmpty()?t("No tuned channels","No hay canales sintonizados"):t("No channels in this category","No hay canales en esta categoría"),30,VelaTheme.SECONDARY),418,200,1300,70);setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);if(mayFocus){if(restoreToolbar)tools[toolbarFocus].requestFocus();else focusCategory();}return;}
        if(grid)drawGrid();else{
            timeline=new TvTimelineView(c,new TvTimelineView.Actions(){public void selected(LiveTvData.Channel ch,LiveTvData.Programme p){selected=ch;cursor=timeline.cursorTime();following=timeline.followsNow();updateDetail(ch,p);}public void activate(LiveTvData.Channel ch,LiveTvData.Programme p){activateChannel(ch,p);}public void options(LiveTvData.Channel ch){channelOptions(ch);}public void correction(LiveTvData.Channel ch){if(getContext() instanceof VelaHub.Owner)((VelaHub.Owner)getContext()).toolsGuide(ch.name);}public boolean categories(){return focusCategory();}public boolean channels(int direction){return page(direction);}public void time(int direction,long target){long now=System.currentTimeMillis()/1000;long next=TvTimelineView.windowFor(from,direction,target);if(next<TvTimelineView.present(now))next=TvTimelineView.present(now);if(next>now+86400)return;from=next;cursor=target;following=false;loadPage(true);}});timeline.favorites(stars());timeline.rowHeight(TvTimelineView.GUIDE_ROWS_HEIGHT/VelaReading.rows(getContext()));timeline.setNextFocusDownId(timeline.getId());timeline.setNextFocusLeftId(categoryViews.get(category).getId());timeline.setNextFocusUpId(manage.getId());put(body,timeline,70,TIMELINE_TOP,1658,TvTimelineView.HEADER+TvTimelineView.GUIDE_ROWS_HEIGHT);long requested=cursor;boolean live=following;timeline.data(visible,programmes,from,selected,loading);if(live)timeline.followNow(requested);else timeline.cursor(requested);
            timeline.categoryLabel(labels[category]);
            drawer.bringToFront();
            addTimelineLogos();
        }
        if(grid){View rule=new View(c);rule.setBackgroundColor(0x29FFFFFF);put(body,rule,396,805,1332,1);}
        timing=text(c,"",22,VelaTheme.WHITE);timing.setTypeface(Ui.semibold);timing.setSingleLine(true);timing.setHorizontallyScrolling(false);timing.setEllipsize(android.text.TextUtils.TruncateAt.END);timing.setAutoSizeTextTypeUniformWithConfiguration(17,22,1,android.util.TypedValue.COMPLEX_UNIT_PX);put(body,timing,grid?508:138,grid?812:76,750,35);
        title=text(c,"",grid?34:48,VelaTheme.WHITE);title.setTypeface(Ui.displaySemibold);title.setLetterSpacing(-.022f);if(!grid)TvTimelineView.programmeTitle(title);else title.setAutoSizeTextTypeUniformWithConfiguration(21,34,1,android.util.TypedValue.COMPLEX_UNIT_PX);put(body,title,grid?508:82,grid?844:112,grid?755:860,grid?43:64);
        remaining=text(c,"",21,cue);put(body,remaining,grid?508:82,grid?897:179,grid?755:860,30);
        if(grid){progress=new Progress(c);put(body,progress,508,930,748,5);}
        nextWhen=text(c,"",grid?20:22,VelaTheme.SECONDARY);put(body,nextWhen,grid?1316:82,grid?815:230,grid?409:224,grid?32:36);
        nextTitle=text(c,"",grid?24:28,VelaTheme.WHITE);put(body,nextTitle,grid?1316:315,grid?844:227,grid?410:580,grid?38:42);
        if(!grid){
            guideHeader=new VelaGuideHeader(82,TIMELINE_TOP,timing,title,remaining,nextWhen,nextTitle,guideBackdrop);
            timeline.summary(guideHeader);
        }
        if(grid){
            TextView before=button(c,"‹",()->page(-1));
            TextView pageNumber=button(c,(page+1)+" / "+Math.max(1,(filtered.size()+11)/12),this::showPresent);
            TextView after=button(c,"›",()->page(1));
            put(body,before,1398,894,58,44);put(body,pageNumber,1468,894,176,44);put(body,after,1656,894,72,44);
        }
        updateDetail(selected,timeline==null?current(programmes,selected,System.currentTimeMillis()/1000):timeline.programme());
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if(mayFocus){
            if(restoreToolbar)tools[toolbarFocus].requestFocus();
            else if(!grid&&focusFirstProgramme)focusGuide();
            else if(!focusCategory.isEmpty()&&categoryViews.get(Integer.parseInt(focusCategory))!=null)
                categoryViews.get(Integer.parseInt(focusCategory)).requestFocus();
            else if(hadTimeline||hadCard||focus)focusGuide();
        }
        focusFirstProgramme=false;
    }
    private void addTimelineLogos(){
        for(int i=0;i<visible.size();i++){
            LiveTvData.Channel ch=visible.get(i);
            Logo logo=new Logo(getContext(),ch);
            logo.setTag(ch.id);logo.bitmap(pageLogos.get(ch.id));
            put(timeline,logo,10,timeline.logoY(i),60,60);logoViews.add(logo);
        }
    }
    // Keep the twelve visible cards attached across EPG and clock updates. Replacing
    // the focused view interrupts ongoing remote presses and loses pager focus.
    private final List<GridLabels> gridLabels=new ArrayList<>();
    private static final class GridLabels {
        final LiveTvData.Channel channel;
        final TextView programme,left;
        final Progress bar;
        GridLabels(LiveTvData.Channel channel,TextView programme,TextView left,Progress bar){
            this.channel=channel;this.programme=programme;this.left=left;this.bar=bar;
        }
        void bind(LiveTvData.Programme p,long now){
            String name=p==null?t("No programme information","Sin programación"):p.title;
            String time=p==null?"":LiveTvActivity.remainingText(p.remainingMinutes(now));
            if(!name.contentEquals(programme.getText()))programme.setText(name);
            if(!time.contentEquals(left.getText()))left.setText(time);
            bar.setVisibility(p==null?INVISIBLE:VISIBLE);
            if(p!=null)bar.value(p.progress(now));
        }
    }
    private void refreshGrid(long now){
        for(GridLabels labels:gridLabels)labels.bind(current(programmes,labels.channel,now),now);
    }
    private void drawGrid(){
        Context c=getContext();
        int accent=VelaReading.accent(c),cue=VelaTheme.cue(accent);
        long now=System.currentTimeMillis()/1000;
        for(int i=0;i<visible.size();i++){
            LiveTvData.Channel ch=visible.get(i);
            final int index=i;
            FrameLayout card=new FrameLayout(c);
            card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);
            android.graphics.drawable.GradientDrawable surface=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFF2C2C2E,0xFF1B1B1D});
            surface.setCornerRadius(24);card.setBackground(surface);
            Logo logo=new Logo(c,ch);logo.bitmap(pageLogos.get(ch.id));logo.setTag(ch.id);
            put(card,logo,87,14,144,82);logoViews.add(logo);
            TextView name=text(c,(favourites.has(ch,all)?"★ ":"")+ch.name,23,VelaTheme.WHITE);
            name.setGravity(Gravity.CENTER);name.setTypeface(Ui.semibold);put(card,name,14,101,290,34);
            TextView programme=text(c,"",20,VelaTheme.SECONDARY);
            programme.setGravity(Gravity.CENTER);put(card,programme,14,139,290,29);
            TextView left=text(c,"",19,cue);
            left.setGravity(Gravity.CENTER);put(card,left,14,173,290,26);
            Progress bar=new Progress(c);
            GridLabels labels=new GridLabels(ch,programme,left,bar);
            gridLabels.add(labels);
            labels.bind(current(programmes,ch,now),now);
            put(card,bar,24,207,270,5);
            put(body,card,396+i%4*338,90+i/4*238,318,226);card.setTag(ch.id);
            card.setOnFocusChangeListener((v,f)->{
                card.setForeground(f?VelaTheme.artworkFocus(accent,24):null);
                name.setTextColor(f?cue:VelaTheme.WHITE);
                if(f){selected=ch;updateDetail(ch,current(programmes,ch,System.currentTimeMillis()/1000));}
            });
            card.setOnClickListener(v->host.play(ch,all));card.setOnLongClickListener(v->{channelOptions(ch);return true;});
            TvRemotePress press=new TvRemotePress(card,card::performClick,card::performLongClick);
            card.setOnKeyListener((v,k,e)->{
                if(press.key(e))return true;
                int direction=TvTimelineView.pageDirection(k);
                if(direction!=0){
                    if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)page(direction);
                    return true;
                }
                if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;
                // Continue across pages like Full, keeping Left from the first channel for categories.
                if(k==KeyEvent.KEYCODE_DPAD_RIGHT&&index==visible.size()-1){page(1);return true;}
                if(k==KeyEvent.KEYCODE_DPAD_LEFT&&index==0&&page>0)return page(-1);
                if(k==KeyEvent.KEYCODE_DPAD_LEFT&&index%4==0){categoryViews.get(category).requestFocus();return true;}
                if(k==KeyEvent.KEYCODE_DPAD_DOWN&&index+4>=visible.size())return page(1);
                if(k==KeyEvent.KEYCODE_DPAD_UP&&index<4)return page(-1);
                return false;
            });
        }
    }
    private void updateDetail(LiveTvData.Channel ch,LiveTvData.Programme p){
        if(title==null||ch==null)return;
        if(guideBackdrop!=null)guideBackdrop.show(p==null||modal!=null?"":p.image);
        long now=System.currentTimeMillis()/1000;
        boolean future=p!=null&&p.start>now;
        boolean planned=future&&VelaAutoTune.scheduled(getContext(),"antenna",LiteChannelPersonal.key(ch,all),p);
        if(guideHeader!=null){
            guideHeader.show(timeline,ch.name,p,now,planned);
        }else{
            title.setText(p==null?ch.name:p.title);
            timing.setText(ch.name+(p==null?"":" · "+time(p.start)+"–"+time(p.end)));
            remaining.setText(p==null?t("No programme information","Sin programación"):p.current(now)?
                    t("On now","En emisión")+" · "+LiveTvActivity.remainingText(p.remainingMinutes(now)):
                    future?TvTimelineView.startsIn(p.start-now)+(planned?" · "+L10n.text("Automatic switch"):""):t("Programme ended","Emisión finalizada"));
            nextWhen.setText(future?"OK  ·  "+L10n.text("Programme details"):"");
            nextTitle.setText(future?L10n.text(planned?"Cancel switch":"Switch when it starts"):"");
            progress.setVisibility(p!=null&&p.current(now)?VISIBLE:INVISIBLE);
        }
        if(grid)progress.value(p==null?0:p.progress(now));
        if(detailLogo!=null&&ch.id.equals(detailLogo.getTag()))return;
        if(detailLogo!=null){body.removeView(detailLogo);logoViews.remove(detailLogo);detailLogo.clear();}
        detailLogo=new Logo(getContext(),ch);detailLogo.setTag(ch.id);detailLogo.bitmap(pageLogos.get(ch.id));
        put(body,detailLogo,grid?406:82,grid?829:73,grid?82:42,grid?82:42);
        if(guideHeader!=null)guideHeader.logo(detailLogo);
        logoViews.add(detailLogo);
    }
    void focusContent(){if(closed)return;if(organizer!=null){organizer.requestFocus();return;}if(modal!=null){modal.requestFocus();return;}if(timeline!=null&&timeline.requestFocus())return;if(focusCategory())return;for(int i=0;i<body.getChildCount();i++){View view=body.getChildAt(i);if(view.isShown()&&view.isFocusable()&&view.requestFocus())return;}}
    private void chooseCategory(int index){
        if(index==category){if(!visible.isEmpty())focusGuide();return;}
        category=index;page=0;selected=null;
        if(readingCatalog&&all.isEmpty()){drawPage(false);return;}
        filter(false);
        if(!visible.isEmpty())focusGuide();
    }
    private boolean focusCategory(){
        View target=category<categoryViews.size()?categoryViews.get(category):null;
        if(target!=null&&target.requestFocus())return true;
        for(View view:categoryViews)if(view!=null&&view.requestFocus())return true;
        return false;
    }
    private void focusGuide(){if(timeline!=null)timeline.requestFocus();else for(int i=0;i<body.getChildCount();i++){View v=body.getChildAt(i);if(selected!=null&&selected.id.equals(v.getTag())){v.requestFocus();return;}}}
    private boolean page(int direction){int count=grid?12:VelaReading.rows(getContext()),target=page+direction;if(target<0||target*count>=filtered.size())return false;page=target;selected=filtered.get(direction>0?page*count:Math.min((page+1)*count,filtered.size())-1);loadPage(true,true);return true;}
    private void showPresent(){cursor=System.currentTimeMillis()/1000;from=TvTimelineView.present(cursor);following=true;loadPage(true);}
    private Set<String> stars(){Set<String> ids=new HashSet<>();for(LiveTvData.Channel ch:visible)if(favourites.has(ch,all))ids.add(ch.id);return ids;}
    private void channelOptions(LiveTvData.Channel ch){LiveTvData.Programme p=timeline==null?current(programmes,ch,System.currentTimeMillis()/1000):timeline.programme();if(getContext() instanceof VelaHub.Owner)((VelaHub.Owner)getContext()).channelOptions(ch.name,()->toggle(ch),p==null?null:new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,LiteToolsData.ANTENNA,ch.identity));else toggle(ch);}
    private void toggle(LiveTvData.Channel ch){int old=filtered.indexOf(ch);favourites.toggle(ch,all);Toast.makeText(getContext(),favourites.has(ch,all)?t("Added to favourites","Añadido a favoritos"):t("Removed from favourites","Quitado de favoritos"),Toast.LENGTH_SHORT).show();if(category==1){List<LiveTvData.Channel> remaining=new ArrayList<>();for(LiveTvData.Channel c:all)if(favourites.has(c,all))remaining.add(c);if(!remaining.contains(selected))selected=remaining.isEmpty()?null:remaining.get(Math.max(0,Math.min(old,remaining.size()-1)));filter(true);}else if(timeline!=null)timeline.favorites(stars());else drawPage(false);}
    private VelaProgrammeArt programmeArt;
    private void activateChannel(LiveTvData.Channel ch,LiveTvData.Programme p){long now=System.currentTimeMillis()/1000;if(p==null||p.current(now)){host.play(ch,all);return;}closeModal();VelaContentDetails card=new VelaContentDetails(getContext(),p.title,ch.name+" · "+time(p.start)+"–"+time(p.end)+" · "+(p.end<=now?L10n.text("Ended"):L10n.text("Upcoming")),p.description,-1);String artwork=VelaProgrammeArt.url(p.image.isEmpty()?ch.logo:p.image);card.broadcast(!artwork.isEmpty());if(p.image.isEmpty())card.image.setPadding(34,24,34,24);modal=new FrameLayout(getContext());modal.setBackground(VelaContentDetails.programmeScrim());put(body,modal,0,0,1790,940);put(modal,card,200,120,1390,660);if(!artwork.isEmpty()){programmeArt=new VelaProgrammeArt(getContext(),modal);programmeArt.bind(card.image,artwork);}VelaAutoTune.action(card,getContext(),"antenna",LiteChannelPersonal.key(ch,all),ch.name,p);TextView watch=card.action(L10n.text("Watch live"),"",()->host.play(ch,all));card.action(VelaShows.follows(getContext(),p.title)?L10n.text("✓ Stop following"):L10n.text("+ Follow programme"),"",()->{VelaShows.toggle(getContext(),p.title);VelaShows.remember(getContext(),Arrays.asList(new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,LiteToolsData.ANTENNA,ch.identity)));activateChannel(ch,p);});VelaShows.Airing airing=new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,LiteToolsData.ANTENNA,ch.identity);card.action(VelaWatchlist.contains(getContext(),VelaWatchlist.airingId(airing))?L10n.text("Remove from Watch later"):L10n.text("Save for later"),"",()->{try{VelaWatchlist.toggle(getContext(),VelaWatchlist.airing(airing));activateChannel(ch,p);}catch(Exception error){Toast.makeText(getContext(),L10n.text("Could not save this item."),0).show();}});card.action(L10n.text("Back to guide"),"",this::closeModal);if(p.start>System.currentTimeMillis()/1000)card.actions.getChildAt(0).requestFocus();else watch.requestFocus();}
    private View optionsAction;
    void trimMemory(){
        logos.cache.evictAll();
        if(guideBackdrop!=null)guideBackdrop.trimMemory();
        if(programmeArt!=null)programmeArt.trimMemory();
    }
    private void moreOptions(){
        if(modal!=null||closed)return;
        Context c=getContext();
        VelaGuideHeader.Menu menu=new VelaGuideHeader.Menu(c,L10n.text("Antenna settings"),-1);
        modal=menu;
        put(body,modal,0,0,1790,940);
        menu.item(0,L10n.text("Refresh guide"),VelaTheme.Mark.REFRESH,()->{closeModal();source.invalidateGuide();reload(true);});
        menu.item(1,L10n.text("Open system TV app"),VelaTheme.Mark.TELEVISION,()->{closeModal();host.nativeTv();});
        menu.item(2,L10n.text("Back"),VelaTheme.Mark.BACK,this::closeModal);
        menu.focusChoice();
    }
    private void organize(){
        if(loading||closed||modal!=null||organizer!=null)return;TvPersonalization personal=new TvPersonalization(getContext(),"antenna");LiveTvData.Channel current=selected;List<LiveTvData.Channel> catalogue=all;
        if(guideBackdrop!=null)guideBackdrop.show("");
        for(int i=0;i<body.getChildCount();i++){View view=body.getChildAt(i);organizerUnderlay.put(view,view.getVisibility());view.setVisibility(INVISIBLE);}modal=new FrameLayout(getContext());put(body,modal,0,0,1790,940);organizer=new TvChannelOrganizer(getContext(),new TvChannelOrganizer.Provider(){
            public List<TvPersonalization.Item> items(int tab){if(tab==1)return personal.hidden();List<TvPersonalization.Item> out=new ArrayList<>();if(tab==2){String[] labels={t("All channels","Todos los canales"),t("Favourites","Favoritos"),t("Television","Televisión"),t("Radio","Radio"),t("HD channels","Canales HD"),t("Recent","Recientes")};for(int i=1;i<labels.length;i++)out.add(new TvPersonalization.Item(""+i,labels[i],personal.groupHidden(""+i)));}else{List<LiveTvData.Channel> values=tab==3?LiteChannelPersonal.recent(getContext(),catalogue):LiteChannelPersonal.visible(getContext(),catalogue);for(LiveTvData.Channel c:values)if(tab==3||favourites.has(c,catalogue))out.add(new TvPersonalization.Item(LiteChannelPersonal.key(c,catalogue),c.name));if(tab==0)personal.sort(out);}return out;}
            public void activate(int tab,String key){if(tab==1){if(key.equals("@selected")){if(current!=null&&!personal.hide(LiteChannelPersonal.key(current,catalogue),current.name,true))throw new IllegalStateException();}else personal.hide(key,"",false);}else if(tab==2){if(!personal.hideGroup(key,key,!personal.groupHidden(key)))throw new IllegalStateException();}else if(tab==3)for(LiveTvData.Channel c:LiteChannelPersonal.recent(getContext(),catalogue))if(LiteChannelPersonal.key(c,catalogue).equals(key)){main.post(()->{closeModal();host.play(c,catalogue);});break;}}
            public String selectedLabel(){return current==null?"":current.name;}public void order(List<String> keys){personal.order(keys);}public void clearRecent(){personal.clearRecent();}public void close(){closeModal();filter(false);}
        });put(modal,organizer,0,0,1790,940);
    }
    boolean remote(KeyEvent e){
        if(e.getAction()==KeyEvent.ACTION_DOWN)focusFirstProgramme=false;
        if(e.getKeyCode()==KeyEvent.KEYCODE_MENU){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)organize();return true;}return false;}
    private void closeModal(){if(programmeArt!=null){programmeArt.close();programmeArt=null;}if(organizer!=null){organizer.close();organizer=null;for(Map.Entry<View,Integer> entry:organizerUnderlay.entrySet())if(entry.getKey().getParent()==body)entry.getKey().setVisibility(entry.getValue());organizerUnderlay.clear();}if(modal==null)return;
        boolean options=modal instanceof VelaGuideHeader.Menu;
        body.removeView(modal);modal=null;
        if(selected!=null)updateDetail(selected,timeline==null?current(programmes,selected,System.currentTimeMillis()/1000):timeline.programme());
        if(!options||optionsAction==null||!optionsAction.requestFocus())focusGuide();
    }
    boolean back(){if(organizer!=null)return organizer.back();if(modal!=null){closeModal();return true;}
        if(drawer!=null&&drawer.hasFocus()&&timeline!=null)return timeline.requestFocus();
        return timeline!=null&&timeline.backToLive(this::showPresent);}
    public void close(){if(closed)return;if(programmeArt!=null){programmeArt.close();programmeArt=null;}VelaWorkspace.prefs(getContext(),"lite_tv").edit().putInt("category",category).apply();if(selected!=null)VelaWorkspace.prefs(getContext(),"lite_tv").edit().putString("selected",selected.identity).putString("selected_alias",selected.alias).apply();closed=true;updates.close();cancel();main.removeCallbacksAndMessages(null);if(observing){getContext().getContentResolver().unregisterContentObserver(channelObserver);getContext().getContentResolver().unregisterContentObserver(programmeObserver);observing=false;}worker.shutdownNow();clearViews();
        if(guideBackdrop!=null&&guideBackdrop.getParent() instanceof FrameLayout)((FrameLayout)guideBackdrop.getParent()).removeView(guideBackdrop);
        logos.close();pageLogos.clear();programmes=Collections.emptyMap();all=filtered=visible=Collections.emptyList();body.removeAllViews();}
}
