package tv.vela.launcher;

import android.content.*;
import android.graphics.Color;
import android.media.*;
import android.media.tv.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Supplier;

/** Disposable native control centre above the one existing decoder. */
final class VelaPlaybackPanel extends FrameLayout {
    static boolean transportKey(int key){
        return key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY||
            key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_REWIND||
            key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD;
    }

    /** The tuner publishes absolute times. A zero or unknown position must never become a seek. */
    static boolean tunerTransport(TvView tuner,int key,boolean paused,long start,long current){
        if(key==KeyEvent.KEYCODE_MEDIA_REWIND){
            if(start<=0||current<start)throw new IllegalStateException("Tuner position unavailable");
            tuner.timeShiftSeekTo(Math.max(start,current-30_000L));
            return paused;
        }
        if(key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){
            tuner.timeShiftSeekTo(System.currentTimeMillis());
            tuner.timeShiftResume();
            return false;
        }
        boolean pause=key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE&&!paused;
        if(pause!=paused){
            if(pause)tuner.timeShiftPause();else tuner.timeShiftResume();
        }
        return pause;
    }

    static void transportUnavailable(Context context){
        Toast.makeText(context,L10n.text("This option is unavailable for the current signal."),Toast.LENGTH_SHORT).show();
    }

    enum Group {
        AUDIO("Audio"), SUBTITLES("Subtitles"), PICTURE("Picture"), MORE("More");
        final String label;Group(String label){this.label=label;}
    }
    static final class Item {
        final String title,detail,choiceId;final Runnable action;final Group group;final boolean selected;
        final long refreshAt;final Supplier<Item> updated;
        Item(String title,String detail,Runnable action){this(Group.MORE,title,detail,false,title,action,0,null);}
        Item(String title,String detail,Runnable action,long refreshAt,Supplier<Item> updated){
            this(Group.MORE,title,detail,false,title,action,refreshAt,updated);
        }
        Item(Group group,String title,boolean selected,Runnable action){this(group,title,selected,title,action);}
        Item(Group group,String title,boolean selected,String choiceId,Runnable action){this(group,title,"",selected,choiceId,action,0,null);}
        private Item(Group group,String title,String detail,boolean selected,String choiceId,Runnable action,long refreshAt,Supplier<Item> updated){
            this.choiceId=choiceId;this.refreshAt=refreshAt;this.updated=updated;
            this.group=group;this.title=title;this.detail=detail;this.selected=selected;this.action=action;
        }
    }
    static void pictureItems(List<Item> items,boolean tuner,int mode,java.util.function.IntConsumer choose){
        String[] labels=tuner?new String[]{"Original","Zoomed"}:new String[]{"Original · Fit","Fill · Crop","Stretch"};
        for(int i=0;i<labels.length;i++){final int index=i;items.add(new Item(Group.PICTURE,L10n.text(labels[i]),i==mode,()->choose.accept(index)));}
    }
    interface Model {List<Item> items();}
    private final Context context;private final Model model;private final Runnable exit;private final LinearLayout list;private final List<View> buttons=new ArrayList<>();private boolean closed;
    VelaPlaybackPanel(Context c,String channel,Model m,Runnable close){this(c,channel,m,close,L10n.text("Playback controls"),L10n.text("Back · Return to programme"));}
    VelaPlaybackPanel(Context c,String channel,Model m,Runnable close,String heading,String footer){
        super(c);context=c;model=m;exit=close;setBackgroundColor(0x24090A0D);
        VelaReading.Stage stage=new VelaReading.Stage(c,1920,1080);
        addView(stage,new LayoutParams(-1,-1));
        FrameLayout canvas=new FrameLayout(c);stage.addView(canvas);
        FrameLayout panel=new FrameLayout(c);
        panel.setBackground(VelaPlayerUi.wing());put(canvas,panel,1162,0,758,1080);
        int cue=VelaTheme.cue(VelaReading.accent(c));
        TextView title=text(heading,40),subtitle=text(channel,22);
        title.setTypeface(Ui.displaySemibold);
        put(panel,title,54,46,646,74);
        subtitle.setTextColor(cue);
        put(panel,subtitle,54,122,646,40);
        View rule=new View(c);rule.setBackgroundColor(VelaTheme.LINE);put(panel,rule,54,180,646,1);
        ScrollView scroll=new ScrollView(c);scroll.setVerticalScrollBarEnabled(false);
        list=new LinearLayout(c);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(0,0,0,20);
        scroll.addView(list,new ScrollView.LayoutParams(-1,-2));put(panel,scroll,32,198,690,748);
        TextView hint=text(footer,20);hint.setTextColor(VelaTheme.SECONDARY);
        put(panel,hint,54,976,646,44);
        refresh(0);
    }
    private TextView text(String s,int size){
        TextView v=new TextView(context);v.setText(s);VelaReading.textSize(v,size);
        v.setTextColor(VelaTheme.WHITE);v.setTypeface(Ui.medium);v.setGravity(Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false);v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }
    private void put(FrameLayout p,View v,int x,int y,int w,int h){LayoutParams lp=new LayoutParams(w,h);lp.leftMargin=x;lp.topMargin=y;p.addView(v,lp);}
    private long nextDetailUpdate;
    private final Runnable updateDetails=this::updateDetails;
    private void trackUpdate(Item item){
        if(item.updated!=null&&(nextDetailUpdate==0||item.refreshAt<nextDetailUpdate))nextDetailUpdate=item.refreshAt;
    }
    private void updateDetails(){
        long now=SystemClock.uptimeMillis();
        nextDetailUpdate=0;
        for(int i=0;i<list.getChildCount();i++){
            Row row=(Row)list.getChildAt(i);
            if(row.item.updated!=null&&row.item.refreshAt<=now)row.bind(row.item.updated.get());
            trackUpdate(row.item);
        }
        scheduleDetailUpdate();
    }
    private void scheduleDetailUpdate(){
        removeCallbacks(updateDetails);
        if(nextDetailUpdate!=0&&!closed&&isAttachedToWindow()&&hasWindowFocus()&&hasFocus()&&isShown())
            getHandler().postAtTime(updateDetails,nextDetailUpdate);
    }
    @Override public void requestChildFocus(View child,View focused){super.requestChildFocus(child,focused);scheduleDetailUpdate();}
    @Override public void clearChildFocus(View child){super.clearChildFocus(child);removeCallbacks(updateDetails);}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);scheduleDetailUpdate();}
    @Override public void onVisibilityAggregated(boolean visible){super.onVisibilityAggregated(visible);if(visible)scheduleDetailUpdate();else removeCallbacks(updateDetails);}
    @Override protected void onDetachedFromWindow(){removeCallbacks(updateDetails);super.onDetachedFromWindow();}
    void refreshOptions(){
        View focused=findFocus();
        refresh(buttons.indexOf(focused),focused instanceof Row?(Row)focused:null);
    }
    private Row insertRow(int index){
        Row row=new Row();
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=4;
        list.addView(row,index,lp);
        return row;
    }
    private void refresh(int selected){refresh(selected,null);}
    private void refresh(int selected,Row focused){
        nextDetailUpdate=0;
        List<Item> items=model.items();
        // Keep the focused view attached so a held OK reaches the same action on key-up.
        if(focused!=null){
            for(int i=0;i<items.size();i++){
                Item item=items.get(i);
                if(item.action==null||!item.title.equals(focused.item.title))continue;
                int old=list.indexOfChild(focused);
                if(old>i)list.removeViews(i,old-i);
                for(int index=old;index<i;index++)insertRow(index);
                break;
            }
        }
        buttons.clear();
        for(int i=0;i<items.size();i++){
            Row row=i<list.getChildCount()?(Row)list.getChildAt(i):insertRow(i);
            boolean retained=row==focused&&row.item.title.equals(items.get(i).title);
            row.bind(items.get(i));trackUpdate(row.item);
            if(row.item.action!=null){
                if(retained)selected=buttons.size();
                buttons.add(row);
            }
        }
        while(list.getChildCount()>items.size())list.removeViewAt(list.getChildCount()-1);
        if(selected>=0&&!buttons.isEmpty())buttons.get(Math.min(selected,buttons.size()-1)).requestFocus();
        scheduleDetailUpdate();
    }
    private final class Row extends TextView {
        Item item;
        Row(){super(context);VelaReading.textSize(this,22);setTextColor(VelaTheme.WHITE);setTypeface(Ui.medium);setGravity(Gravity.CENTER_VERTICAL);setIncludeFontPadding(false);setPadding(22,18,22,18);setMinHeight((int)(78*VelaReading.scale(context)));setDefaultFocusHighlightEnabled(false);setOnFocusChangeListener((v,f)->style());setOnClickListener(v->{Item chosen=item;if(chosen==null||chosen.action==null)return;int at=buttons.indexOf(this);try{chosen.action.run();}catch(RuntimeException unavailable){Toast.makeText(context,L10n.text("This option is unavailable for the current signal."),Toast.LENGTH_SHORT).show();}if(!closed)refresh(at);});}
        void bind(Item value){
            boolean sameTitle=item!=null&&item.title.equals(value.title);
            if(isPressed()&&!sameTitle){cancelPendingInputEvents();setPressed(false);}
            boolean changed=!sameTitle||!item.detail.equals(value.detail)||item.selected!=value.selected;
            item=value;
            setFocusable(value.action!=null);setFocusableInTouchMode(value.action!=null);setClickable(value.action!=null);
            if(changed)style();
        }
        private void style(){
            if(item==null)return;
            int accent=VelaReading.accent(context);
            VelaTheme.rowText(this,item.title,item.detail,hasFocus());
            if(item.selected&&!hasFocus()){
                int cue=VelaTheme.cue(accent);
                setTextColor(cue);
                setBackground(VelaTheme.shape(VelaTheme.tint(cue,32),VelaTheme.CONTROL_RADIUS));
            }else setBackground(VelaTheme.row(hasFocus(),accent));
        }
    }
    boolean remote(KeyEvent e){int k=e.getKeyCode();if(k==KeyEvent.KEYCODE_MENU){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)close();return true;}if(k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_DPAD_LEFT){if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled())close();return true;}if(k==KeyEvent.KEYCODE_DPAD_DOWN||k==KeyEvent.KEYCODE_DPAD_UP){if(e.getAction()==KeyEvent.ACTION_DOWN&&!buttons.isEmpty()){int at=buttons.indexOf(findFocus());buttons.get(Math.max(0,Math.min(buttons.size()-1,at+(k==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)))).requestFocus();}return true;}return false;}
    void close(){if(closed)return;closed=true;removeCallbacks(updateDetails);buttons.clear();list.removeAllViews();if(getParent() instanceof ViewGroup)((ViewGroup)getParent()).removeView(this);exit.run();}
    static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"vela-playback");}
    static String key(String name,String field){return VelaGuideFix.key(name)+"-"+field;}
    /** Channel IDs are local to a playlist, account or tuner input. Keep the profile fixed for this tune. */
    static final class ChannelChoices {
        private final SharedPreferences saved;
        private final String prefix,name;
        private final boolean tuner;
        ChannelChoices(Context context,String source,LiveTvData.Channel channel){
            saved=prefs(context);name=channel.name;tuner=channel.antenna();
            prefix=tuner?tunerPrefix(channel):"iptv-"+LiveTvData.hash(source+"\n"+channel.id)+"-";
        }
        String track(String field){
            String value=saved.getString(prefix+field,null);
            if(value!=null)return value;
            value=saved.getString(key(name,field),"");
            if(value.equals("off")||value.startsWith("lang:")||value.startsWith("iptv2|")){
                saveTrack(field,value);
                return value;
            }
            return "";
        }
        void saveTrack(String field,String value){saved.edit().putString(prefix+field,value).apply();}
        int picture(){
            int value=saved.getInt(prefix+"aspect",-1);
            if(value<0){
                value=saved.getInt(key(name,"aspect"),-1);
                if(value<0)return 0;
                if(value>(tuner?1:2))value=0;
                setPicture(value);
            }
            return value;
        }
        void setPicture(int mode){saved.edit().putInt(prefix+"aspect",mode).apply();}
    }
    private static String tunerPrefix(LiveTvData.Channel channel){
        return "tuner-"+LiveTvData.hash(channel.inputId+"\n"+channel.id)+"-";
    }
    private static String tunerKey(LiveTvData.Channel channel,int type){
        return tunerPrefix(channel)+(type==TvTrackInfo.TYPE_AUDIO?"audio":"sub");
    }
    private static String language(TvTrackInfo track){
        return track.getLanguage()==null?"":track.getLanguage().toLowerCase(Locale.ROOT);
    }
    private static String description(TvTrackInfo track){
        return track.getDescription()==null?"":track.getDescription().toString();
    }
    private static String encodeTrack(TvTrackInfo track){
        return new org.json.JSONArray().put(track.getId()).put(language(track)).put(description(track)).toString();
    }
    private static TvTrackInfo findTunerTrack(List<TvTrackInfo> tracks,String value,boolean legacy){
        if(legacy){
            for(TvTrackInfo track:tracks)if(track.getId().equals(value))return track;
            return null;
        }
        try{
            org.json.JSONArray saved=new org.json.JSONArray(value);
            String id=saved.getString(0),language=saved.getString(1),label=saved.getString(2);
            TvTrackInfo match=null;int matches=0;
            for(TvTrackInfo track:tracks){
                if(!language.isEmpty()&&!language.equals(language(track)))continue;
                if(!label.isEmpty()&&!label.equals(description(track)))continue;
                if(id.equals(track.getId()))return track;
                if(!language.isEmpty()||!label.isEmpty()){match=track;matches++;}
            }
            return matches==1?match:null;
        }catch(org.json.JSONException invalid){return null;}
    }
    static Item tunerSignal(TvView tv,int interruptions){
        String detail="—";
        try{
            List<TvTrackInfo> tracks=tv.getTracks(TvTrackInfo.TYPE_VIDEO);
            String current=tv.getSelectedTrack(TvTrackInfo.TYPE_VIDEO);
            if(tracks!=null)for(TvTrackInfo track:tracks){
                if(current==null?tracks.size()!=1:!current.equals(track.getId()))continue;
                int width=track.getVideoWidth(),height=track.getVideoHeight();
                float rate=track.getVideoFrameRate();
                if(width>0&&height>0)detail=width+" × "+height;
                if(rate>0)detail+=String.format(Locale.ROOT," · %.2f fps",rate);
                break;
            }
        }catch(RuntimeException unavailable){/* Some TV inputs expose no video tracks. */}
        return new Item(L10n.text("Signal"),detail+" · "+L10n.text("Interruptions")+" "+interruptions,null);
    }
    static void tvItems(Context c,TvView tv,LiveTvData.Channel channel,List<Item> out){
        if(tv==null)return;
        for(int type:new int[]{TvTrackInfo.TYPE_AUDIO,TvTrackInfo.TYPE_SUBTITLE}){
            List<TvTrackInfo> tracks=tv.getTracks(type);
            if(tracks==null||tracks.isEmpty())continue;
            boolean subtitles=type==TvTrackInfo.TYPE_SUBTITLE;
            Group group=subtitles?Group.SUBTITLES:Group.AUDIO;
            String key=tunerKey(channel,type),selected=tv.getSelectedTrack(type);
            if(subtitles)out.add(new Item(group,L10n.text("Off"),selected==null,"disabled",()->{
                tv.setCaptionEnabled(false);tv.selectTrack(type,null);
                prefs(c).edit().putString(key,"off").apply();
            }));
            for(int i=0;i<tracks.size();i++){
                TvTrackInfo track=tracks.get(i);String title=description(track);
                if(title.isEmpty())title=Locale.forLanguageTag(language(track)).getDisplayLanguage(Ui.locale());
                if(title.isEmpty())title=L10n.text(group.label)+" "+(i+1);
                out.add(new Item(group,title,track.getId().equals(selected),"track:"+track.getId(),()->{
                    if(subtitles)tv.setCaptionEnabled(true);
                    tv.selectTrack(type,track.getId());
                    prefs(c).edit().putString(key,encodeTrack(track)).apply();
                }));
            }
        }
    }
    static void restoreTv(Context c,TvView tv,LiveTvData.Channel channel){
        SharedPreferences saved=prefs(c);
        for(int type:new int[]{TvTrackInfo.TYPE_AUDIO,TvTrackInfo.TYPE_SUBTITLE}){
            boolean subtitles=type==TvTrackInfo.TYPE_SUBTITLE;
            String key=tunerKey(channel,type),value=saved.getString(key,null);
            boolean legacy=value==null;
            if(legacy)value=saved.getString(key(channel.name,subtitles?"sub":"audio"),null);
            if(value==null)continue;
            String selected=tv.getSelectedTrack(type);
            if(subtitles&&value.equals("off")){
                tv.setCaptionEnabled(false);
                if(selected!=null)tv.selectTrack(type,null);
                if(legacy)saved.edit().putString(key,"off").apply();
                continue;
            }
            List<TvTrackInfo> tracks=tv.getTracks(type);
            if(tracks==null)continue;
            TvTrackInfo track=findTunerTrack(tracks,value,legacy);
            if(track==null)continue;
            if(subtitles)tv.setCaptionEnabled(true);
            if(!track.getId().equals(selected))tv.selectTrack(type,track.getId());
            if(legacy)saved.edit().putString(key,encodeTrack(track)).apply();
        }
    }
}
