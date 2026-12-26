package tv.vela.launcher;

import android.content.*;
import android.graphics.*;
import android.media.tv.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static tv.vela.launcher.LiteTvUi.*;

/** One native antenna session. No IPTV engine, network client, permanent service or hidden preview. */
final class LiteAntennaPlayer extends FrameLayout implements AutoCloseable {
    interface Host {void exit();void nativeTv(LiveTvData.Channel channel);}
    private final Host host;private final LiteAntennaData source;private final TvView television;private final FrameLayout overlay,picker;private final VelaPlayerUi.Information info;
    private final Handler main=new Handler(Looper.getMainLooper());private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Logos logos;private final Favourites favourites;
    private final List<LiveTvData.Channel> allChannels,channels;private List<LiveTvData.Channel> pickerValues=Collections.emptyList();private boolean pickerFavorites,pickerRecent,pickerFocusRows,historyNotified;private String pickerSignature="";private final TvRemotePress selectPress;private LiveTvData.Channel channel;private Map<String,List<LiveTvData.Programme>> programmes=Collections.emptyMap();
    private final List<Logo> logoViews=new ArrayList<>();private final List<View> pickerRows=new ArrayList<>();private final TextView message;private final VelaPlayerUi.Signal badge;
    private VelaPlaybackPanel.ChannelChoices choices;
    private VelaMultiview multiview;
    private boolean pickingMultiview;
    private String failedMultiviewInput="";
    private final VelaSleepTimer sleep;private Logo currentLogo;
    private int signalHeight,interruptions;private VelaPlaybackTray controls;private int controlsKey=-1;private boolean paused;private int timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;private long shiftStart,shiftCurrent;
    private Future<?> job;private CancellationSignal cancellation;private int generation,pickerPage;private boolean closed,ready,failed,blocked,infoShown=true,pickerShown;
    private final Runnable hideInfo=this::hideInfoOverlay;
    private final Runnable hideBadge=this::hideBadgeOverlay;
    private void hideInfoOverlay(){if(!closed&&ready&&!failed&&!blocked&&!pickerShown){infoShown=false;info.fadeOut();}}
    private void hideBadgeOverlay(){badge.setVisibility(GONE);}
    private final LiteAntennaData.Updates updates=new LiteAntennaData.Updates();
    private boolean retried,retryPending,weakSignal;
    private final TvView.TvInputCallback tunerEvents;
    private final Runnable stableTuner=()->{if(ready&&!blocked&&!closed&&multiview==null)retried=false;};
    private final VelaPlayerUi.ReceptionNotice reception=new VelaPlayerUi.ReceptionNotice(main,this::signalWarning);
    private void signalWarning(){
        if(closed||blocked||ready||multiview!=null)return;
        if(weakSignal)failure(t("No antenna signal. Check the antenna cable.","Sin señal de antena. Comprueba el cable de antena."));
        else{message.setText(t("Tuning…","Sintonizando…"));message.setVisibility(VISIBLE);}
    }
    private void cancelRecovery(){
        reception.cancel();
        main.removeCallbacks(timeout);
        main.removeCallbacks(retryTuner);
        main.removeCallbacks(stableTuner);
        retryPending=false;
    }
    private void tunerReady(boolean radio){
        boolean brief=reception.cancel()||ready;
        cancelRecovery();
        ready=true;failed=false;weakSignal=false;
        if(blocked)return;
        if(retried)main.postDelayed(stableTuner,60_000);
        if(radio)message.setText(t("Radio · audio playback","Radio · reproducción de audio"));
        message.setVisibility(radio?VISIBLE:GONE);
        if(!brief||!historyNotified)intro();
        else if(infoShown){main.removeCallbacks(hideInfo);main.postDelayed(hideInfo,VelaPlayerUi.INFO_MS);}
    }
    private void waitingForTuner(){
        boolean hadPicture=ready;
        main.removeCallbacks(stableTuner);
        if(ready||weakSignal||blocked){
            ready=false;failed=false;weakSignal=false;
            main.removeCallbacks(timeout);main.postDelayed(timeout,15000);
        }
        if(blocked){message.setText(t("Tuning…","Sintonizando…"));message.setVisibility(VISIBLE);}
        else reception.request(hadPicture);
    }
    private final Runnable timeout=()->recoverTuner(t("The channel is not responding.","El canal no responde."));
    private void recoverTuner(String reason){
        if(closed||blocked||failed||retryPending||multiview!=null)return;
        if(retried){failure(reason);return;}
        if(ready&&!paused)interruptions++;
        retried=true;ready=false;retryPending=true;
        main.removeCallbacks(timeout);main.postDelayed(retryTuner,650);
    }
    private final Runnable retryTuner=()->{
        retryPending=false;
        if(!closed&&!ready&&!blocked&&!failed&&multiview==null)startTuner();
    };
    private void startTuner(){
        try{
            main.removeCallbacks(timeout);
            if(retried){
                timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;
                paused=false;shiftStart=shiftCurrent=0;
                television.reset();
            }
            television.setStreamVolume(1f);
            television.tune(channel.inputId,TvContract.buildChannelUri(channel.providerId));
            main.postDelayed(timeout,25000);
        }catch(RuntimeException unavailable){
            failure(t("Playback is unavailable on this television.","La reproducción no está disponible en esta televisión."));
        }
    }
    private long guideReadAt=-1;
    static boolean reusable(long ageMs,LiveTvData.Programme on,LiveTvData.Programme after,long now){
        return ageMs>=0&&ageMs<300_000&&on!=null&&on.current(now)&&after!=null&&after.start>=on.end&&after.end>after.start;
    }
    private final Runnable minute=new Runnable(){
        public void run(){
            if(closed)return;
            long wall=System.currentTimeMillis(),now=wall/1000;
            main.postDelayed(this,60_000-wall%60_000);
            if(!pickerShown&&guideReadAt>=0&&reusable(SystemClock.elapsedRealtime()-guideReadAt,
                    current(programmes,channel,now),next(programmes,channel,now),now)){
                updateInfo();
            }else load();
        }
    };
    LiteAntennaPlayer(Context c,LiteAntennaData source,LiveTvData.Channel selected,List<LiveTvData.Channel> list,Host host){
        super(c);this.source=source;this.host=host;sleep=new VelaSleepTimer(()->host.exit());allChannels=new ArrayList<>(list);channels=LiteChannelPersonal.visible(c,allChannels);channel=selected;logos=new Logos(c);logos.cache.resize(96*1024);favourites=new Favourites(c);setBackgroundColor(Color.BLACK);setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);selectPress=new TvRemotePress(this,this::selectClick,()->{if(failed||blocked)host.nativeTv(channel);else channelOptions(channel);});
        television=new TvView(c);addView(television,new FrameLayout.LayoutParams(-1,-1));television.setFocusable(false);
        CanvasStage stage=new CanvasStage(c);overlay=new FrameLayout(c);overlay.setClipChildren(false);overlay.setClipToPadding(false);stage.addView(overlay);addView(stage,new FrameLayout.LayoutParams(-1,-1));
        info=new VelaPlayerUi.Information(c);put(overlay,info,0,0,1920,1080);
        badge=new VelaPlayerUi.Signal(c);put(overlay,badge,88,56,LayoutParams.WRAP_CONTENT,48);
        message=text(c,"",25,VelaTheme.WHITE);message.setSingleLine(false);message.setGravity(Gravity.CENTER);message.setBackground(plate(0xE51A1B22,24));put(overlay,message,470,352,980,190);
        picker=new FrameLayout(c);picker.setBackground(VelaPlayerUi.wing());put(overlay,picker,1200,0,720,1080);picker.setVisibility(GONE);
        tunerEvents=new TvView.TvInputCallback(){
            public void onVideoAvailable(String input){
                if(closed||multiview!=null)return;
                int mode=choices.picture();
                television.setScaleX(mode==1?1.08f:1);television.setScaleY(mode==1?1.08f:1);
                tunerReady(false);
            }
            public void onVideoUnavailable(String input,int reason){
                if(closed||multiview!=null)return;
                if(blocked){ready=false;return;}
                if(reason==TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY){tunerReady(true);return;}
                if(ready&&!paused)interruptions++;
                if(reason==TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL){
                    boolean hadPicture=ready;
                    weakSignal=true;ready=false;failed=true;
                    main.removeCallbacks(timeout);main.removeCallbacks(stableTuner);
                    main.removeCallbacks(retryTuner);retryPending=false;
                    reception.request(hadPicture);
                }else if(!failed||weakSignal)waitingForTuner();
            }
            public void onConnectionFailed(String input){if(!closed&&multiview==null)recoverTuner(t("The tuner could not be opened.","No se ha podido abrir el sintonizador."));}
            public void onDisconnected(String input){if(!closed&&multiview==null)recoverTuner(t("The tuner disconnected.","El sintonizador se ha desconectado."));}
            public void onContentBlocked(String input,TvContentRating rating){if(closed||multiview!=null)return;cancelRecovery();blocked=true;ready=false;showInfo();message.setText(t("Blocked by the television's parental controls.\nOK · Open television","Bloqueado por el control parental de la televisión.\nOK · Abrir televisión"));message.setVisibility(VISIBLE);}
            public void onContentAllowed(String input){
                if(closed||multiview!=null||!blocked)return;
                if(!ready)waitingForTuner();
                blocked=false;
                if(ready)tunerReady(false);
            }
            public void onTimeShiftStatusChanged(String input,int value){
                if(closed||timeShiftStatus==value)return;
                timeShiftStatus=value;
                if(value!=TvInputManager.TIME_SHIFT_STATUS_AVAILABLE){paused=false;shiftStart=shiftCurrent=0;}
                if(controls!=null)controls.moreOptionsChanged();
            }
            public void onTrackSelected(String input,int type,String id){if(!closed&&controls!=null)controls.tracksChanged();}
            public void onTracksChanged(String input,List<TvTrackInfo> tracks){if(closed||multiview!=null)return;VelaPlaybackPanel.restoreTv(getContext(),television,channel);if(controls!=null)controls.tracksChanged();int height=0;if(tracks!=null)for(TvTrackInfo track:tracks)if(track.getType()==TvTrackInfo.TYPE_VIDEO&&track.getVideoHeight()>0){height=track.getVideoHeight();break;}signalHeight=height;badge.resolution(height);}
        };
        television.setCallback(tunerEvents);
        television.setTimeShiftPositionCallback(new TvView.TimeShiftPositionCallback(){public void onTimeShiftStartPositionChanged(String input,long value){shiftStart=value;}public void onTimeShiftCurrentPositionChanged(String input,long value){shiftCurrent=value;}});tune(selected);requestFocus();main.postDelayed(minute,60000-System.currentTimeMillis()%60000);
    }
    private LiveTvData.Channel pendingChannel;
    private long channelPressAt;
    private final Runnable finishZap=()->{
        LiveTvData.Channel target=pendingChannel;
        pendingChannel=null;
        if(!closed&&target!=null&&!target.id.equals(channel.id))tune(target);
    };
    private void zap(int direction){
        if(channels.isEmpty())return;
        int index=channels.indexOf(pendingChannel!=null?pendingChannel:channel);
        if(index<0)index=direction>0?-1:0;
        pendingChannel=channels.get((index+direction+channels.size())%channels.size());
        main.removeCallbacks(finishZap);
        long now=android.os.SystemClock.elapsedRealtime();
        boolean rapid=channelPressAt>0&&now-channelPressAt<300;
        channelPressAt=now;
        if(rapid)main.postDelayed(finishZap,120);else finishZap.run();
    }
    private void controlTuner(int key){
        if(!ready||blocked||timeShiftStatus!=TvInputManager.TIME_SHIFT_STATUS_AVAILABLE)
            throw new IllegalStateException("Tuner unavailable");
        paused=VelaPlaybackPanel.tunerTransport(television,key,paused,shiftStart,shiftCurrent);
    }
    private void tune(LiveTvData.Channel next){if(closed)return;main.removeCallbacks(finishZap);pendingChannel=null;closeMultiview();if(controls!=null)controls.close();timeShiftStatus=TvInputManager.TIME_SHIFT_STATUS_UNSUPPORTED;paused=false;shiftStart=shiftCurrent=0;channel=next;choices=new VelaPlaybackPanel.ChannelChoices(getContext(),"antenna",next);historyNotified=false;VelaWorkspace.prefs(getContext(),"lite_tv").edit().putString("selected",next.identity).putString("selected_alias",next.alias).apply();ready=false;failed=false;blocked=false;guideReadAt=-1;programmes=Collections.emptyMap();main.removeCallbacks(timeout);main.removeCallbacks(hideInfo);main.removeCallbacks(hideBadge);message.setText(t("Tuning…","Sintonizando…"));message.setVisibility(VISIBLE);signalHeight=0;interruptions=0;badge.reset(false);badge.setVisibility(VISIBLE);showInfo();cancelRecovery();weakSignal=false;retried=false;startTuner();load();}
    private void intro(){if(!historyNotified){historyNotified=true;VelaRecentActivity.channel(getContext(),LiteChannelPersonal.key(channel,allChannels),channel.name,"antenna");new TvPersonalization(getContext(),"antenna").played(LiteChannelPersonal.key(channel,allChannels),channel.name);}badge.setVisibility(VISIBLE);showInfo();main.removeCallbacks(hideBadge);main.postDelayed(hideBadge,VelaPlayerUi.INTRO_MS);}
    private void showInfo(){infoShown=!pickerShown&&controls==null;if(infoShown)info.present();else info.setVisibility(GONE);main.removeCallbacks(hideInfo);if(ready&&!failed&&!blocked)main.postDelayed(hideInfo,VelaPlayerUi.INFO_MS);}
    private void failure(String reason){cancelRecovery();ready=false;failed=true;showInfo();badge.setVisibility(GONE);message.setText(reason+"\n"+t("OK · Retry     Hold OK · Open television     Back · Guide","OK · Reintentar     Mantener OK · Abrir televisión     Atrás · Guía"));message.setVisibility(VISIBLE);}
    private void load(){
        if(closed)return;
        int token=++generation;
        if(cancellation!=null)cancellation.cancel();
        if(job!=null)job.cancel(true);
        cancellation=new CancellationSignal();
        CancellationSignal signal=cancellation;
        List<LiveTvData.Channel> page=new ArrayList<>(7);
        page.add(channel);
        if(pickerShown)for(int i=pickerPage*6;i<Math.min(pickerValues.size(),pickerPage*6+6);i++){
            LiveTvData.Channel item=pickerValues.get(i);
            if(!item.id.equals(channel.id))page.add(item);
        }
        VelaAutoTune.GuideRead switches=new VelaAutoTune.GuideRead(getContext(),"antenna");
        long now=System.currentTimeMillis()/1000;
        job=worker.submit(()->{
            Map<String,List<LiveTvData.Programme>> values=null;
            try{values=nowNext(source.programmes(page,now,now+24*3600,signal),page,now);}
            catch(Exception unavailable){/* Keep the current channel's valid pair on a transient read failure. */}
            if(signal.isCanceled()||Thread.currentThread().isInterrupted())return;
            Map<String,List<LiveTvData.Programme>> result=values;
            main.post(()->{
                if(closed||token!=generation)return;
                if(result!=null){
                    switches.apply("antenna",result,allChannels);
                    programmes=result;
                    guideReadAt=SystemClock.elapsedRealtime();
                    updateInfo();
                    if(pickerShown)drawPicker(Collections.emptyMap());
                }
                updates.check(source,allChannels,()->{if(!closed){logos.clear();load();}});
            });
            Map<String,Bitmap> artwork=new HashMap<>();
            for(LiveTvData.Channel c:page){
                if(signal.isCanceled()||Thread.currentThread().isInterrupted())return;
                Bitmap b=logos.read(c);
                if(b!=null)artwork.put(c.id,b);
            }
            if(!artwork.isEmpty())main.post(()->{
                if(closed||token!=generation)return;
                applyLogo(artwork);
                if(pickerShown)drawPicker(artwork);
            });
        });
        updateInfo();
    }
    private void updateInfo(){
        long now=System.currentTimeMillis()/1000;
        if(currentLogo==null||!channel.id.equals(currentLogo.getTag())){
            if(currentLogo!=null){currentLogo.clear();logoViews.remove(currentLogo);}
            currentLogo=new Logo(getContext(),channel);currentLogo.setTag(channel.id);
            info.logo(currentLogo);logoViews.add(currentLogo);info.artAvailable(false);
        }
        info.channelName((favourites.has(channel,allChannels)?"★ ":"")+channel.name);
        LiveTvData.Programme on=current(programmes,channel,now);
        LiveTvData.Programme after=next(programmes,channel,now);
        info.bind(on,after,null,now);
        VelaPlayerUi.alignTick(main,minute,on,after);
        if(sleep.updateProgramme(channel.id,on)&&controls!=null)controls.moreOptionsChanged();
    }
    private void applyLogo(Map<String,Bitmap> artwork){
        Bitmap logo=artwork.get(channel.id);
        if(logo!=null){currentLogo.bitmap(logo);info.artAvailable(true);}
    }
    void trimMemory(){logos.cache.evictAll();}
    private void openPicker(){logos.cache.resize(512*1024);badge.setVisibility(GONE);pickerShown=true;pickerValues=pickerValues();pickerPage=Math.max(0,pickerValues.indexOf(channel))/6;picker.setVisibility(VISIBLE);info.setVisibility(GONE);main.removeCallbacks(hideInfo);drawPicker(Collections.emptyMap());load();}
    private void closePicker(){
        selectPress.cancel();pickerShown=false;pickingMultiview=false;picker.setVisibility(GONE);clearPicker();logos.cache.resize(96*1024);pickerValues=Collections.emptyList();
        if(multiview!=null){multiview.focusChannel();return;}
        if(ready&&!failed&&!blocked)dismissInfo();else showInfo();
        requestFocus();
    }
    private void clearPicker(){pickerSignature="";for(Iterator<Logo> it=logoViews.iterator();it.hasNext();){Logo logo=it.next();if(logo.getParent()!=info){logo.clear();it.remove();}}pickerRows.clear();picker.removeAllViews();}
    private void drawPicker(Map<String,Bitmap> artwork){String signature=pickerPage+":"+pickerFavorites+":"+pickerRecent+":"+pickingMultiview;for(int i=pickerPage*6;i<Math.min(pickerValues.size(),pickerPage*6+6);i++){LiveTvData.Channel item=pickerValues.get(i);signature+=":"+item.id+":"+favourites.has(item,allChannels)+":"+item.id.equals(channel.id);}if(signature.equals(pickerSignature)&&picker.getChildCount()>0){updatePickerRows(artwork);return;}String focused="",tab="";int oldRow=0;View before=picker.findFocus();if(!pickerFocusRows&&before!=null&&before.getTag() instanceof String&&((String)before.getTag()).startsWith("@"))tab=(String)before.getTag();for(int i=0;i<pickerRows.size();i++)if(pickerRows.get(i).hasFocus()){focused=(String)pickerRows.get(i).getTag();oldRow=i;}clearPicker();pickerSignature=signature;Context c=getContext();put(picker,text(c,pickingMultiview?L10n.text("Add channel"):t("Channels","Canales"),34,VelaTheme.WHITE),42,30,280,52);if(!pickingMultiview){TextView last=button(c,t("Previous channel","Canal anterior"),()->{closePicker();previousChannel();});put(picker,last,322,32,318,48);VelaPlayerUi.control(last,false,true);last.setOnFocusChangeListener((v,f)->VelaPlayerUi.control(last,false,true));}TextView listTab=button(c,t("List","Lista"),()->filterPicker(false)),favTab=button(c,"★ "+t("Favourites","Favoritos"),()->filterPicker(true));listTab.setTag("@list");favTab.setTag("@favorites");put(picker,listTab,32,92,188,50);put(picker,favTab,230,92,200,50);TextView recentTab=button(c,t("Recent","Recientes"),()->{pickerRecent=true;pickerFavorites=false;refreshPicker();});recentTab.setTag("@recent");put(picker,recentTab,440,92,200,50);for(TextView tabView:new TextView[]{listTab,favTab,recentTab}){boolean selectedTab=tabView==listTab?!pickerFavorites&&!pickerRecent:tabView==favTab?pickerFavorites:pickerRecent;VelaPlayerUi.tab(tabView,selectedTab);tabView.setOnFocusChangeListener((v,f)->VelaPlayerUi.tab(tabView,selectedTab));}put(picker,text(c,pickingMultiview?L10n.text("OK · Add channel     Back · Cancel"):t("OK · Watch    Hold OK ★    Back · Close","OK · Ver    Mantener OK ★    Atrás · Cerrar"),17,VelaTheme.MUTED),32,950,622,34);View target=null;long now=System.currentTimeMillis()/1000;
        for(int i=pickerPage*6;i<Math.min(pickerValues.size(),pickerPage*6+6);i++){LiveTvData.Channel item=pickerValues.get(i);int row=i-pickerPage*6;FrameLayout card=new FrameLayout(c);card.setFocusable(true);card.setFocusableInTouchMode(true);card.setDefaultFocusHighlightEnabled(false);card.setTag(item.id);card.setBackground(VelaPlayerUi.row(c,false));Logo logo=new Logo(c,item);logo.plated();logo.bitmap(artwork.get(item.id));put(card,logo,26,24,72,72);logoViews.add(logo);TextView name=text(c,(favourites.has(item,allChannels)?"★ ":"")+item.name,22,VelaTheme.WHITE);name.setTag("name");name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,18);put(card,name,118,17,288,31);TextView state=text(c,item.id.equals(channel.id)?"●":"",18,VelaTheme.WHITE);state.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);put(card,state,4,44,16,32);state.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,12);LiveTvData.Programme p=current(programmes,item,now);TextView show=text(c,p==null?t("No programme information","Sin programación"):p.title,19,VelaTheme.SECONDARY);show.setTag("show");show.setTypeface(Ui.displaySemibold);show.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,23);show.setTextColor(VelaTheme.WHITE);put(card,show,118,52,498,40);TextView left=text(c,p==null?"":LiveTvActivity.remainingText(p.remainingMinutes(now)),17,VelaTheme.SECONDARY);left.setTag("left");left.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);put(card,left,418,17,198,31);Progress bar=new Progress(c);bar.setTag("progress");bar.value(p==null?0:p.progress(now));put(card,bar,118,106,498,4);bar.setVisibility(INVISIBLE);put(picker,card,24,160+row*128,648,120);pickerRows.add(card);card.setContentDescription((item.id.equals(channel.id)?L10n.text("Watching")+" · ":"")+name.getText()+" · "+show.getText()+" · "+left.getText());card.setOnFocusChangeListener((v,f)->{card.setBackground(VelaPlayerUi.row(c,f));bar.onLight(f);bar.setVisibility(f&&left.length()>0?VISIBLE:INVISIBLE);state.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);name.setTextColor(f?0xFF404143:VelaTheme.SECONDARY);show.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);left.setTextColor(f?0xFF48494A:VelaTheme.SECONDARY);});card.setOnClickListener(v->choosePickerChannel(item));card.setOnLongClickListener(v->{if(!pickingMultiview)channelOptions(item);return true;});TvRemotePress press=new TvRemotePress(card,card::performClick,card::performLongClick);card.setOnKeyListener((v,k,e)->{if(press.key(e))return true;if(e.getAction()!=0)return false;if(k==KeyEvent.KEYCODE_DPAD_UP&&row==0&&pickerPage>0){pickerPage--;drawPicker(Collections.emptyMap());pickerRows.get(pickerRows.size()-1).requestFocus();load();return true;}if(k==KeyEvent.KEYCODE_DPAD_DOWN&&row==5&&(pickerPage+1)*6<pickerValues.size()){pickerPage++;drawPicker(Collections.emptyMap());pickerRows.get(0).requestFocus();load();return true;}if(k==KeyEvent.KEYCODE_DPAD_LEFT){closePicker();return true;}return false;});if(item.id.equals(focused)||focused.isEmpty()&&item.id.equals(channel.id))target=card;}
        TextView count=text(c,pickerValues.isEmpty()?(pickerFavorites?t("No favourites yet","Aún no tienes favoritos"):L10n.text("No channels in this selection.")):(pickerPage*6+1)+"–"+Math.min(pickerValues.size(),pickerPage*6+6)+" / "+pickerValues.size(),17,VelaTheme.MUTED);put(picker,count,32,1000,610,26);if(target==null&&!pickerRows.isEmpty())target=pickerRows.get(Math.min(oldRow,pickerRows.size()-1));if(tab.equals("@list"))listTab.requestFocus();else if(tab.equals("@favorites"))favTab.requestFocus();else if(tab.equals("@recent"))recentTab.requestFocus();else if(target!=null)target.requestFocus();else (pickerRecent?recentTab:pickerFavorites?favTab:listTab).requestFocus();}
    private void updatePickerRows(Map<String,Bitmap> artwork){long now=System.currentTimeMillis()/1000;for(int i=0;i<pickerRows.size();i++){View row=pickerRows.get(i);LiveTvData.Channel item=pickerValues.get(pickerPage*6+i);LiveTvData.Programme p=current(programmes,item,now);((TextView)row.findViewWithTag("show")).setText(p==null?t("No programme information","Sin programación"):p.title);((TextView)row.findViewWithTag("left")).setText(p==null?"":LiveTvActivity.remainingText(p.remainingMinutes(now)));Progress bar=(Progress)row.findViewWithTag("progress");bar.value(p==null?0:p.progress(now));bar.setVisibility(p!=null&&row.hasFocus()?VISIBLE:INVISIBLE);if(artwork.containsKey(item.id))((Logo)((FrameLayout)row).getChildAt(0)).bitmap(artwork.get(item.id));}}
    private List<LiveTvData.Channel> pickerValues(){
        List<LiveTvData.Channel> values;
        if(pickerRecent)values=LiteChannelPersonal.recent(getContext(),allChannels);
        else if(pickerFavorites){
            values=new ArrayList<>();
            for(LiveTvData.Channel item:channels)if(favourites.has(item,allChannels))values.add(item);
            LiteChannelPersonal.sort(getContext(),values,allChannels);
        }else values=channels;
        if(!pickingMultiview)return values;
        List<LiveTvData.Channel> eligible=new ArrayList<>(values);
        eligible.removeIf(item->!VelaMultiviewAntenna.compatible(channel,item)||alreadyInMultiview(item));
        return eligible;
    }
    private boolean alreadyInMultiview(LiveTvData.Channel candidate){
        return multiview==null?candidate.id.equals(channel.id):multiview.contains(candidate);
    }
    private void filterPicker(boolean value){if(pickerFavorites==value&&!pickerRecent)return;pickerRecent=false;pickerFavorites=value;pickerValues=pickerValues();pickerPage=Math.max(0,pickerValues.indexOf(channel))/6;pickerFocusRows=true;drawPicker(Collections.emptyMap());pickerFocusRows=false;load();}
    private void refreshPicker(){pickerValues=pickerValues();pickerPage=Math.max(0,pickerValues.indexOf(channel))/6;pickerFocusRows=true;drawPicker(Collections.emptyMap());pickerFocusRows=false;load();}
    private void previousChannel(){for(LiveTvData.Channel c:LiteChannelPersonal.recent(getContext(),allChannels))if(!c.id.equals(channel.id)){tune(c);return;}Toast.makeText(getContext(),t("No previous channel","No hay canal anterior"),Toast.LENGTH_SHORT).show();}
    private void toggleFavorite(LiveTvData.Channel item){favourites.toggle(item,allChannels);Toast.makeText(getContext(),favourites.has(item,allChannels)?t("Added to favourites","Añadido a favoritos"):t("Removed from favourites","Quitado de favoritos"),Toast.LENGTH_SHORT).show();if(pickerShown){pickerValues=pickerValues();pickerPage=Math.min(pickerPage,Math.max(0,(pickerValues.size()-1)/6));drawPicker(Collections.emptyMap());}load();}
    private void dismissInfo(){infoShown=false;main.removeCallbacks(hideInfo);info.setVisibility(GONE);}
    private void selectClick(){if(blocked)host.nativeTv(channel);else if(failed)tune(channel);else if(infoShown){infoShown=false;main.removeCallbacks(hideInfo);info.setVisibility(GONE);}else showInfo();}
    boolean remote(KeyEvent e){int key=e.getKeyCode();
        if(pendingChannel!=null&&e.getAction()==KeyEvent.ACTION_DOWN&&key!=KeyEvent.KEYCODE_CHANNEL_UP&&key!=KeyEvent.KEYCODE_CHANNEL_DOWN){
            main.removeCallbacks(finishZap);
            if(key==KeyEvent.KEYCODE_BACK)pendingChannel=null;else finishZap.run();
        }
        if(key==controlsKey){if(e.getAction()==KeyEvent.ACTION_UP)controlsKey=-1;return true;}if(controls!=null)return controls.remote(e);if(multiview!=null&&!pickerShown)return multiview.key(e);if(key==KeyEvent.KEYCODE_MENU){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){if(pickingMultiview)closePicker();else openControls();}return true;}
        if(VelaPlaybackPanel.transportKey(key)&&ready&&!blocked&&timeShiftStatus==TvInputManager.TIME_SHIFT_STATUS_AVAILABLE){
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){
                try{controlTuner(key);showInfo();}
                catch(RuntimeException unavailable){VelaPlaybackPanel.transportUnavailable(getContext());}
            }
            return true;
        }
        if(pickerShown){if(key==KeyEvent.KEYCODE_BACK&&e.getAction()==KeyEvent.ACTION_UP){closePicker();return true;}return key==KeyEvent.KEYCODE_BACK;}
        if(selectPress.key(e))return true;
        if(key==KeyEvent.KEYCODE_BACK){if(e.getAction()==KeyEvent.ACTION_UP){if(infoShown&&ready&&!failed&&!blocked)dismissInfo();else host.exit();}return true;}
        if(e.getAction()==KeyEvent.ACTION_DOWN){if(key==KeyEvent.KEYCODE_DPAD_RIGHT){openPicker();return true;}if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){openPicker();int index=pickerValues.indexOf(channel)+(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);if(index>=0&&index<pickerValues.size()){pickerPage=index/6;drawPicker(Collections.emptyMap());for(View row:pickerRows)if(pickerValues.get(index).id.equals(row.getTag()))row.requestFocus();load();}return true;}if(key==KeyEvent.KEYCODE_LAST_CHANNEL){if(e.getRepeatCount()==0)previousChannel();return true;}if(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN){if(e.getRepeatCount()==0)zap(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1);return true;}if(key==KeyEvent.KEYCODE_DPAD_LEFT){if(e.getRepeatCount()==0){if(infoShown){controlsKey=key;openControls();}else showInfo();}return true;}}return key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN||key==KeyEvent.KEYCODE_LAST_CHANNEL;
    }
    public void close(){sleep.close();if(controls!=null)controls.close();selectPress.cancel();if(closed)return;closed=true;updates.close();closeMultiview();generation++;main.removeCallbacksAndMessages(null);if(cancellation!=null)cancellation.cancel();if(job!=null)job.cancel(true);worker.shutdownNow();television.setCallback(null);television.reset();for(Logo v:logoViews)v.clear();logoViews.clear();logos.close();programmes=Collections.emptyMap();channels.clear();allChannels.clear();removeAllViews();}
    private void channelOptions(LiveTvData.Channel ch){LiveTvData.Programme p=current(programmes,ch,System.currentTimeMillis()/1000);if(getContext() instanceof VelaHub.Owner)((VelaHub.Owner)getContext()).channelOptions(ch.name,()->toggleFavorite(ch),p==null?null:new VelaShows.Airing(p.title,ch.name,p.start,p.end,"",p.description,p.image,ch.logo,LiteToolsData.ANTENNA,ch.identity));else toggleFavorite(ch);}
    private void openControls(){if(pickerShown)closePicker();badge.setVisibility(GONE);infoShown=false;info.setVisibility(GONE);main.removeCallbacks(hideInfo);controls=new VelaPlaybackTray(getContext(),channel.name,info.title.getText(),currentLogo==null?null:currentLogo.image.getDrawable(),()->{List<VelaPlaybackPanel.Item> items=new ArrayList<>();
        if(canStartMultiview())items.add(new VelaPlaybackPanel.Item(L10n.text("Multiview"),L10n.text("Watch channels from this antenna input"),()->{
            if(controls!=null)controls.close();pickMultiviewChannel();
        }));
        LiveTvData.Programme on=current(programmes,channel,System.currentTimeMillis()/1000);VelaPlaybackPanel.tvItems(getContext(),television,channel,items);if(timeShiftStatus==TvInputManager.TIME_SHIFT_STATUS_AVAILABLE){items.add(new VelaPlaybackPanel.Item(paused?L10n.text("Resume"):L10n.text("Pause live TV"),L10n.text("Tuner buffer"),()->controlTuner(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)));items.add(new VelaPlaybackPanel.Item(L10n.text("Rewind 30 seconds"),"",()->controlTuner(KeyEvent.KEYCODE_MEDIA_REWIND)));items.add(new VelaPlaybackPanel.Item(L10n.text("Return to live"),"",()->controlTuner(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)));}else items.add(new VelaPlaybackPanel.Item(L10n.text("Antenna pause unavailable"),L10n.text("The manufacturer does not offer this feature to Vela."),null));items.add(VelaPlaybackPanel.tunerSignal(television,interruptions));int aspect=choices.picture();VelaPlaybackPanel.pictureItems(items,true,aspect,next->{choices.setPicture(next);television.setScaleX(next==0?1:1.08f);television.setScaleY(next==0?1:1.08f);});items.add(new VelaPlaybackPanel.Item(L10n.text("Audio delay"),L10n.text("Use your television's sound settings."),null));sleep.updateProgramme(channel.id,on);sleep.items(items);return items;},()->{controls=null;controlsKey=-1;requestFocus();if(!closed)showInfo();});addView(controls,new LayoutParams(-1,-1));}
    private boolean canStartMultiview(){
        if(!ready||failed||blocked||failedMultiviewInput.equals(channel.inputId)||
                VelaMultiviewAntenna.capacity(getContext(),channel)<2)return false;
        for(LiveTvData.Channel other:channels)
            if(!other.id.equals(channel.id)&&VelaMultiviewAntenna.compatible(channel,other))return true;
        return false;
    }

    private void pickMultiviewChannel(){
        if(multiview==null?!canStartMultiview():multiview.full())return;
        pickerRecent=false;pickerFavorites=false;pickingMultiview=true;openPicker();
    }

    private void choosePickerChannel(LiveTvData.Channel item){
        if(!pickingMultiview){
            closePicker();
            if(!item.id.equals(channel.id))tune(item);
            return;
        }
        if(!VelaMultiviewAntenna.compatible(channel,item)||alreadyInMultiview(item))return;
        closePicker();
        if(multiview!=null){multiview.add(item);multiview.focusChannel();return;}
        int capacity=VelaMultiviewAntenna.capacity(getContext(),channel);
        if(capacity<2)return;
        Context context=getContext();
        sleep.close();cancelRecovery();main.removeCallbacks(hideInfo);main.removeCallbacks(hideBadge);
        multiview=new VelaMultiview(context,new VelaMultiview.Host(){
            public void pickChannel(){pickMultiviewChannel();}
            public void singleChannel(LiveTvData.Channel channel){tune(channel);}
            public void antennaInterrupted(LiveTvData.Channel channel){
                failedMultiviewInput=channel.inputId;
                Toast.makeText(context,L10n.text("Antenna multiview was interrupted. Returning to one channel."),Toast.LENGTH_LONG).show();
                singleChannel(channel);
            }
        },capacity,(candidate,primary,listener)->new VelaMultiviewAntenna(context,candidate,listener),candidate->candidate.id);
        television.setStreamVolume(0f);television.reset();television.setVisibility(INVISIBLE);
        info.setVisibility(GONE);message.setVisibility(GONE);badge.setVisibility(GONE);
        addView(multiview,1,new LayoutParams(-1,-1));
        multiview.startAudio();multiview.add(channel);multiview.add(item);multiview.focusChannel();
    }

    private void closeMultiview(){
        if(multiview==null)return;
        multiview.close();removeView(multiview);multiview=null;
        if(!closed)television.setVisibility(VISIBLE);
    }

    private float pixelScale=1;
    private android.graphics.drawable.GradientDrawable plate(int color,int radius){return LiteTvUi.plate(color,Math.round(radius*pixelScale));}
    /** Pixel-sized controls avoid a transformed overlay being clipped beside the native TvView in 4K. */
    private final class CanvasStage extends FrameLayout {
        private final WeakHashMap<View,Geometry> geometry=new WeakHashMap<>();
        CanvasStage(Context c){super(c);}
        protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w),height=MeasureSpec.getSize(h);if(width<=0||height<=0){setMeasuredDimension(width,height);return;}float scale=Math.min(width/1920f,height/1080f),ratio=scale/pixelScale;pixelScale=scale;resize(overlay,ratio);setMeasuredDimension(width,height);overlay.measure(MeasureSpec.makeMeasureSpec(Math.round(1920*scale),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(1080*scale),MeasureSpec.EXACTLY));}
        private void resize(ViewGroup parent,float ratio){for(int i=0;i<parent.getChildCount();i++){View v=parent.getChildAt(i);Geometry g=geometry.get(v);if(g==null){g=new Geometry(v);geometry.put(v,g);}g.apply(v,pixelScale);if(ratio!=1&&v.getBackground() instanceof android.graphics.drawable.GradientDrawable){android.graphics.drawable.GradientDrawable d=(android.graphics.drawable.GradientDrawable)v.getBackground();d.setCornerRadius(d.getCornerRadius()*ratio);}if(v instanceof ViewGroup&&!(v instanceof VelaPlayerUi.Information))resize((ViewGroup)v,ratio);}}
        protected void onLayout(boolean changed,int l,int t,int r,int b){int w=overlay.getMeasuredWidth(),h=overlay.getMeasuredHeight(),x=(getWidth()-w)/2,y=(getHeight()-h)/2;overlay.layout(x,y,x+w,y+h);}
    }
    /** Weak keys let page controls disappear after removal; values contain no View references. */
    private static final class Geometry {
        int width,height,left,top,lastWidth,lastHeight,lastLeft,lastTop;final float font;
        Geometry(View v){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();width=lastWidth=p.width;height=lastHeight=p.height;left=lastLeft=p.leftMargin;top=lastTop=p.topMargin;font=v instanceof TextView?((TextView)v).getTextSize():0;}
        void apply(View v,float scale){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();if(p.width!=lastWidth)width=p.width;if(p.height!=lastHeight)height=p.height;if(p.leftMargin!=lastLeft)left=p.leftMargin;if(p.topMargin!=lastTop)top=p.topMargin;int w=width<0?width:Math.round(width*scale),h=height<0?height:Math.round(height*scale),x=Math.round(left*scale),y=Math.round(top*scale);if(p.width!=w||p.height!=h||p.leftMargin!=x||p.topMargin!=y){p.width=w;p.height=h;p.leftMargin=x;p.topMargin=y;v.setLayoutParams(p);}lastWidth=w;lastHeight=h;lastLeft=x;lastTop=y;if(font>0&&Math.abs(((TextView)v).getTextSize()-font*scale)>.1f)((TextView)v).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,font*scale);}
    }

}
