package tv.vela.launcher;

import android.content.*;
import android.graphics.Typeface;
import android.media.*;
import android.media.tv.*;
import android.net.Uri;
import android.os.*;
import android.util.TypedValue;
import androidx.media3.common.text.Cue;
import android.view.*;
import android.widget.*;
import java.util.*;

/** One hardware-backed player, explicitly started by the viewer and released on every pause. */
final class LiveTvPlayer extends FrameLayout implements SurfaceHolder.Callback {
    interface Actions {void back();void zap(int direction);void channels(int page);void choose(LiveTvData.Channel channel);default void reselect(LiveTvData.Channel channel){}default void multiviewSingle(LiveTvData.Channel channel){choose(channel);}default void previous(){}default void started(LiveTvData.Channel channel){}default void favorite(LiveTvData.Channel channel){}default void channels(int page,boolean favorites){channels(page);}}
    private final android.app.Activity activity;private final String channelSource;private final Actions actions;
    final SurfaceView video;private final FrameLayout stage,intro,quickDrawer;private final VelaPlayerUi.Information panel;
    private final VelaPlayerUi.Signal liveBadge;private final VelaPlayerUi.Notice message;
    private TextView quickGroup,quickPrevious,quickNext,quickClose,quickHeading,quickLast,quickHint;
    private VelaPlayerUi.PickerCaption quickStatus;
    private VelaPlayerUi.PickerRows pickerRows;
    private String pickerGroup="",pickerCount="";
    private VelaMultiview multiview;
    private boolean pickingMultiview;
    private String failedMultiviewInput="";
    private final LiveTvLogos.LogoView channelLogo;
    private ListView quickList;private BaseAdapter quickAdapter;private int pickerGeneration;
    private TextView quickAll,quickFavorites,quickRecent;private final TvRemotePress selectPress;private TvRemotePress pickerPress;
    private Set<String> favoriteIds=Collections.emptySet();boolean pickerFavorites,pickerRecent;private boolean historyNotified;
    private LiveTvLogos artwork;private boolean pickerLoading;private int pickerDirection,requestedPickerPage,failedPickerPage=-1;
    List<LiveTvData.Channel> pickerChannels=Collections.emptyList();Map<String,LiveTvData.Guide> pickerGuide=Collections.emptyMap();int pickerPage,pickerTotal;
    private final Runnable hideIntro=this::concealIntro;
    TvView tuner;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<Placement> placements=new ArrayList<>();
    private float uiScale=1;private int controlsWidth,controlsHeight;
    private static final class Placement {
        final View view;final int y,h;int x,w;final float textSize;
        Placement(View v,int left,int top,int width,int height){view=v;x=left;y=top;w=width;h=height;textSize=v instanceof TextView?((TextView)v).getTextSize():0;}
    }
    MediaPlayer player;VelaDvrPlayer dvr;
    private AudioFocusRequest audioFocus;private final AudioManager audio;
    LiveTvData.Channel selected;
    private VelaPlaybackPanel.ChannelChoices choices;
    boolean active,rendered,prepared;
    private VelaHlsBuffer buffer;private String directOnlySignal="";private String replayUrl="";private LiveTvData.Programme replayProgramme;
    private final VelaSleepTimer sleep;
    private boolean media3Attempt;private String frameworkSignal="";private boolean paused;private VelaPlaybackTray controls;private int controlsKey=-1;private TextView captions;private VelaBitmapCaptions graphicCaptions;private int timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;private long timeShiftStart,timeShiftCurrent;
    private TvSignalFallback signals;
    private TvSignalFallback.Signal signal;
    private final TvSignalFallback.Progress progress=new TvSignalFallback.Progress();
    private final TvSignalFallback.Picture picture=new TvSignalFallback.Picture();
    private int interruptions,signalChanges,displayCap;
    private boolean zapping;
    private long channelPressAt;
    private final Runnable finishZap=this::startSignal;
    private int generation;
    private VelaPlaybackRecovery recovery=new VelaPlaybackRecovery();
    private VelaPlaybackPolicy.Buffer limits;
    private int forcedEngine,currentEngine;private boolean systemBuffering;private Runnable remember;
    private VelaPlaybackRecovery.Failure lastFailure=VelaPlaybackRecovery.Failure.UNKNOWN;
    private final Runnable hide=this::hideControls;
    private boolean tunerRetried,tunerBlocked,weakSignal;
    private final Runnable stableTuner=()->{
        if(active&&rendered&&tuner!=null&&!tunerBlocked&&!weakSignal)tunerRetried=false;
    };
    private final VelaPlayerUi.ReceptionNotice reception=new VelaPlayerUi.ReceptionNotice(main,this::signalWarning);
    private void signalWarning(){
        if(!active||rendered||tunerBlocked||tuner==null)return;
        main.removeCallbacks(hide);
        message.setVisibility(VISIBLE);
        message.setText(weakSignal?Ui.tr("Sem sinal de antena. Confira o cabo.","No antenna signal. Check the cable.","Sin señal de antena. Comprueba el cable."):Ui.tr("Sintonizando…","Tuning…","Sintonizando…"));
        showControls();
    }
    private void tunerReady(){
        boolean brief=reception.cancel();
        weakSignal=false;rendered=true;prepared=true;
        main.removeCallbacks(timeout);
        if(tunerBlocked)return;
        if(tunerRetried){main.removeCallbacks(stableTuner);main.postDelayed(stableTuner,60_000);}
        notifyStarted();message.setVisibility(GONE);
        if(brief){if(panel.getVisibility()==VISIBLE)delayHide();}
        else pictureReady();
    }
    private final Runnable timeout=()->{
        if(selected!=null&&selected.antenna()){tunerLost();return;}
        // After a full startup timeout, prefer an untried signal over a second long wait.
        failed(canSwitch()?VelaPlaybackRecovery.Failure.START_TIMEOUT:VelaPlaybackRecovery.Failure.NETWORK);
    };
    private final Runnable retry=this::startSignal;
    private VelaNetworkReturn offline;
    private boolean waitForLink(){
        if(signal==null||!replayUrl.isEmpty()||!recovery.canWaitForLink(lastFailure))return false;
        String host=Uri.parse(signal.url).getHost();
        if("127.0.0.1".equals(host)||"localhost".equalsIgnoreCase(host)||"[::1]".equals(host))return false;
        android.net.ConnectivityManager manager=activity.getSystemService(android.net.ConnectivityManager.class);
        if(manager==null)return false;
        final long since=SystemClock.elapsedRealtime();
        final int attempt=generation;
        VelaNetworkReturn wait=new VelaNetworkReturn(VelaNetworkReturn.system(manager),main,()->{
            if(!active||generation!=attempt)return;
            offline=null;
            recovery.linkReturned(SystemClock.elapsedRealtime()-since);
            startSignal();
        },()->{
            if(!active||generation!=attempt)return;
            offline=null;
            unavailable();
        });
        if(!wait.start())return false;
        offline=wait;
        intro.setVisibility(GONE);
        message.setVisibility(VISIBLE);
        message.setText(L10n.text("Waiting for the network… Press OK to retry."));
        showControls();
        return true;
    }
    private final Runnable watch=new Runnable(){public void run(){
        if(!active||(player==null&&dvr==null)||!rendered)return;
        long now=SystemClock.elapsedRealtime();
        long limit=limits==null?TvSignalFallback.STALL_TIMEOUT_MS:limits.stallMs;
        try{
            long frames=dvr==null?systemFrames():dvr.frameCount();
            long clock=position();
            long token=frames>0?frames:(dvr!=null||clock>0?clock:Long.MIN_VALUE);
            if(!selected.radio&&replayUrl.isEmpty()&&buffer==null){
                boolean playing=!paused&&(dvr!=null?dvr.playing():!systemBuffering&&player.isPlaying());
                if(picture.frozen(now,frames,clock,playing)){
                    failed(canSwitch()?VelaPlaybackRecovery.Failure.STALLED:VelaPlaybackRecovery.Failure.DECODER);
                    return;
                }
            }
            if(token==Long.MIN_VALUE&&!systemBuffering)progress.reset(now,token);
            else if(progress.stalled(now,token,paused,limit)){
                failed(VelaPlaybackRecovery.Failure.STALLED);return;
            }
            if(dvr!=null){
                dvr.reclaim(now,false);
                if(replayUrl.isEmpty())dvr.liveWindow.sample(now,token,!paused&&dvr.playing());
            }
            if(recovery.progress(currentEngine,now,token,paused)&&signals!=null&&replayUrl.isEmpty())
                signals.renew(signal);
        }catch(IllegalStateException unavailable){failed(VelaPlaybackRecovery.Failure.DECODER);return;}
        main.postDelayed(this,progress.nextCheck(now,limit));
    }};
    LiveTvPlayer(android.app.Activity a,Actions actions){
        super(a);activity=a;channelSource=LiveTvData.source(a);this.actions=actions;sleep=new VelaSleepTimer(()->actions.back());setBackgroundColor(0xFF000000);setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);setClipChildren(false);setClipToPadding(false);audio=(AudioManager)a.getSystemService(Context.AUDIO_SERVICE);
        video=new SurfaceView(a);video.getHolder().addCallback(this);addView(video,new LayoutParams(-1,-1,Gravity.CENTER));
        stage=new FrameLayout(a);addView(stage,new LayoutParams(-1,-1));
        intro=new FrameLayout(a);put(stage,intro,88,56,1744,52);
        liveBadge=new VelaPlayerUi.Signal(a);put(intro,liveBadge,0,0,LayoutParams.WRAP_CONTENT,48);
        message=new VelaPlayerUi.Notice(a);message.setVisibility(GONE);put(stage,message,0,415,1920,250);
        panel=new VelaPlayerUi.Information(a);put(stage,panel,0,0,1920,1080);
        channelLogo=new LiveTvLogos.LogoView(a,"");
        channelLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        channelLogo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        channelLogo.onFilm();channelLogo.onArtwork(()->panel.artAvailable(true));panel.logo(channelLogo);
        quickDrawer=new FrameLayout(a);quickDrawer.setVisibility(GONE);put(stage,quickDrawer,1224,0,696,1080);
        selectPress=new TvRemotePress(this,this::selectClick,()->{if(selected!=null)channelOptions(selected);});
    }
    /** Keep the decoder path free of channel lists, buttons and adapters until first use. */
    private void ensurePicker(){
        if(quickList!=null)return;
        android.app.Activity a=activity;
        pickerRows=new VelaPlayerUi.PickerRows(a);
        quickDrawer.setBackground(new VelaPlayerUi.ChannelWing());
        quickHeading=text(L10n.text("Channels"),40,VelaTheme.WHITE,Ui.displaySemibold);quickHeading.setLetterSpacing(-.022f);quickHeading.setSingleLine(true);quickHeading.setEllipsize(android.text.TextUtils.TruncateAt.END);put(quickDrawer,quickHeading,46,48,278,56);quickLast=pickerButton(L10n.text("Previous channel"));put(quickDrawer,quickLast,324,49,232,54);quickLast.setOnClickListener(v->{closeChannels(true);actions.previous();});
        quickGroup=text("",19,VelaTheme.SECONDARY,Ui.medium);quickGroup.setSingleLine();quickGroup.setEllipsize(android.text.TextUtils.TruncateAt.END);put(quickDrawer,quickGroup,46,103,586,32);
        quickClose=pickerButton("×");quickClose.setContentDescription(Ui.tr("Fechar canais","Close channels","Cerrar canales"));put(quickDrawer,quickClose,578,49,56,54);quickClose.setOnClickListener(v->closeChannels(true));
        quickList=new ListView(a);quickList.setId(View.generateViewId());quickList.setDivider(null);quickList.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));quickList.setVerticalScrollBarEnabled(false);quickList.setOverScrollMode(OVER_SCROLL_NEVER);quickList.setCacheColorHint(android.graphics.Color.TRANSPARENT);put(quickDrawer,quickList,28,222,616,660);
        quickAdapter=new BaseAdapter(){public int getCount(){return pickerChannels.size();}public Object getItem(int n){return pickerChannels.get(n);}public long getItemId(int n){return pickerChannels.get(n).id.hashCode();}public View getView(int n,View recycled,ViewGroup parent){ChannelRow row=recycled instanceof ChannelRow?(ChannelRow)recycled:new ChannelRow();row.bind(pickerChannels.get(n),n);return row;}};
        quickList.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int n,long id){styleChannelRows();}public void onNothingSelected(AdapterView<?> p){styleChannelRows();}});quickList.setOnFocusChangeListener((v,f)->styleChannelRows());
        quickList.setOnItemClickListener((parent,v,n,id)->{if(pickerLoading||n>=pickerChannels.size())return;choosePickerRow(pickerChannels.get(n));});
        quickList.setOnKeyListener((v,key,event)->{
            if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            int index=quickList.getSelectedItemPosition();
            if(key==KeyEvent.KEYCODE_DPAD_DOWN&&index==pickerChannels.size()-1&&(pickerPage+1)*12<pickerTotal){
                requestChannels(pickerPage+1);return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_UP&&index==0){
                if(pickerPage>0)requestChannels(pickerPage-1);
                else activePickerTab().requestFocus();
                return true;
            }
            return false;
        });
        quickPrevious=pickerButton("‹");quickPrevious.setContentDescription(Ui.tr("Página anterior","Previous page","Página anterior"));put(quickDrawer,quickPrevious,46,910,76,54);quickPrevious.setOnClickListener(v->requestChannels(pickerPage-1));
        quickNext=pickerButton("›");quickNext.setContentDescription(Ui.tr("Próxima página","Next page","Página siguiente"));put(quickDrawer,quickNext,552,910,76,54);quickNext.setOnClickListener(v->requestChannels(pickerPage+1));
        quickStatus=new VelaPlayerUi.PickerCaption(a);put(quickDrawer,quickStatus,130,904,414,68);
        quickStatusPlacement=placements.get(placements.size()-1);
        quickHint=text("",20,VelaTheme.SECONDARY,Ui.medium);quickHint.setMaxLines(2);quickHint.setGravity(Gravity.CENTER);
        quickHint.setEllipsize(android.text.TextUtils.TruncateAt.END);put(quickDrawer,quickHint,34,974,606,58);
        quickAll=pickerButton(Ui.tr("Lista","List","Lista"));put(quickDrawer,quickAll,32,150,178,52);quickFavorites=pickerButton("★ "+Ui.tr("Favoritos","Favorites","Favoritos"));put(quickDrawer,quickFavorites,210,150,222,52);quickRecent=pickerButton(Ui.tr("Recentes","Recent","Recientes"));put(quickDrawer,quickRecent,432,150,208,52);quickRecent.setOnClickListener(v->filterChannels(false,true));quickAll.setOnClickListener(v->filterChannels(false,false));quickFavorites.setOnClickListener(v->filterChannels(true,false));
        pickerPress=new TvRemotePress(quickList,()->{int at=quickList.getSelectedItemPosition();if(!pickerLoading&&at>=0&&at<pickerChannels.size()){choosePickerRow(pickerChannels.get(at));}},()->{int at=quickList.getSelectedItemPosition();if(!pickingMultiview&&!pickerLoading&&at>=0&&at<pickerChannels.size())channelOptions(pickerChannels.get(at));});
        quickList.setOnItemLongClickListener((parent,v,n,id)->{if(!pickingMultiview&&!pickerLoading&&n<pickerChannels.size())actions.favorite(pickerChannels.get(n));return true;});
        quickAll.setNextFocusRightId(quickFavorites.getId());quickFavorites.setNextFocusLeftId(quickAll.getId());quickAll.setNextFocusDownId(quickList.getId());quickFavorites.setNextFocusDownId(quickList.getId());
        quickRecent.setNextFocusLeftId(quickFavorites.getId());quickFavorites.setNextFocusRightId(quickRecent.getId());quickRecent.setNextFocusDownId(quickList.getId());quickList.setNextFocusUpId(quickAll.getId());quickPrevious.setNextFocusUpId(quickList.getId());quickNext.setNextFocusUpId(quickList.getId());quickClose.setNextFocusDownId(quickList.getId());
        quickGroup.setText(pickerGroup);
        quickList.setNextFocusUpId(activePickerTab().getId());

        int w=controlsWidth,h=controlsHeight;controlsWidth=0;
        scaleControls(w,h);
    }
    /** Keep the page model so a memory warning cannot change channel, filter or navigation. */
    private void trimHiddenPicker(){
        if(quickList==null||quickDrawer.getVisibility()==VISIBLE)return;
        pickerPress.cancel();
        quickList.setOnItemSelectedListener(null);
        quickList.setOnFocusChangeListener(null);
        quickList.setOnKeyListener(null);
        placements.removeIf(item->item.view.getParent()==quickDrawer);
        quickDrawer.removeAllViews();
        quickDrawer.setBackground(null);
        quickList=null;quickAdapter=null;pickerPress=null;pickerRows=null;
        quickGroup=quickPrevious=quickNext=quickClose=quickHeading=quickLast=quickHint=null;
        quickAll=quickFavorites=quickRecent=null;
        quickStatus=null;quickStatusPlacement=null;
    }
    private TextView text(String value,int size,int color,Typeface font){TextView t=new TextView(activity);t.setText(value);t.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);t.setTextColor(color);t.setTypeface(font);t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){placements.add(new Placement(v,x,y,w,h));LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
    /** Size the small controls once per viewport change; avoid a scaled render layer over SurfaceView. */
    @Override protected void onMeasure(int width,int height){scaleControls(MeasureSpec.getSize(width),MeasureSpec.getSize(height));super.onMeasure(width,height);}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){resize();}
    private void scaleControls(int w,int h){
        if(w<=0||h<=0||w==controlsWidth&&h==controlsHeight)return;controlsWidth=w;controlsHeight=h;
        uiScale=Math.min(w/1920f,h/1080f);stage.setTranslationX((w-1920*uiScale)/2);stage.setTranslationY((h-1080*uiScale)/2);
        for(Placement item:placements){LayoutParams p=(LayoutParams)item.view.getLayoutParams();p.width=item.w<0?item.w:Math.round(item.w*uiScale);p.height=Math.round(item.h*uiScale);p.leftMargin=Math.round(item.x*uiScale);p.topMargin=Math.round(item.y*uiScale);item.view.setLayoutParams(p);if(item.textSize>0)((TextView)item.view).setTextSize(TypedValue.COMPLEX_UNIT_PX,item.textSize*uiScale);}
        if(quickAdapter!=null)quickAdapter.notifyDataSetChanged();
    }
    private VelaPlaybackPanel.ChannelChoices channelChoices(LiveTvData.Channel ch){
        String source=ch.xtreamAccount.isEmpty()?channelSource:"xtream:"+ch.xtreamAccount;
        return new VelaPlaybackPanel.ChannelChoices(activity,VelaWorkspace.channelSource(activity,source),ch);
    }
    private VelaPlaybackPolicy.Choice tuneChoice=VelaPlaybackPolicy.EMPTY;
    private TvSignalFallback signalsFor(LiveTvData.Channel ch){
        displayCap=0;
        tuneChoice=ch==null||ch.antenna()?VelaPlaybackPolicy.EMPTY:VelaPlaybackPolicy.choice(activity,ch);
        if(ch!=null&&!ch.antenna()&&replayUrl.isEmpty()&&!TvChannelNames.pinned(activity,ch))
            displayCap=VelaPlaybackPolicy.capHeight(activity);
        TvSignalFallback options=new TvSignalFallback(ch,displayCap==0?Integer.MAX_VALUE:displayCap);
        if(displayCap>0)options.preferRecent(tuneChoice.backup,displayCap);
        return options;
    }
    void select(LiveTvData.Channel ch){selectReplay(ch,null,"");}
    void selectReplay(LiveTvData.Channel ch,LiveTvData.Programme recording,String url){
        long now=SystemClock.elapsedRealtime();
        boolean switching=active&&selected!=null&&url.isEmpty()&&!ch.id.equals(selected.id);
        zapping=switching&&!ch.antenna();
        boolean rapid=switching&&now-channelPressAt<300;
        channelPressAt=now;
        closeMultiview();replayUrl=url;replayProgramme=recording;liveBadge.reset(recording!=null);frameworkSignal="";
        if(controls!=null)controls.close();
        timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;timeShiftStart=timeShiftCurrent=0;
        closeChannels(false);selected=ch;choices=channelChoices(ch);historyNotified=false;
        panel.artAvailable(false);metadata(null,null);
        String name=LiveTvActivity.displayName(ch.name);
        boolean numbered=ch.antenna()&&!ch.number.isEmpty();
        channelLogo.label(numbered?ch.number:name);channelLogo.setImageDrawable(null);
        if(artwork==null)artwork=new LiveTvLogos(activity);
        artwork.drawer(false);artwork.page();
        paused=false;currentEngine=0;message.setVisibility(GONE);intro.setVisibility(VISIBLE);
        panel.channelName((numbered?ch.number+" · ":"")+name);showControls();
        if(rapid){
            // Preserve immediate D-pad feedback. Only the winning channel needs a logo
            // lookup, display query and a ranked signal plan with saved playback hints.
            release();
            signals=null;signal=null;limits=null;tuneChoice=VelaPlaybackPolicy.EMPTY;
            tunerBlocked=weakSignal=false;interruptions=signalChanges=0;
            main.postDelayed(finishZap,120);
        }else{
            artwork.load(ch,channelLogo);
            if(active){prepareTune();startSignal();}
        }
    }
    private static final class Airing{
        final String profile,id,title;final long start,end;
        Airing(String profile,String id,LiveTvData.Programme item){
            this.profile=profile;this.id=id;title=item.title;start=item.start;end=item.end;
        }
    }
    private static volatile Airing lastAiring;
    static String preview(android.content.Context c,String id){
        Airing a=lastAiring;
        long now=System.currentTimeMillis()/1000;
        if(a==null||!id.equals(a.id)||!a.profile.equals(VelaWorkspace.active(c))||now<a.start||now>=a.end)return "";
        java.text.DateFormat clock=android.text.format.DateFormat.getTimeFormat(c);
        return clock.format(new java.util.Date(a.start*1000))+"–"+clock.format(new java.util.Date(a.end*1000))+"   ·   "+a.title;
    }
    void metadata(LiveTvData.Programme current,LiveTvData.Programme next){
        long now=System.currentTimeMillis()/1000;
        boolean live=selected!=null&&replayProgramme==null;
        LiveTvData.Programme on=live&&current!=null&&current.current(now)?current:null;
        if(on!=null){
            Airing old=lastAiring;
            if(old==null||old.start!=on.start||old.end!=on.end||!old.id.equals(selected.id)||!old.title.equals(on.title)||!old.profile.equals(VelaWorkspace.active(activity)))
                lastAiring=new Airing(VelaWorkspace.active(activity),selected.id,on);
        }
        if(sleep.updateProgramme(live?selected.id:"",on)&&controls!=null)controls.moreOptionsChanged();
        panel.bind(current,next,replayProgramme,now);
    }
    void trimMemory(){
        trimHiddenPicker();
        if(artwork!=null)artwork.trim();
        if(dvr!=null)dvr.reclaim(SystemClock.elapsedRealtime(),true);
    }
    void resume(){if(active)return;active=true;zapping=false;if(artwork==null)artwork=new LiveTvLogos(activity);artwork.drawer(false);if(selected!=null)artwork.load(selected,channelLogo);prepareTune();setKeepScreenOn(true);if(selected!=null&&(selected.antenna()||video.getHolder().getSurface().isValid()))startSignal();}
    void pause(){sleep.close();if(controls!=null)controls.close();selectPress.cancel();if(pickerPress!=null)pickerPress.cancel();active=false;main.removeCallbacksAndMessages(null);closeChannels(false);closeMultiview();if(pickerLoading)channelError();release();intro.setVisibility(GONE);channelLogo.setImageDrawable(null);if(artwork!=null){artwork.close();artwork=null;}setKeepScreenOn(false);}
    private void resetNetworkSession(){interruptions=signalChanges=0;tunerRetried=false;tunerBlocked=false;weakSignal=false;directOnlySignal="";recovery=new VelaPlaybackRecovery();forcedEngine=0;limits=VelaPlaybackPolicy.buffer(activity);lastFailure=VelaPlaybackRecovery.Failure.UNKNOWN;}
    private void prepareTune(){
        signals=signalsFor(selected);
        signal=replayUrl.isEmpty()?null:new TvSignalFallback.Signal(selected,replayUrl);
        resetNetworkSession();
    }
    private void restartNetwork(){if(signals!=null)prepareTune();startSignal();}
    private void startSignal(){
        if(multiview!=null)return;
        release();if(!active||selected==null)return;
        // A surface callback or OK can complete a pending zap before its timer.
        if(signals==null){artwork.load(selected,channelLogo);prepareTune();}
        if(!selected.playable()||!selected.antenna()&&!video.getHolder().getSurface().isValid())return;
        intro.setVisibility(VISIBLE);message.setVisibility(VISIBLE);message.setText(Ui.tr("Conectando a ","Connecting to ","Conectando con ")+LiveTvActivity.displayName(selected.name)+"…");panel.setVisibility(VISIBLE);
        if(selected.antenna()){startAntenna();return;}
        if(limits==null)resetNetworkSession();if(signal==null)signal=nextSignal();if(signal==null){unavailable();return;}
        if(signals.attempts()>1)message.setText(L10n.text("Trying another signal…"));
        final int attempt=generation;
        audioFocus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()).setOnAudioFocusChangeListener(focus->{if(focus<0&&active&&attempt==generation){release();message.setText(Ui.tr("Áudio interrompido. Pressione OK para tentar novamente.","Audio interrupted. Press OK to retry.","Audio interrumpido. Pulsa OK para reintentar."));message.setVisibility(VISIBLE);showControls();}},main).build();
        if(audio!=null&&audio.requestAudioFocus(audioFocus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){release();message.setText(Ui.tr("Áudio indisponível. Tente novamente.","Audio unavailable. Try again.","Audio no disponible. Vuelve a intentarlo."));return;}
        try{
            rendered=false;prepared=false;paused=false;media3Attempt=false;systemBuffering=false;
            Map<String,String> headers=VelaStreamHeaders.forSignal(signal.channel,signal.url);
            if(headers.isEmpty()&&!replayUrl.isEmpty()&&!signal.channel.streams.isEmpty())headers=VelaStreamHeaders.forSignal(signal.channel,signal.channel.streams.get(0));
            String playback=signal.url;
            if(replayUrl.isEmpty()&&VelaPlaybackPanel.prefs(activity).getBoolean("timeshift",false)&&VelaPlaybackPolicy.format(playback).equals("hls")&&!directOnlySignal.equals(playback)){
                try{buffer=new VelaHlsBuffer(activity,playback,headers);playback=buffer.url();}
                catch(java.io.IOException unavailable){directOnlySignal=signal.url;}
            }
            currentEngine=buffer!=null?VelaPlaybackPolicy.MEDIA3:forcedEngine!=0?forcedEngine:VelaPlaybackPolicy.chooseEngine(activity,tuneChoice);
            if(!recovery.start(LiveTvData.hash(signal.url),currentEngine,SystemClock.elapsedRealtime())){release();unavailable();return;}
            if(currentEngine==VelaPlaybackPolicy.MEDIA3){
                media3Attempt=true;
                dvr=new VelaDvrPlayer(activity,choices,video.getHolder().getSurface(),playback,buffer==null?headers:Collections.emptyMap(),limits,new VelaDvrPlayer.Events(){
                    public void ready(){if(active&&attempt==generation){prepared=true;tracksChanged();}}
                    public void tracksChanged(){if(active&&attempt==generation&&controls!=null)controls.tracksChanged();}
                    public void frame(){if(active&&attempt==generation)playbackStarted(null);}
                    public void size(int h){if(active&&attempt==generation){resize();quality(h);}}
                    public void failed(){failed(VelaPlaybackRecovery.Failure.UNKNOWN);}
                    public void failed(VelaPlaybackRecovery.Failure reason){if(active&&attempt==generation)LiveTvPlayer.this.failed(reason);}
                    public void captions(List<Cue> cues){if(active&&attempt==generation)showCues(cues);}
                    public void ended(){if(active&&attempt==generation)completed();}
                },buffer==null&&replayUrl.isEmpty(),zapping,displayCap);
            }else{
                MediaPlayer next=new MediaPlayer();player=next;
                next.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
                next.setSurface(video.getHolder().getSurface());next.setScreenOnWhilePlaying(true);
                next.setOnVideoSizeChangedListener((m,w,h)->{if(m==player){resize();quality(h);}});
                next.setOnPreparedListener(m->{if(active&&m==player){try{prepared=true;restoreTracks(m);if(controls!=null)controls.tracksChanged();m.start();boolean hasAudio=false,hasVideo=false;for(MediaPlayer.TrackInfo track:m.getTrackInfo()){hasAudio|=track.getTrackType()==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO;hasVideo|=track.getTrackType()==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO;}if(hasAudio&&!hasVideo)playbackStarted(m);}catch(RuntimeException bad){failed(VelaPlaybackRecovery.Failure.DECODER);}}});
                next.setOnInfoListener((m,what,extra)->{if(active&&m==player){if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)playbackStarted(m);else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_START){if(rendered&&!paused&&!systemBuffering)interruptions++;systemBuffering=true;}else if(what==MediaPlayer.MEDIA_INFO_BUFFERING_END)systemBuffering=false;}return false;});
                next.setOnErrorListener((m,what,extra)->{if(active&&m==player)failed(extra==MediaPlayer.MEDIA_ERROR_IO||extra==MediaPlayer.MEDIA_ERROR_TIMED_OUT?VelaPlaybackRecovery.Failure.NETWORK:VelaPlaybackRecovery.Failure.DECODER);return true;});
                next.setOnCompletionListener(m->{if(active&&m==player)completed();});
                next.setOnTimedTextListener((m,text)->{if(m==player)caption(text==null?"":text.getText());});
                liveBadge.resolution(0);
                next.setDataSource(activity,Uri.parse(playback),VelaStreamHeaders.transport(headers));next.prepareAsync();
            }
            main.postDelayed(timeout,canSwitch()?Math.min(12_000,limits.timeoutMs):limits.timeoutMs);
        }catch(java.io.IOException network){failed(VelaPlaybackRecovery.Failure.NETWORK);}catch(RuntimeException unsupported){failed(VelaPlaybackRecovery.Failure.DECODER);}
    }
    private TvSignalFallback.Signal nextSignal(){return signals==null?null:signals.next(ch->tuneChoice.order(ch.xtreamId.isEmpty()?ch.streams:new XtreamClient(activity).streams(ch)),recovery.sameVariantOnly());}
    private boolean canSwitch(){
        return replayUrl.isEmpty()&&buffer==null&&signals!=null&&signals.hasAlternative(recovery.sameVariantOnly());
    }
    private void tunerLost(){
        if(!active||tuner==null||tunerBlocked||weakSignal||multiview!=null)return;
        if(tunerRetried){failed();return;}
        if(rendered)interruptions++;
        tunerRetried=true;
        release();
        main.postDelayed(retry,650);
    }
    private void startAntenna(){
        timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;
        timeShiftStart=timeShiftCurrent=0;paused=false;
        video.setVisibility(GONE);liveBadge.resolution(0);TvView next=new TvView(activity);tuner=next;addView(next,0,new LayoutParams(-1,-1));
        next.setCallback(tunerEvents(next));
        next.setTimeShiftPositionCallback(new TvView.TimeShiftPositionCallback(){
            public void onTimeShiftStartPositionChanged(String input,long value){if(tuner==next)timeShiftStart=value;}
            public void onTimeShiftCurrentPositionChanged(String input,long value){if(tuner==next)timeShiftCurrent=value;}
        });
        try{next.tune(selected.inputId,android.media.tv.TvContract.buildChannelUri(Long.parseLong(selected.epgId)));next.setStreamVolume(1f);main.postDelayed(timeout,25_000);}catch(RuntimeException unavailable){failed();}
    }
    TvView.TvInputCallback tunerEvents(TvView next){
        return new TvView.TvInputCallback(){
            public void onTimeShiftStatusChanged(String input,int status){
                if(tuner!=next||timeShiftStatus==status)return;
                timeShiftStatus=status;
                if(status!=TvInputManager.TIME_SHIFT_STATUS_AVAILABLE){paused=false;timeShiftStart=timeShiftCurrent=0;}
                if(controls!=null)controls.moreOptionsChanged();
            }
            public void onVideoAvailable(String input){if(active&&tuner==next){int mode=choices.picture();next.setScaleX(mode==1?1.08f:1);next.setScaleY(mode==1?1.08f:1);tunerReady();}}
            public void onVideoUnavailable(String input,int reason){
                if(tuner!=next||!active)return;
                main.removeCallbacks(stableTuner);
                if(tunerBlocked){rendered=false;return;}
                if(reason==TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY){
                    tunerReady();return;
                }
                if(rendered&&!paused)interruptions++;
                boolean wasReady=rendered||weakSignal;
                weakSignal=reason==TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL;
                boolean hadPicture=rendered;
                rendered=false;
                if(weakSignal)main.removeCallbacks(timeout);
                else if(wasReady)main.postDelayed(timeout,15000);
                reception.request(hadPicture);
            }
            public void onConnectionFailed(String input){if(active&&tuner==next)tunerLost();}
            public void onDisconnected(String input){if(active&&tuner==next)tunerLost();}
            public void onContentAllowed(String input){
                if(tuner!=next||!active||!tunerBlocked)return;
                tunerBlocked=false;
                if(rendered)tunerReady();
                else{
                    weakSignal=false;message.setText(Ui.tr("Sintonizando…","Tuning…","Sintonizando…"));
                    main.removeCallbacks(timeout);main.postDelayed(timeout,15000);
                }
            }
            public void onContentBlocked(String input,TvContentRating rating){if(tuner==next){reception.cancel();main.removeCallbacks(stableTuner);rendered=false;tunerBlocked=true;message.setText(Ui.tr("Conteúdo bloqueado pelos controles da TV.","Content blocked by the TV parental controls.","Contenido bloqueado por los controles de la TV."));message.setVisibility(VISIBLE);main.removeCallbacks(timeout);showControls();}}
            public void onTrackSelected(String input,int type,String id){if(tuner==next&&controls!=null)controls.tracksChanged();}
            public void onTracksChanged(String input,List<TvTrackInfo> tracks){if(tuner==next){VelaPlaybackPanel.restoreTv(activity,next,selected);if(controls!=null)controls.tracksChanged();}if(tuner==next&&tracks!=null)for(TvTrackInfo track:tracks)if(track.getType()==TvTrackInfo.TYPE_VIDEO&&track.getVideoHeight()>0)quality(track.getVideoHeight());}
        };
    }
    private void completed(){
        if(replayUrl.isEmpty()){
            boolean ended=buffer==null&&(dvr!=null?dvr.finitePlaylist():signal!=null&&"hls".equals(VelaPlaybackPolicy.format(signal.url)));
            failed(ended||canSwitch()?VelaPlaybackRecovery.Failure.ENDED:VelaPlaybackRecovery.Failure.NETWORK);
            return;
        }
        release();message.setText(L10n.text("The programme has ended. Press Back to return to the guide."));message.setVisibility(VISIBLE);showControls();}
    private void failed(){failed(VelaPlaybackRecovery.Failure.UNKNOWN);}
    private void failed(VelaPlaybackRecovery.Failure reason){
        if(selected!=null&&selected.antenna()){release();unavailable();return;}
        if(rendered)interruptions++;
        if(dvr!=null)interruptions+=dvr.interruptions();
        if(buffer!=null&&buffer.providerLimited())reason=VelaPlaybackRecovery.Failure.BUSY;
        boolean buffered=buffer!=null;int engine=currentEngine;lastFailure=reason;android.util.Log.w("VelaPlayback","Recovery: "+reason+" engine="+engine+" starts="+recovery.starts());
        boolean alternative=canSwitch();
        release();if(!active||waitForLink())return;
        VelaPlaybackRecovery.Action action=recovery.failed(reason,engine,VelaPlaybackPolicy.engine(activity)==VelaPlaybackPolicy.AUTO,alternative);
        if(!replayUrl.isEmpty()){message.setText(L10n.text("The source could not play this programme. Press Back to return to the guide."));message.setVisibility(VISIBLE);showControls();return;}
        if(reason==VelaPlaybackRecovery.Failure.BUSY){
            intro.setVisibility(GONE);
            message.setText(L10n.text("The provider is busy. Wait before pressing OK to retry."));
            message.setVisibility(VISIBLE);
            showControls();
            return;
        }
        if(action==VelaPlaybackRecovery.Action.STOP){unavailable();return;}
        message.setVisibility(VISIBLE);
        if(buffered){directOnlySignal=signal.url;forcedEngine=0;message.setText(L10n.text("This signal will play without local pause."));main.postDelayed(retry,250);return;}
        if(action==VelaPlaybackRecovery.Action.RETRY){forcedEngine=engine;message.setText(L10n.text("Reconnecting…"));main.postDelayed(retry,1000);return;}
        if(action==VelaPlaybackRecovery.Action.OTHER_ENGINE){forcedEngine=engine==VelaPlaybackPolicy.MEDIA3?VelaPlaybackPolicy.SYSTEM:VelaPlaybackPolicy.MEDIA3;message.setText(L10n.text("Trying the compatibility player…"));main.postDelayed(retry,250);return;}
        forcedEngine=0;signal=nextSignal();if(signal==null){unavailable();return;}
        signalChanges++;message.setVisibility(VISIBLE);message.setText(L10n.text("Trying another signal…"));panel.setVisibility(VISIBLE);main.postDelayed(retry,250);
    }
    private void unavailable(){intro.setVisibility(GONE);message.setVisibility(VISIBLE);message.setText(selected!=null&&selected.antenna()?Ui.tr("Sem sinal de antena. Confira o cabo e os canais sintonizados.","No antenna signal. Check the cable and tuned channels.","Sin señal de antena. Comprueba el cable y los canales sintonizados."):Ui.tr("Nenhuma emissão disponível. Pressione OK para tentar novamente ou → para ver os canais.","No signal available. Press OK to retry or → for channels.","No hay señales disponibles. Pulsa OK para reintentar o → para ver los canales."));if(lastFailure==VelaPlaybackRecovery.Failure.ACCESS||recovery.sameVariantOnly())message.setText(L10n.text("The source refused access. Check the source settings."));showControls();}
    private static int pictureDimension(double pixels){
        return (int)Math.max(1,Math.min(View.MEASURED_SIZE_MASK,Math.round(pixels)));
    }
    private void resize(){
        if(player==null&&dvr==null)return;
        try{
            int vw=dvr!=null?dvr.width():player.getVideoWidth(),vh=dvr!=null?dvr.height():player.getVideoHeight(),w=getWidth(),h=getHeight();
            if(vw<=0||vh<=0||w<=0||h<=0)return;
            int mode=selected==null?0:choices.picture();
            float ratio=dvr==null?1f:dvr.pixelAspectRatio();
            double displayWidth=vw*(ratio>0&&Float.isFinite(ratio)?(double)ratio:1d);
            double scale=mode==1?Math.max(w/displayWidth,(double)h/vh):Math.min(w/displayWidth,(double)h/vh);
            int targetW=mode==2?-1:pictureDimension(displayWidth*scale);
            int targetH=mode==2?-1:pictureDimension(vh*scale);
            LayoutParams p=(LayoutParams)video.getLayoutParams();if(p.width==targetW&&p.height==targetH&&p.gravity==Gravity.CENTER)return;
            p.width=targetW;p.height=targetH;p.gravity=Gravity.CENTER;video.setLayoutParams(p);
        }catch(IllegalStateException unavailable){}
    }
    private void release(){
        reception.cancel();
        if(offline!=null){offline.cancel();offline=null;}
        main.removeCallbacks(finishZap);
        picture.frozen(0,-1,0,false);
        main.removeCallbacks(stableTuner);
        media3Attempt=false;
        if(remember!=null){main.removeCallbacks(remember);remember=null;}
        if(dvr!=null){dvr.close();dvr=null;}if(buffer!=null){buffer.close();buffer=null;}generation++;main.removeCallbacks(hideIntro);main.removeCallbacks(timeout);main.removeCallbacks(hide);main.removeCallbacks(retry);main.removeCallbacks(watch);TvView oldTuner=tuner;tuner=null;if(oldTuner!=null){oldTuner.setCallback(null);oldTuner.reset();removeView(oldTuner);}video.setVisibility(VISIBLE);clearCaptions();MediaPlayer old=player;player=null;prepared=false;rendered=false;
        if(old!=null){old.setOnPreparedListener(null);old.setOnInfoListener(null);old.setOnErrorListener(null);old.setOnCompletionListener(null);old.setOnVideoSizeChangedListener(null);old.setOnTimedTextListener(null);old.release();}
        if(audio!=null&&audioFocus!=null)audio.abandonAudioFocusRequest(audioFocus);audioFocus=null;
    }
    private void quality(int height){liveBadge.resolution(height);}
    private void concealIntro(){intro.setVisibility(GONE);}
    private void pictureReady(){
        main.removeCallbacks(hideIntro);main.postDelayed(hideIntro,VelaPlayerUi.INTRO_MS);
        if(panel.getVisibility()==VISIBLE&&quickDrawer.getVisibility()!=VISIBLE&&controls==null)panel.rail.reveal();
        delayHide();
    }
    private void delayHide(){main.removeCallbacks(hide);if(rendered&&!paused&&quickDrawer.getVisibility()!=VISIBLE)main.postDelayed(hide,VelaPlayerUi.INFO_MS);}
    private void hideControls(){if(rendered&&!paused&&quickDrawer.getVisibility()!=VISIBLE){panel.fadeOut();message.setVisibility(GONE);requestFocus();}}
    private void dismissInfo(){main.removeCallbacks(hide);panel.setVisibility(GONE);if(rendered)message.setVisibility(GONE);requestFocus();}
    private void showControls(){if(controls!=null||quickDrawer.getVisibility()==VISIBLE)return;panel.present();requestFocus();delayHide();}
    private TextView pickerButton(String label){
        TextView b=text(label,21,VelaTheme.WHITE,Ui.medium);
        b.setId(View.generateViewId());b.setFocusable(true);b.setClickable(true);b.setGravity(Gravity.CENTER);
        b.setSingleLine();b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setDefaultFocusHighlightEnabled(false);
        b.setOnFocusChangeListener((v,f)->VelaPlayerUi.control(b,b.isSelected(),true));
        return b;
    }
    private void styleChannelRows(){previewSelection();for(int i=0;i<quickList.getChildCount();i++)if(quickList.getChildAt(i) instanceof ChannelRow)((ChannelRow)quickList.getChildAt(i)).highlight(quickList.hasFocus()&&quickList.getFirstVisiblePosition()+i==quickList.getSelectedItemPosition());}
    private final class ChannelRow extends FrameLayout {
        final LiveTvLogos.LogoView logo;final TextView name,show,remaining;
        private String boundLogo;
        private int logoGeneration=-1,focusState=-1,progress=-1;
        private float rowScale;
        boolean playing;
        ChannelRow(){
            super(activity);
            setWillNotDraw(false);
            logo=new LiveTvLogos.LogoView(activity,"");
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            logo.plated();addView(logo);
            name=text("",22,VelaTheme.WHITE,Ui.medium);
            show=text("",23,VelaTheme.WHITE,Ui.displaySemibold);
            remaining=text("",16,VelaTheme.SECONDARY,Ui.medium);
            for(TextView label:new TextView[]{name,show,remaining}){
                label.setSingleLine();label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                addView(label);
            }
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            if(pickerRows!=null)pickerRows.draw(canvas,getWidth(),getHeight(),rowScale,focusState==1,playing,progress);
        }
        private void at(View view,int x,int y,int w,int h){
            LayoutParams p=(LayoutParams)view.getLayoutParams();
            p.width=Math.round(w*uiScale);p.height=Math.round(h*uiScale);
            p.leftMargin=Math.round(x*uiScale);p.topMargin=Math.round(y*uiScale);
        }
        private void scaleRow(int index){
            // Six exact rows at 720p too, without a sliver of the next station.
            int height=Math.round((index+1)*110*uiScale)-Math.round(index*110*uiScale);
            if(getLayoutParams()==null||getLayoutParams().height!=height)
                setLayoutParams(new AbsListView.LayoutParams(-1,height));
            if(rowScale==uiScale)return;
            rowScale=uiScale;
            at(logo,34,21,68,68);
            at(name,116,14,260,30);at(remaining,382,14,212,30);
            at(show,116,47,478,38);
            name.setTextSize(TypedValue.COMPLEX_UNIT_PX,20*uiScale);
            show.setTextSize(TypedValue.COMPLEX_UNIT_PX,26*uiScale);
            remaining.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            remaining.setTextSize(TypedValue.COMPLEX_UNIT_PX,20*uiScale);
        }
        void bind(LiveTvData.Channel ch,int index){
            scaleRow(index);
            boolean tuned=selected!=null&&(pickingMultiview?alreadyInMultiview(ch):selected.id.equals(ch.id));
            boolean changed=playing!=tuned||!ch.id.equals(station);
            if(playing!=tuned){playing=tuned;invalidate();}
            String label=VelaPlayerUi.channelLabel(ch,LiveTvActivity.displayName(ch.name),TvChannelNames.favorite(ch,favoriteIds));
            if(!label.contentEquals(name.getText())){name.setText(label);changed=true;}
            // A new page cancels pending logo jobs, including those for stations
            // appearing on both pages. Rebind those as well as recycled rows.
            if(logoGeneration!=pickerGeneration||!ch.id.equals(station)||!Objects.equals(ch.logo,boundLogo)){
                logoGeneration=pickerGeneration;
                boundLogo=ch.logo;
                if(artwork!=null)artwork.load(ch,logo);
            }
            station=ch.id;
            updateProgramme(System.currentTimeMillis()/1000,changed);
            highlight(quickList.hasFocus()&&index==quickList.getSelectedItemPosition());
        }
        private String station;
        private long minutes=-1;
        void updateProgramme(long now,boolean binding){
            LiveTvData.Guide guide=pickerGuide.get(station);
            LiveTvData.Programme on=guide==null?null:guide.current(now);
            long left=on==null?0:on.remainingMinutes(now);
            int elapsed=on==null?-1:on.progress(now);
            if(progress!=elapsed){progress=elapsed;if(focusState==1)invalidate();}
            String title=on==null?Ui.tr("Sem programação","No programme information","Sin programación"):on.title;
            boolean changed=!title.contentEquals(show.getText());
            if(!binding&&!changed&&minutes==left)return;
            if(changed)show.setText(title);
            if(minutes!=left){
                minutes=left;
                remaining.setText(on==null?"":LiveTvActivity.remainingText(left));
                remaining.setVisibility(on==null?INVISIBLE:VISIBLE);
            }
            setContentDescription((playing?L10n.text("Watching")+" · ":"")+name.getText()+" · "+show.getText()+(on==null?"":" · "+remaining.getText()));
        }
        void highlight(boolean focus){
            int next=focus?1:0;
            if(focusState==next)return;
            focusState=next;
            invalidate();
            name.setTextColor(focus?0xFF404143:VelaTheme.SECONDARY);
            show.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);
            remaining.setTextColor(focus?0xFF48494A:VelaTheme.SECONDARY);
        }

    }
    private boolean sameStations(List<LiveTvData.Channel> values){
        if(pickerChannels.size()!=Math.min(12,values.size()))return false;
        for(int i=0;i<pickerChannels.size();i++){
            LiveTvData.Channel before=pickerChannels.get(i),after=values.get(i);
            if(!before.id.equals(after.id)||!Objects.equals(before.logo,after.logo)||!before.name.equals(after.name))return false;
        }
        return true;
    }
    private void updateVisibleChannels(){
        int first=quickList.getFirstVisiblePosition();
        for(int i=0;i<quickList.getChildCount();i++){
            int index=first+i;
            if(index<0||index>=pickerChannels.size())continue;
            ChannelRow row=(ChannelRow)quickList.getChildAt(i);
            LiveTvData.Channel ch=pickerChannels.get(index);
            if(ch.id.equals(row.station))row.bind(ch,index);
        }
    }
    void channels(List<LiveTvData.Channel> values,Map<String,LiveTvData.Guide> programmes,String group,int page,int total){
        boolean open=quickDrawer.getVisibility()==VISIBLE;
        boolean restore=open&&pickerPage==page&&pickerDirection==0;
        View retainedFocus=open?quickDrawer.findFocus():null;
        boolean tab=retainedFocus==quickAll||retainedFocus==quickFavorites||retainedFocus==quickRecent;
        boolean enterRows=open&&(retainedFocus==null||quickList.hasFocus()||
                pickerLoading&&(tab?retainedFocus==activePickerTab():pickerDirection!=0));
        boolean reuse=restore&&sameStations(values);
        int oldPosition=restore?quickList.getSelectedItemPosition():-1;
        String focused=oldPosition>=0&&oldPosition<pickerChannels.size()?pickerChannels.get(oldPosition).id:null;
        View previous=restore?quickList.getSelectedView():null;
        int oldTop=previous==null?0:previous.getTop();
        pickerChannels=new ArrayList<>(values.subList(0,Math.min(12,values.size())));
        pickerGuide=programmes.isEmpty()?Collections.emptyMap():new HashMap<>(programmes);
        pickerPage=page;pickerTotal=total;pickerLoading=false;failedPickerPage=-1;pickerGroup=group;
        if(quickGroup!=null&&!android.text.TextUtils.equals(group,quickGroup.getText()))quickGroup.setText(group);
        updatePickerStatus();
        if(reuse){
            // A provider refresh can deliver fresh Channel objects for the same
            // stations. Leave scroll position and in-flight logo reads intact.
            updateVisibleChannels();
            if(enterRows&&!pickerChannels.isEmpty())quickList.requestFocus();
        }else if(open){
            // Keep the ListView recycler alive across pages. Closing the drawer
            // still detaches the adapter and releases all of its channel rows.
            pickerGeneration++;
            if(artwork!=null)artwork.page();
            if(channelLogo.getDrawable()==null&&artwork!=null&&selected!=null)artwork.load(selected,channelLogo);
            quickAdapter.notifyDataSetChanged();
            int last=pickerChannels.size()-1;
            int focus=pickerDirection<0?Math.max(0,last):Math.max(0,Math.min(oldPosition,last));
            if(focused!=null)for(int i=0;i<=last;i++)if(pickerChannels.get(i).id.equals(focused)){focus=i;break;}
            quickList.setSelectionFromTop(focus,oldTop);
            if(pickerChannels.isEmpty()){if(!tab)activePickerTab().requestFocus();}
            else if(enterRows)quickList.requestFocus();
            else if(retainedFocus.isAttachedToWindow())retainedFocus.requestFocus();
        }
        pickerDirection=0;
        // ListView still holds the previous rows until its next layout. The
        // adapter will populate their new programmes when it rebinds them.
        if(open)refreshPickerGuide(false);
    }
    void channelGuide(Map<String,LiveTvData.Guide> programmes){
        pickerGuide=programmes.isEmpty()?Collections.emptyMap():new HashMap<>(programmes);
        if(quickDrawer.getVisibility()==VISIBLE)refreshPickerGuide();
    }
    // A browsed station can roll over between the playing channel's minute ticks.
    // Share one deadline across the open page and update attached labels in place.
    private final Runnable pickerTick=this::refreshPickerGuide;
    private void refreshPickerGuide(){refreshPickerGuide(true);}
    private void refreshPickerGuide(boolean updateRows){
        main.removeCallbacks(pickerTick);
        if(quickDrawer.getVisibility()!=VISIBLE)return;
        long ms=System.currentTimeMillis(),now=ms/1000;
        if(updateRows)for(int i=0;i<quickList.getChildCount();i++){
            View row=quickList.getChildAt(i);
            if(row instanceof ChannelRow)((ChannelRow)row).updateProgramme(now,false);
        }
        previewSelection();
        long delay=Long.MAX_VALUE;
        for(LiveTvData.Channel station:pickerChannels){
            LiveTvData.Guide entry=pickerGuide.get(station.id);
            if(entry==null)continue;
            LiveTvData.Programme on=entry.current(now);
            if(on!=null){
                // Time left rounds up, so a 19:03:20 finish ticks at :20, not :00.
                long next=1+(on.end-now-1)%60;
                delay=Math.min(delay,next*1000-ms%1000);
            }
            if(entry.next!=null&&entry.next.start>now&&entry.next.end>entry.next.start)
                delay=Math.min(delay,Math.min(60,entry.next.start-now)*1000-ms%1000);
        }
        if(delay!=Long.MAX_VALUE)main.postDelayed(pickerTick,delay);
    }
    private void choosePickerRow(LiveTvData.Channel item){
        if(pickingMultiview){
            boolean qualified=multiviewCandidate(item);
            if(!qualified||alreadyInMultiview(item)){
                quickStatus.message(L10n.text(qualified?"This channel is already in multiview":
                        selected.antenna()?"Choose a TV channel from the same antenna input":"Choose an IPTV video channel"));
                return;
            }
            closeChannels(false);
            if(multiview==null)startMultiview(item);
            else{multiview.add(item);multiview.focusChannel();}
            return;
        }
        closeChannels(true);
        if(selected!=null&&selected.id.equals(item.id)&&replayProgramme==null)actions.reselect(item);
        else actions.choose(item);
    }
    private View activePickerTab(){return pickerRecent?quickRecent:pickerFavorites?quickFavorites:quickAll;}
    void pickerSource(boolean favorites,boolean recent){
        if(pickerFavorites==favorites&&pickerRecent==recent)return;
        if(pickerPress!=null)pickerPress.cancel();
        main.removeCallbacks(pickerTick);
        pickerFavorites=favorites;pickerRecent=recent;
        pickerChannels=Collections.emptyList();pickerGuide=Collections.emptyMap();
        pickerPage=0;pickerTotal=0;pickerDirection=0;pickerLoading=false;failedPickerPage=-1;
        pickerGroup="";if(quickGroup==null)return;
        quickGroup.setText("");quickList.setNextFocusUpId(activePickerTab().getId());quickAdapter.notifyDataSetChanged();
        if(quickDrawer.getVisibility()==VISIBLE)activePickerTab().requestFocus();
        updatePickerStatus();
    }
    private void stylePickerTabs(){if(quickAll==null||quickFavorites==null||quickRecent==null)return;VelaPlayerUi.tab(quickAll,!pickerFavorites&&!pickerRecent);VelaPlayerUi.tab(quickFavorites,pickerFavorites);VelaPlayerUi.tab(quickRecent,pickerRecent);}
    private Placement quickStatusPlacement;
    private boolean singlePage(){return !pickerLoading&&failedPickerPage<0&&pickerPage==0&&pickerTotal<=12;}
    private void previewSelection(){
        if(quickStatus==null||pickingMultiview||quickDrawer.getVisibility()!=VISIBLE)return;
        if(!quickList.hasFocus()||pickerLoading||failedPickerPage>=0||pickerChannels.isEmpty()){
            quickStatus.message(pickerCount);return;
        }
        int index=quickList.getSelectedItemPosition();
        LiveTvData.Guide schedule=index<0||index>=pickerChannels.size()?null:pickerGuide.get(pickerChannels.get(index).id);
        long now=System.currentTimeMillis()/1000;
        LiveTvData.Programme current=schedule==null?null:schedule.current(now);
        LiveTvData.Programme after=schedule==null?null:schedule.next;
        if(current!=null&&after!=null&&after.start<current.end)after=null;
        quickStatus.preview(after,now,pickerCount,!singlePage());
    }
    private void updatePickerStatus(){
        if(quickStatus==null)return;
        stylePickerTabs();
        boolean before=!pickerLoading&&pickerPage>0,after=!pickerLoading&&(pickerPage+1)*12<pickerTotal;
        quickPrevious.setEnabled(before);quickNext.setEnabled(after);
        quickPrevious.setAlpha(before?1:.3f);quickNext.setAlpha(after?1:.3f);
        boolean single=singlePage();
        quickPrevious.setVisibility(single?GONE:VISIBLE);quickNext.setVisibility(single?GONE:VISIBLE);
        quickList.setNextFocusDownId(after?quickNext.getId():before?quickPrevious.getId():quickList.getId());
        int width=single?584:414;
        if(quickStatusPlacement.w!=width){
            quickStatusPlacement.w=width;
            quickStatusPlacement.x=single?44:130;
            LayoutParams params=(LayoutParams)quickStatus.getLayoutParams();
            params.width=Math.round(width*uiScale);params.leftMargin=Math.round(quickStatusPlacement.x*uiScale);
            quickStatus.setLayoutParams(params);
        }
        pickerCount=pickerLoading?Ui.tr("Carregando…","Loading…","Cargando…"):
                failedPickerPage>=0?Ui.tr("Não foi possível carregar. Tente novamente.","Could not load. Please retry.","No se ha podido cargar. Reinténtalo."):
                pickerTotal==0?(pickerFavorites?Ui.tr("Ainda sem favoritos","No favorites yet","Aún no tienes favoritos"):L10n.text("No channels in this selection.")):
                (pickerPage*12+1)+"–"+(pickerPage*12+pickerChannels.size())+" / "+pickerTotal;
        if(pickingMultiview||!quickList.hasFocus())quickStatus.message(pickerCount);
        else previewSelection();
    }
    private void requestChannels(int page){if(pickerLoading||page<0||(long)page*12>=pickerTotal)return;loadPickerPage(page);}
    private void loadPickerPage(int page){
        requestedPickerPage=page;failedPickerPage=-1;pickerDirection=Integer.compare(page,pickerPage);
        pickerLoading=true;updatePickerStatus();actions.channels(page,pickerFavorites);
    }
    void channelError(){failedPickerPage=pickerLoading?requestedPickerPage:pickerPage;pickerDirection=0;pickerLoading=false;updatePickerStatus();}
    void favorites(Set<String> ids){boolean changed=!favoriteIds.equals(ids);if(changed)favoriteIds=new HashSet<>(ids);if(selected!=null)panel.channelName((TvChannelNames.favorite(selected,favoriteIds)?"★ ":"")+(selected.antenna()&&!selected.number.isEmpty()?selected.number+" · ":"")+LiveTvActivity.displayName(selected.name));if(changed&&quickDrawer.getVisibility()==VISIBLE){updateVisibleChannels();if(pickerFavorites&&!pickerLoading)loadPickerPage(pickerPage);}}
    private void filterChannels(boolean favorites,boolean recent){
        if(pickerFavorites==favorites&&pickerRecent==recent){
            if(failedPickerPage>=0)loadPickerPage(failedPickerPage);
            else if(!pickerLoading&&!pickerChannels.isEmpty())quickList.requestFocus();
            return;
        }
        pickerSource(favorites,recent);
        loadPickerPage(0);
    }
    private void selectClick(){if(!rendered&&player==null&&dvr==null&&selected!=null&&(tuner==null||weakSignal)&&!tunerBlocked){restartNetwork();}else if(panel.getVisibility()==VISIBLE&&rendered)dismissInfo();else{showControls();if(rendered)panel.remoteHints();}}
    private void openChannels(){
        ensurePicker();
        quickHeading.setText(L10n.text(pickingMultiview?"Add channel":"Channels"));
        quickLast.setVisibility(pickingMultiview?GONE:VISIBLE);
        VelaPlayerUi.pickerHint(quickHint,pickingMultiview);
        main.removeCallbacks(hide);panel.setVisibility(GONE);intro.setVisibility(GONE);message.drawer(true);quickDrawer.setVisibility(VISIBLE);if(artwork==null)artwork=new LiveTvLogos(activity);artwork.drawer(true);quickList.setAdapter(quickAdapter);updatePickerStatus();int focus=0;for(int i=0;i<pickerChannels.size();i++)if(selected!=null&&pickerChannels.get(i).id.equals(selected.id))focus=i;quickList.setSelection(focus);quickList.requestFocus();if(pickerChannels.isEmpty())activePickerTab().requestFocus();refreshPickerGuide();if(!pickerLoading&&(pickerFavorites||pickerRecent||failedPickerPage>=0))loadPickerPage(failedPickerPage>=0?failedPickerPage:pickerPage);}
    private void closeChannels(boolean focus){pickingMultiview=false;if(pickerPress!=null)pickerPress.cancel();selectPress.cancel();if(quickDrawer.getVisibility()!=VISIBLE)return;main.removeCallbacks(pickerTick);quickDrawer.setVisibility(GONE);message.drawer(false);quickList.setAdapter(null);
        if(artwork!=null){
            artwork.page();artwork.drawer(false);
            if(focus&&active&&selected!=null&&channelLogo.getDrawable()==null)artwork.load(selected,channelLogo);
        }
        if(focus){if(multiview!=null)multiview.focusChannel();else if(rendered){panel.setVisibility(GONE);requestFocus();}else showControls();}}
    private void playbackStarted(MediaPlayer p){
        if(rendered)return;
        rendered=true;notifyStarted();long first=progressToken();
        recovery.playing(SystemClock.elapsedRealtime(),first);
        if(!selected.radio&&replayUrl.isEmpty()&&buffer==null)
            picture.frozen(SystemClock.elapsedRealtime(),dvr!=null?dvr.frameCount():systemFrames(),position(),false);
        progress.reset(SystemClock.elapsedRealtime(),first);main.removeCallbacks(timeout);main.removeCallbacks(watch);main.postDelayed(watch,TvSignalFallback.CHECK_INTERVAL_MS);
        if(remember!=null)main.removeCallbacks(remember);final int attempt=generation,engine=currentEngine;final TvSignalFallback.Signal playing=signal;final LiveTvData.Channel requested=selected;
        if(playing!=null&&replayUrl.isEmpty()){remember=()->{if(active&&attempt==generation&&rendered&&!paused){try{long now=progressToken();if(now!=Long.MIN_VALUE&&first!=Long.MIN_VALUE&&now>first&&(dvr==null||!dvr.finitePlaylist()))VelaPlaybackPolicy.success(activity,requested,playing.url,engine,playing.channel,signals.attempts()>1);}catch(IllegalStateException ignored){}}remember=null;};main.postDelayed(remember,5000);}
        message.setVisibility(GONE);LiveTvData.prefs(activity).edit().putString("last-"+LiveTvData.hash(LiveTvData.source(activity)),selected.id).apply();pictureReady();
    }
    private void notifyStarted(){if(!historyNotified&&selected!=null){historyNotified=true;VelaRecentActivity.channel(activity,selected.id,LiveTvActivity.displayName(selected.name),LiveTvData.source(activity));actions.started(selected);}}
    boolean pairedKey(int key){return multiview!=null||controls!=null||key==controlsKey||TvRemotePress.select(key);}
    boolean key(KeyEvent event){
        int key=event.getKeyCode();if(key==controlsKey){if(event.getAction()==KeyEvent.ACTION_UP)controlsKey=-1;return true;}if(controls!=null)return controls.remote(event);if(multiview!=null&&quickDrawer.getVisibility()!=VISIBLE)return multiview.key(event);if(key==KeyEvent.KEYCODE_MENU){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){if(pickingMultiview)closeChannels(true);else openPlaybackControls();}return true;}if(quickDrawer.getVisibility()==VISIBLE&&quickList.hasFocus()&&pickerPress.key(event))return true;if(quickDrawer.getVisibility()!=VISIBLE&&selectPress.key(event))return true;if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(quickDrawer.getVisibility()==VISIBLE&&quickList.hasFocus()){
            int direction=TvTimelineView.pageDirection(key);
            if(direction!=0){
                if(event.getRepeatCount()==0)requestChannels(pickerPage+direction);
                return true;
            }
        }
        if(quickDrawer.getVisibility()==VISIBLE){
            if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_DPAD_LEFT&&(quickList.hasFocus()||quickAll.hasFocus())){
                if(event.getRepeatCount()==0)closeChannels(true);
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&quickList.hasFocus())return true;
            return false;
        }
        if(key==KeyEvent.KEYCODE_LAST_CHANNEL){if(event.getRepeatCount()==0)actions.previous();return true;}if(key==KeyEvent.KEYCODE_BACK){if(event.getRepeatCount()==0){if(panel.getVisibility()==VISIBLE&&rendered&&message.getVisibility()!=VISIBLE)dismissInfo();else actions.back();}return true;}
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT){openChannels();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){openChannels();int at=-1;for(int i=0;i<pickerChannels.size();i++)if(selected!=null&&pickerChannels.get(i).id.equals(selected.id))at=i;int next=at<0?0:at+(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);if(next>=0&&next<pickerChannels.size())quickList.setSelection(next);else if(next<0&&pickerPage>0)requestChannels(pickerPage-1);else if(next>=pickerChannels.size()&&(pickerPage+1)*12<pickerTotal)requestChannels(pickerPage+1);return true;}
        if(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN){if(event.getRepeatCount()==0)actions.zap(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1);return true;}

        if(key==KeyEvent.KEYCODE_DPAD_LEFT){if(event.getRepeatCount()==0){if(panel.getVisibility()==VISIBLE){controlsKey=key;openPlaybackControls();}else{showControls();if(rendered)panel.remoteHints();}}return true;}
        if(VelaPlaybackPanel.transportKey(key)){
            boolean antenna=tuner!=null&&timeShiftStatus==TvInputManager.TIME_SHIFT_STATUS_AVAILABLE&&rendered&&!tunerBlocked;
            boolean media=mediaControlsReady();
            if(!antenna&&!media)return false;
            if(event.getRepeatCount()!=0)return true;
            try{
                if(antenna)controlTuner(key);
                else controlMedia(key);
                showControls();
            }catch(RuntimeException unavailable){VelaPlaybackPanel.transportUnavailable(activity);}
            return true;
        }
        if(panel.getVisibility()==VISIBLE)delayHide();return false;
    }
    private void controlTuner(int key){
        if(tuner==null||!rendered||tunerBlocked||timeShiftStatus!=TvInputManager.TIME_SHIFT_STATUS_AVAILABLE)
            throw new IllegalStateException("Tuner unavailable");
        paused=VelaPlaybackPanel.tunerTransport(tuner,key,paused,timeShiftStart,timeShiftCurrent);
    }
    private boolean mediaControlsReady(){
        // Media3 can already display a picture while it is still reaching its startup buffer.
        return (buffer!=null||!replayUrl.isEmpty())&&
                (dvr!=null&&(rendered||prepared)||player!=null&&prepared);
    }
    private void controlMedia(int key){
        if(key==KeyEvent.KEYCODE_MEDIA_REWIND||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){
            if(!(dvr!=null?dvr.seekable():player!=null&&player.getDuration()>0))
                throw new IllegalStateException("Seek unavailable");
            if(key==KeyEvent.KEYCODE_MEDIA_REWIND)seekRelative(-30_000);
            else if(replayUrl.isEmpty()&&dvr!=null){dvr.live();paused=false;}
            else seekRelative(30_000);
        }else{
            boolean pause=key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE&&!paused;
            if(pause==paused)return;
            if(dvr!=null){if(pause)dvr.pause();else dvr.play();}
            else if(player!=null){if(pause)player.pause();else player.start();}
            else return;
            paused=pause;
        }
        main.removeCallbacks(timeout);
        if(!paused&&!rendered)main.postDelayed(timeout,TvSignalFallback.START_TIMEOUT_MS);
        progress.reset(SystemClock.elapsedRealtime(),progressToken());
    }
    private long position(){return dvr!=null?dvr.position():player==null?0:player.getCurrentPosition();}
    private long systemFrames(){
        if(player==null)return -1;
        try{
            PersistableBundle metrics=player.getMetrics();
            Object value=metrics==null?null:metrics.get(MediaPlayer.MetricsConstants.FRAMES);
            return value instanceof Number?((Number)value).longValue():-1;
        }catch(RuntimeException unavailable){return -1;}
    }
    private long progressToken(){
        if(dvr!=null)return dvr.progress();if(player==null)return Long.MIN_VALUE;
        long frames=systemFrames();if(frames>0)return frames;
        long time=player.getCurrentPosition();return time>0?time:Long.MIN_VALUE;
    }
    private void clearCaptions(){
        caption("");
        if(graphicCaptions!=null)graphicCaptions.show(Collections.emptyList());
    }
    private void showCues(List<Cue> cues){
        android.text.SpannableStringBuilder text=new android.text.SpannableStringBuilder();
        boolean hasBitmap=false;
        for(Cue cue:cues){
            if(cue.bitmap!=null)hasBitmap=true;
            if(cue.text==null||cue.text.length()==0||text.length()>=4096)continue;
            if(text.length()>0)text.append('\n');
            text.append(cue.text,0,Math.min(cue.text.length(),4096-text.length()));
        }
        if(hasBitmap&&graphicCaptions==null){
            graphicCaptions=new VelaBitmapCaptions(activity,video);
            addView(graphicCaptions,indexOfChild(video)+1,new LayoutParams(-1,-1));
        }
        if(graphicCaptions!=null)graphicCaptions.show(hasBitmap?cues:Collections.emptyList());
        caption(text);
    }
    private void caption(CharSequence value){
        if(value==null||value.length()==0){if(captions!=null){captions.setText("");captions.setVisibility(GONE);}return;}
        if(captions==null){captions=new TextView(activity);captions.setTextColor(android.graphics.Color.WHITE);captions.setTextSize(24);captions.setGravity(Gravity.CENTER);captions.setBackgroundColor(0x99000000);LayoutParams cp=new LayoutParams(-1,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);cp.bottomMargin=60;cp.leftMargin=120;cp.rightMargin=120;addView(captions,indexOfChild(stage),cp);}captions.setText(value);captions.setVisibility(VISIBLE);
    }
    private void restoreTracks(MediaPlayer p){
        String audio=choices.track("audio"),sub=choices.track("sub");
        if(audio.isEmpty()&&sub.isEmpty())return;
        try{
            List<VelaIptvTrack> tracks=VelaIptvTrack.from(p,p.getTrackInfo());
            VelaIptvTrack sound=VelaIptvTrack.best(tracks,VelaPlaybackPanel.Group.AUDIO,audio);
            if(sound!=null&&!sound.selected)p.selectTrack(sound.index);
            if(sub.equals("off")){
                int index=p.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
                if(index>=0)p.deselectTrack(index);
            }else{
                VelaIptvTrack text=VelaIptvTrack.best(tracks,VelaPlaybackPanel.Group.SUBTITLES,sub);
                if(text!=null&&!text.selected)p.selectTrack(text.index);
            }
        }catch(RuntimeException unavailable){}
    }

    private void channelOptions(LiveTvData.Channel ch){LiveTvData.Guide g=pickerGuide.get(ch.id);LiveTvData.Programme p=g==null?null:g.current(System.currentTimeMillis()/1000);if(activity instanceof VelaHub.Owner)((VelaHub.Owner)activity).channelOptions(ch.name,()->actions.favorite(ch),p==null?null:new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,channelSource,TvChannelLibrary.key(ch)));else actions.favorite(ch);}
    private void openPlaybackControls(){
        if(selected==null||multiview!=null)return;main.removeCallbacks(hide);closeChannels(false);panel.setVisibility(GONE);intro.setVisibility(GONE);
        controls=new VelaPlaybackTray(activity,LiveTvActivity.displayName(selected.name),panel.title.getText(),channelLogo.getDrawable(),this::playbackItems,()->{controls=null;controlsKey=-1;requestFocus();if(active)delayHide();});addView(controls,new LayoutParams(-1,-1));
    }
    private List<VelaPlaybackPanel.Item> playbackItems(){
        List<VelaPlaybackPanel.Item> items=new ArrayList<>();
        if(canStartMultiview()){
            items.add(new VelaPlaybackPanel.Item(L10n.text("Multiview"),
                    L10n.text(selected.antenna()?"Watch channels from this antenna input":"Watch up to four IPTV channels"),()->{
                if(controls!=null)controls.close();
                pickMultiviewChannel();
            }));
        }
        if(tuner!=null){
            VelaPlaybackPanel.tvItems(activity,tuner,selected,items);
            items.add(VelaPlaybackPanel.tunerSignal(tuner,interruptions));
            if(timeShiftStatus==TvInputManager.TIME_SHIFT_STATUS_AVAILABLE){
                items.add(new VelaPlaybackPanel.Item(paused?L10n.text("Resume"):L10n.text("Pause live TV"),L10n.text("Tuner buffer"),()->controlTuner(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)));
                items.add(new VelaPlaybackPanel.Item(L10n.text("Rewind 30 seconds"),L10n.text("Within the available window"),()->controlTuner(KeyEvent.KEYCODE_MEDIA_REWIND)));
                items.add(new VelaPlaybackPanel.Item(L10n.text("Return to live"),"",()->controlTuner(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)));
            }else items.add(new VelaPlaybackPanel.Item(L10n.text("Antenna pause unavailable"),L10n.text("The tuner does not offer this feature to Vela."),null));
        }else{
            if(dvr!=null&&prepared)dvr.items(items);else if(player!=null&&prepared)frameworkItems(items);
        }
        int aspect=choices.picture();
        VelaPlaybackPanel.pictureItems(items,tuner!=null,aspect,next->{choices.setPicture(next);resize();if(tuner!=null){tuner.setScaleX(next==1?1.08f:1);tuner.setScaleY(next==1?1.08f:1);}});
        items.add(new VelaPlaybackPanel.Item(L10n.text("Audio delay"),L10n.text("The system player does not allow Vela to change this. Use your TV's sound settings."),null));sleep.items(items);if(tuner==null)networkItems(items);return items;
    }
    private static boolean multiviewChannel(LiveTvData.Channel channel){
        return channel!=null&&!channel.antenna()&&!channel.radio&&!channel.locked&&channel.playable();
    }
    private boolean canStartMultiview(){
        if(selected==null||!replayUrl.isEmpty())return false;
        return selected.antenna()?rendered&&!failedMultiviewInput.equals(selected.inputId)&&VelaMultiviewAntenna.capacity(activity,selected)>1:multiviewChannel(selected);
    }
    private boolean multiviewCandidate(LiveTvData.Channel channel){
        return selected!=null&&selected.antenna()?VelaMultiviewAntenna.compatible(selected,channel):multiviewChannel(channel);
    }
    private boolean alreadyInMultiview(LiveTvData.Channel channel){
        return multiview==null?TvChannelLibrary.key(selected).equals(TvChannelLibrary.key(channel)):multiview.contains(channel);
    }
    private void pickMultiviewChannel(){
        if(!active||(multiview==null?!canStartMultiview():multiview.full()))return;
        pickingMultiview=true;openChannels();
    }
    private void startMultiview(LiveTvData.Channel second){
        TvSignalFallback.Signal preferred=signal;
        boolean antenna=selected.antenna();
        int limit=antenna?VelaMultiviewAntenna.capacity(activity,selected):4;
        VelaMultiviewFormat format=VelaMultiviewFormat.preference(activity);
        if(limit<2)return;
        sleep.close();
        multiview=new VelaMultiview(activity,new VelaMultiview.Host(){
            public void pickChannel(){pickMultiviewChannel();}
            public void singleChannel(LiveTvData.Channel channel){actions.multiviewSingle(channel);}
            public void antennaInterrupted(LiveTvData.Channel channel){
                failedMultiviewInput=channel.inputId;
                Toast.makeText(activity,L10n.text("Antenna multiview was interrupted. Returning to one channel."),Toast.LENGTH_LONG).show();
                singleChannel(channel);
            }
        },limit,(channel,primary,listener)->antenna?new VelaMultiviewAntenna(activity,channel,listener):
                new VelaMultiviewStream(activity,channel,primary?preferred:null,format,primary,listener),TvChannelLibrary::key);
        release();video.setVisibility(INVISIBLE);
        intro.setVisibility(GONE);message.setVisibility(GONE);panel.setVisibility(GONE);
        addView(multiview,1,new LayoutParams(-1,-1));
        multiview.startAudio();
        multiview.add(selected);multiview.add(second);multiview.focusChannel();
    }
    private void closeMultiview(){
        if(multiview==null)return;
        VelaMultiview old=multiview;
        old.close();removeView(old);multiview=null;video.setVisibility(VISIBLE);
    }
    private void frameworkItems(List<VelaPlaybackPanel.Item> items){
        MediaPlayer p=player;
        try{
            MediaPlayer.TrackInfo[] info=p.getTrackInfo();
            List<VelaIptvTrack> tracks=VelaIptvTrack.from(p,info);
            boolean subtitles=false;
            for(VelaIptvTrack track:tracks){
                subtitles|=track.type==VelaPlaybackPanel.Group.SUBTITLES;
                items.add(new VelaPlaybackPanel.Item(track.type,track.displayTitle(tracks),track.selected,track.choiceId(tracks),()->{
                    p.selectTrack(track.index);
                    choices.saveTrack(track.field(),track.value);
                }));
            }
            if(subtitles)items.add(new VelaPlaybackPanel.Item(VelaPlaybackPanel.Group.SUBTITLES,L10n.text("Off"),
                    p.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)<0,"off",()->{
                int index=p.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
                if(index>=0)p.deselectTrack(index);
                caption("");
                choices.saveTrack("sub","off");
            }));
            items.add(new VelaPlaybackPanel.Item(L10n.text("Video signal"),p.getVideoWidth()+" × "+p.getVideoHeight()+" · "+safeFormats(info),null));
        }catch(RuntimeException unavailable){items.add(new VelaPlaybackPanel.Item(L10n.text("Preparing playback"),L10n.text("Tracks appear when connected."),null));}
    }
    private VelaPlaybackPanel.Item health(){
        int cuts=interruptions+(dvr==null?0:dvr.interruptions());
        return new VelaPlaybackPanel.Item(L10n.text("Interruptions / signal changes"),cuts+" / "+signalChanges,
            null,SystemClock.uptimeMillis()+2000,this::health);
    }
    private VelaPlaybackPanel.Item streamStats(){
        return new VelaPlaybackPanel.Item(L10n.text("Network / buffer / rate / dropped frames"),
            dvr==null?"—":dvr.diagnostics(),null,SystemClock.uptimeMillis()+2000,this::streamStats);
    }
    private void networkItems(List<VelaPlaybackPanel.Item> items){
        items.add(health());
        if(dvr!=null&&buffer==null)items.add(streamStats());
        int engine=VelaPlaybackPolicy.engine(activity),profile=VelaPlaybackPolicy.profile(activity);
        items.add(new VelaPlaybackPanel.Item(L10n.text("Playback engine"),VelaPlaybackPolicy.engineName(engine)+(currentEngine!=0&&currentEngine!=engine?" · "+VelaPlaybackPolicy.engineName(currentEngine):""),()->{VelaPlaybackPanel.prefs(activity).edit().putInt("engine",(engine+1)%3).apply();restartNetwork();}));
        items.add(new VelaPlaybackPanel.Item(L10n.text("Buffering profile"),VelaPlaybackPolicy.profileName(profile)+" · "+VelaPlaybackPolicy.profileDetail(profile),()->{VelaPlaybackPanel.prefs(activity).edit().putInt("buffer",(profile+1)%3).apply();restartNetwork();}));
        int matching=VelaFrameRate.mode(activity);String detail=VelaFrameRate.name(matching);
        if(matching!=VelaFrameRate.OFF)detail+=" · "+(dvr==null?L10n.text("Unavailable for this signal"):dvr.frameRateDetail());
        items.add(new VelaPlaybackPanel.Item(L10n.text("Match content frame rate"),detail,()->{VelaFrameRate.mode(activity,(matching+1)%3);frameworkSignal="";restartNetwork();}));
        if(replayUrl.isEmpty()){
            if(selected!=null&&!selected.xtreamAccount.isEmpty()&&canStartMultiview()){
                VelaMultiviewFormat format=VelaMultiviewFormat.preference(activity);
                items.add(new VelaPlaybackPanel.Item(L10n.text("Multiview format"),format.label(),()->format.selectNext(activity)));
            }
            SharedPreferences saved=VelaPlaybackPanel.prefs(activity);boolean enabled=saved.getBoolean("timeshift",false);
            items.add(new VelaPlaybackPanel.Item(L10n.text("Local live pause"),enabled?L10n.text("On for supported HLS · Up to 15 min and 256 MiB on disk"):L10n.text("Off · Only buffers the channel you are watching"),()->{saved.edit().putBoolean("timeshift",!enabled).apply();restartNetwork();}));
        }
        if(mediaControlsReady()){
            items.add(new VelaPlaybackPanel.Item(paused?L10n.text("Resume"):L10n.text("Pause"),"",()->controlMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)));
            boolean seekable=dvr!=null?dvr.seekable():player!=null&&player.getDuration()>0;
            if(seekable){
                items.add(new VelaPlaybackPanel.Item(L10n.text("Rewind 30 seconds"),L10n.text("Within the available window"),()->controlMedia(KeyEvent.KEYCODE_MEDIA_REWIND)));
                items.add(new VelaPlaybackPanel.Item(replayUrl.isEmpty()?L10n.text("Return to live"):L10n.text("Forward 30 seconds"),"",()->controlMedia(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)));
            }else items.add(new VelaPlaybackPanel.Item(L10n.text("Rewind unavailable"),L10n.text("This player does not expose a seekable window for this signal."),null));
        }
        if(buffer!=null)items.add(new VelaPlaybackPanel.Item(L10n.text("Temporary storage"),String.format(java.util.Locale.ROOT,L10n.text("%.0f s · %.1f MiB on disk"),buffer.seconds(),buffer.bytes()/1048576d),null));
    }
    private void seekRelative(long delta){long target=Math.max(0,position()+delta),duration=dvr!=null?dvr.duration():player==null?0:player.getDuration();if(duration>0)target=Math.min(target,Math.max(0,duration-1));if(dvr!=null)dvr.seek(target);else if(player!=null)player.seekTo((int)Math.min(Integer.MAX_VALUE,target));}
    private static String safeFormats(MediaPlayer.TrackInfo[] tracks){Set<String> out=new LinkedHashSet<>();for(MediaPlayer.TrackInfo t:tracks)try{MediaFormat f=t.getFormat();if(f!=null&&f.containsKey(MediaFormat.KEY_MIME))out.add(f.getString(MediaFormat.KEY_MIME));}catch(RuntimeException ignored){}return android.text.TextUtils.join(" · ",out);}
    @Override public void surfaceCreated(SurfaceHolder holder){if(active&&selected!=null&&!selected.antenna())startSignal();}
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){}
    @Override public void surfaceDestroyed(SurfaceHolder holder){if(selected==null||!selected.antenna())release();}
}
