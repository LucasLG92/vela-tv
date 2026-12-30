package tv.vela.launcher;

import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Six channels and a three-hour window. Programmes are painted, not inflated into a view tree. */
final class TvTimelineView extends FrameLayout {
    static final int ROWS=6,SECONDS=3*3600,MAX_PROGRAMMES=32,HISTORY_SECONDS=24*3600;
    /** Keep translated prompts and the next programme on a single baseline. */
    static void alignNext(android.widget.TextView prompt,android.widget.TextView programme,int end){
        android.widget.FrameLayout.LayoutParams left=(android.widget.FrameLayout.LayoutParams)prompt.getLayoutParams();
        android.widget.FrameLayout.LayoutParams right=(android.widget.FrameLayout.LayoutParams)programme.getLayoutParams();
        int measured=(int)Math.ceil(android.text.Layout.getDesiredWidth(prompt.getText(),prompt.getPaint()))+6+prompt.getPaddingLeft()+prompt.getPaddingRight();
        int width=Math.min(measured,(end-left.leftMargin)/2);
        int start=left.leftMargin+width+20;
        if(left.width!=width){left.width=width;prompt.setLayoutParams(left);}
        if(right.leftMargin!=start||right.width!=end-start){
            right.leftMargin=start;
            right.width=end-start;
            programme.setLayoutParams(right);
        }
    }
    static final int HEADER=64, GUIDE_ROWS_HEIGHT=456;
    private static final int ROW=76,CHANNEL_X=80,TITLE_SIZE=22;
    // The standalone guide has a permanently visible group column and a narrower grid.
    private int stationWidth(){return categoryLabel==null?222:260;}
    private int nameWidth(){return stationWidth()-CHANNEL_X-12;}
    interface Actions {
        void selected(LiveTvData.Channel channel,LiveTvData.Programme programme);
        void activate(LiveTvData.Channel channel,LiveTvData.Programme programme);
        void options(LiveTvData.Channel channel);
        default void correction(LiveTvData.Channel channel){}
        default boolean history(){return false;}
        default boolean categories(){return false;}
        boolean channels(int direction);
        void time(int direction,long cursor);
    }
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Ui.locale());
    private final SimpleDateFormat date=new SimpleDateFormat("EEE d MMM",Ui.locale());
    private final List<LiveTvData.Channel> channels=new ArrayList<>();
    private Map<String,List<LiveTvData.Programme>> programmes=Collections.emptyMap();
    private final List<List<ProgrammeSchedule.Slot>> rowSlots=new ArrayList<>();
    private final Actions actions;
    private final String[] fullNames=new String[ROWS],names=new String[ROWS],qualities=new String[ROWS],secondLines=new String[ROWS];
    private final int[] dialWidth=new int[ROWS];
    private String dateLabel="";
    private long start,cursor,now;
    private int row,rowHeight=88;
    private boolean followClock=true;
    private boolean loading;private String wrapTitle="",wrapFirst="",wrapSecond="";private int wrapWidth;private float wrapScale;
    private final TvRemotePress remote;
    private Set<String> favoriteIds=Collections.emptySet();
    void favorites(Set<String> ids){
        if(favoriteIds.equals(ids))return;
        Set<String> previous=favoriteIds;
        favoriteIds=new HashSet<>(ids);
        for(int i=0;i<channels.size();i++){
            LiveTvData.Channel channel=channels.get(i);
            if(previous.contains(channel.id)!=favoriteIds.contains(channel.id))bindLabel(i,channel);
        }
        invalidate();describe();
    }
    TvTimelineView(Context context,Actions actions){
        super(context);this.actions=actions;refreshStyle();setWillNotDraw(false);setFocusableInTouchMode(true);setFocusable(false);setClickable(true);setId(View.generateViewId());setDefaultFocusHighlightEnabled(false);
        remote=new TvRemotePress(this,()->performClick(),()->performLongClick());
        setOnClickListener(v->{if(!channels.isEmpty())actions.activate(channels.get(row),programme());});
        setOnLongClickListener(v->{if(!channels.isEmpty())actions.options(channels.get(row));return true;});
        setOnFocusChangeListener((v,focused)->{
            if(summary!=null)summary.focus(focused);
            if(!focused)remote.cancel();else updateClockLabel();
            invalidate();if(focused)notifySelection();
        });
    }
    static long present(long now){
        long offset=TimeZone.getDefault().getOffset(now*1000)/1000;
        return now-Math.floorMod(now+offset,1800L);
    }
    void rowHeight(int pixels){refreshStyle();rowHeight=Math.max(ROW,Math.min(180,pixels));requestLayout();invalidate();}
    // Integrated guides keep the same three-hour geometry across focus and time changes.
    // The standalone activity retains its date label and clock.
    private VelaGuideHeader summary;
    void summary(VelaGuideHeader header){summary=header;}
    private String categoryLabel;
    private int categorySize=27;
    private boolean clockInHeader;
    void categoryLabel(String name){
        String label="‹  "+name;
        if(label.equals(categoryLabel))return;
        boolean first=categoryLabel==null;
        categoryLabel=label;
        sizeCategory();
        if(first)for(int i=0;i<channels.size();i++)bindLabel(i,channels.get(i));
        updateClockLabel();
        invalidate();
    }
    private void updateClockLabel(){
        clockInHeader=categoryLabel!=null&&VelaWidgets.read(getContext()).has("clock");
    }
    // Fit common translated names such as "Todos los canales" without moving
    // the time ruler. Long custom groups still honour the user's text scaling.
    private void sizeCategory(){
        if(categoryLabel==null)return;
        paint.setTypeface(Ui.semibold);
        paint.setTextSize(27*textScale);
        float width=paint.measureText(categoryLabel);
        categorySize=width<=stationWidth()-24?27:Math.max(22,(int)(27*(stationWidth()-24)/width));
    }
    private int nameWidth(boolean favorite){return nameWidth()-(favorite?18:0);}
    // The star reserves room on the first line only. Reflow just the changed station.
    private void bindLabel(int i,LiveTvData.Channel channel){
        names[i]=fullNames[i]=LiveTvActivity.displayName(channel.name);
        qualities[i]=channel.antenna()?channel.number:TvChannelNames.quality(channel.name);
        secondLines[i]=null;
        dialWidth[i]=0;
        if(categoryLabel!=null&&channel.antenna()&&!qualities[i].isEmpty()&&bindDial(i,channel))return;
        paint.setTypeface(Ui.semibold);
        paint.setTextSize((categoryLabel!=null&&qualities[i].isEmpty()?24:22)*textScale);
        int fit=paint.breakText(names[i],true,nameWidth(favoriteIds.contains(channel.id)),null);
        if(fit>=names[i].length())return;
        int split=names[i].lastIndexOf(' ',fit);
        if(split<=0)return;
        String tail=names[i].substring(split+1);
        if(qualities[i].isEmpty())secondLines[i]=tail;
        else{
            String footer=tail+"  ·  "+qualities[i];
            paint.setTextSize(18*textScale);
            if(paint.measureText(footer)>nameWidth())return;
            qualities[i]=footer;
        }
        names[i]=names[i].substring(0,split);
    }
    // Keep an antenna number on the programme baseline when its full station
    // name fits. For long or unbroken names preserve the wider two-line layout.
    private boolean bindDial(int i,LiveTvData.Channel channel){
        paint.setTypeface(Ui.medium);
        paint.setTextSize(19*textScale);
        int digits=Math.max(14,(int)Math.ceil(paint.measureText(qualities[i]))+2);
        float room=nameWidth(favoriteIds.contains(channel.id))-digits-12;
        if(room<40*textScale)return false;
        paint.setTypeface(Ui.semibold);
        paint.setTextSize(24*textScale);
        if(paint.measureText(names[i])>room){
            paint.setTextSize(22*textScale);
            int fit=paint.breakText(names[i],true,room,null);
            int split=names[i].lastIndexOf(' ',fit);
            if(split<=0)return false;
            String tail=names[i].substring(split+1);
            if(paint.measureText(tail)>room)return false;
            secondLines[i]=tail;names[i]=names[i].substring(0,split);
        }
        dialWidth[i]=digits;
        return true;
    }
    private long loadStarted=android.os.SystemClock.elapsedRealtime();
    void data(List<LiveTvData.Channel> visible,Map<String,List<LiveTvData.Programme>> values,long from,LiveTvData.Channel selected,boolean waiting){
        if(waiting&&loadStarted<0)loadStarted=android.os.SystemClock.elapsedRealtime();
        if(!waiting&&!visible.isEmpty()&&loadStarted>=0){VelaPerformance.guideReady(loadStarted);loadStarted=-1;}
        float oldScale=textScale;refreshStyle();
        int count=Math.min(VelaReading.rows(getContext()),visible.size());boolean pageChanged=channels.size()!=count,sameRecords=!pageChanged;for(int i=0;i<Math.min(channels.size(),count);i++){pageChanged|=!channels.get(i).id.equals(visible.get(i).id);sameRecords&=channels.get(i)==visible.get(i);}
        boolean changed=from!=start;
        updateDate(from,changed);
        if(!sameRecords||oldScale!=textScale){
            for(int i=0;i<count;i++)bindLabel(i,visible.get(i));
            Arrays.fill(fullNames,count,ROWS,null);Arrays.fill(names,count,ROWS,null);Arrays.fill(qualities,count,ROWS,null);Arrays.fill(secondLines,count,ROWS,null);
        }
        Map<String,List<LiveTvData.Programme>> retained=waiting&&sameRecords&&!changed&&values.isEmpty()?programmes:values;
        start=from;now=System.currentTimeMillis()/1000;loading=waiting;
        if(!sameRecords){
            channels.clear();
            for(int i=0;i<count;i++)channels.add(visible.get(i));
            setFocusable(!channels.isEmpty());
        }
        if(changed||pageChanged)rowSlots.clear();
        ProgrammeSchedule.updateRows(rowSlots,channels,programmes,retained,start,start+SECONDS);
        programmes=retained;
        row=pageChanged?0:Math.max(0,Math.min(row,channels.size()-1));if(selected!=null)for(int i=0;i<channels.size();i++)if(channels.get(i).id.equals(selected.id))row=i;
        // An EPG response can cross a broadcast boundary. Move the live selection
        // with the clock immediately, but never move a manually browsed time.
        if(followClock||cursor<start||cursor>=start+SECONDS)cursor=Math.max(start,Math.min(start+SECONDS-1,now));
        invalidate();notifySelection();
    }
    void followNow(long value){setCursor(value,true);}
    boolean followsNow(){return followClock;}
    boolean backToLive(Runnable reloadLiveWindow){
        if(!hasFocus()||followClock)return false;
        long live=System.currentTimeMillis()/1000;
        if(start==present(live))followNow(live);
        else reloadLiveWindow.run();
        return true;
    }
    void cursor(long value){setCursor(value,false);}
    private void setCursor(long value,boolean live){followClock=live;cursor=Math.max(start,Math.min(start+SECONDS-1,value));invalidate();notifySelection();}
    long cursorTime(){return cursor;}
    void minute(long value){
        refreshStyle();now=value;
        updateDate(start,false);
        if(followClock&&value>=start&&value<start+SECONDS){cursor=value;notifySelection();}
        else if(hasFocus())notifySelection();
        invalidate();
    }
    private ProgrammeSchedule.Slot slotAt(long at){
        if(channels.isEmpty()||at<start||at>=start+SECONDS)return null;
        List<ProgrammeSchedule.Slot> slots=rowSlots.get(row);
        for(int i=0;i<slots.size();i++){
            ProgrammeSchedule.Slot slot=slots.get(i);
            if(slot.start<=at&&at<slot.end)return slot;
        }
        return null;
    }
    private ProgrammeSchedule.Slot selectedSlot(){return slotAt(cursor);}
    private boolean returnsToLive(long target){
        if(categoryLabel==null||followClock)return false;
        ProgrammeSchedule.Slot live=slotAt(now);
        if(live==null||target<live.start||target>=live.end)return false;
        // A missing schedule can occupy the entire window. Only rejoin the clock
        // inside the same painted half-hour and on the same side of any short show.
        return live.programme!=null||(target-start)/1800==(now-start)/1800;
    }
    static void programmeTitle(TextView title){
        title.setSingleLine(false);
        title.setHorizontallyScrolling(false);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setAutoSizeTextTypeUniformWithConfiguration(26,48,2,android.util.TypedValue.COMPLEX_UNIT_PX);
    }
    private boolean fitsTiming(float width){return width>=180*textScale;}
    LiveTvData.Programme onAir(long at){
        ProgrammeSchedule.Slot slot=slotAt(at);
        return slot==null?null:slot.programme;
    }
    LiveTvData.Programme programme(){ProgrammeSchedule.Slot slot=selectedSlot();return slot==null?null:slot.programme;}
    String gapLabel(){return L10n.text(loading?"Loading…":"No programme information");}
    boolean waiting(){return loading;}
    private void describe(){
        if(channels.isEmpty()){setContentDescription(null);return;}
        LiveTvData.Programme p=programme();
        String detail=p==null?gapLabel()+" · "+time(cursor):p.title+" · "+time(p.start)+"–"+time(p.end);
        setContentDescription((favoriteIds.contains(channels.get(row).id)?"★ ":"")+fullNames[row]+" · "+detail);
    }
    private void notifySelection(){describe();if(!channels.isEmpty())actions.selected(channels.get(row),programme());}
    private final android.util.LongSparseArray<String> times=new android.util.LongSparseArray<>(48);
    private final Date stamp=new Date();
    String stationLine(String channel,LiveTvData.Programme p){
        long at=p==null?cursor:p.start;
        if(p==null&&followClock)return channel;
        TimeZone zone=clock.getTimeZone();
        long day=Math.floorDiv(at+zone.getOffset(at*1000)/1000,86400L);
        long today=Math.floorDiv(now+zone.getOffset(now*1000)/1000,86400L);
        String dayLabel="";
        if(day!=today){
            stamp.setTime(at*1000);
            dayLabel=date.format(stamp)+"  ·  ";
        }
        return channel+"  ·  "+dayLabel+time(at)+(p==null?"":"–"+time(p.end));
    }
    String time(long value){
        long minute=value/60;String cached=times.get(minute);
        if(cached==null){stamp.setTime(value*1000);cached=clock.format(stamp);if(times.size()>=96)times.clear();times.put(minute,cached);}
        return cached;
    }
    private void updateDate(long from,boolean changed){
        TimeZone zone=TimeZone.getDefault();
        if(!clock.getTimeZone().equals(zone)){
            clock.setTimeZone(zone);
            date.setTimeZone(zone);
            times.clear();timings.clear();
            changed=true;
        }
        if(changed||dateLabel.isEmpty()){
            stamp.setTime(from*1000);
            dateLabel=date.format(stamp);
        }
    }
    ProgrammeSchedule.Slot following(LiveTvData.Programme selected){
        ProgrammeSchedule.Slot current=selectedSlot();
        if(current==null||current.programme!=selected)return null;
        for(ProgrammeSchedule.Slot slot:rowSlots.get(row))
            if(slot.start>=current.end&&slot.programme!=null)return slot;
        return null;
    }
    private long horizontalTarget(int direction){
        ProgrammeSchedule.Slot slot=selectedSlot();
        long step=cursor+direction*1800;
        if(slot==null)return step;
        long edge=direction>0?slot.end:slot.start-1;
        if(slot.programme!=null)return edge;
        // Empty cells are drawn in half-hour slices. Keep the offset on long gaps,
        // but do not skip a partial slice just before or after a short programme.
        if(step>=slot.start&&step<slot.end)return step;
        long halfHour=start+(cursor-start)/1800*1800;
        if(direction>0)return Math.min(slot.end,halfHour+1800);
        return slot.start<halfHour?slot.start:edge;
    }
    static String startsIn(long seconds){
        long minutes=Math.max(1,(seconds+59)/60),h=minutes/60,m=minutes%60;
        String duration=h==0?m+" min":m==0?h+" h":h+" h "+m+" min";
        return String.format(Ui.locale(),L10n.text("Starts in %s"),duration);
    }
    static long windowFor(long previous,int direction,long target){
        long next=previous+direction*5400;
        if(target<next||target>=next+SECONDS)next=present(target);
        return next;
    }
    private float x(long value){return stationWidth()+(getWidth()-stationWidth())*(value-start)/(float)SECONDS;}
    private float textScale=1f;
    private int focusColor,cue;
    static void category(TextView label,boolean focus,boolean selected){
        int accent=VelaReading.accent(label.getContext()),cue=VelaTheme.cue(accent);
        label.setTextColor(focus?VelaTheme.INK:selected?VelaTheme.WHITE:VelaTheme.SECONDARY);
        label.setTypeface(focus||selected?Ui.semibold:Ui.medium);
        label.setBackground(focus?VelaTheme.shape(VelaTheme.pearl(accent),24):selected?new Selection(cue):null);
    }
    private static final class Selection extends android.graphics.drawable.Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Selection(int color){pen.setColor(color);}
        public void draw(Canvas canvas){
            Rect b=getBounds();
            float middle=b.exactCenterY();
            canvas.drawRoundRect(0,middle-15,4,middle+15,2,2,pen);
        }
        public void setAlpha(int a){pen.setAlpha(a);}
        public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    // Header and station rows have independent chains. A second title line, gap
    // clock or star changes the number of labels in its own row only.
    private static final class Label {
        String value,display;float width,size;Typeface font;
        Label next;
    }
    private final Label[] labelRows=new Label[ROWS+1];
    private int labelRow;
    private Label lastLabel;
    private void finishLabels(){
        if(lastLabel==null)labelRows[labelRow]=null;
        else lastLabel.next=null;
        lastLabel=null;
        labelRow++;
    }
    private void label(Canvas c,String value,float x,float baseline,float width,int size,int color,Typeface font){
        if(width<12)return;
        float pixels=size*textScale;
        paint.setTypeface(font);paint.setTextSize(pixels);paint.setColor(color);
        Label cached=lastLabel==null?labelRows[labelRow]:lastLabel.next;
        if(cached==null){
            cached=new Label();
            if(lastLabel==null)labelRows[labelRow]=cached;
            else lastLabel.next=cached;
        }
        lastLabel=cached;
        if(cached.width!=width||cached.size!=pixels||cached.font!=font||!value.equals(cached.value)){
            cached.width=width;cached.size=pixels;cached.font=font;cached.value=value;
            cached.display=TextUtils.ellipsize(value,paint,width,TextUtils.TruncateAt.END).toString();
        }
        c.drawText(cached.display,x,baseline,paint);
    }
    // Only keep strings for visible time labels. No programme or channel objects survive a page change.
    private static final class Timing {
        long start,end,minutes;
        boolean compact,ending;
        float width,scale;
        String display;
    }
    private final ArrayList<Timing> timings=new ArrayList<>();
    private int timingCursor;
    private String timing(LiveTvData.Programme p,boolean live,boolean compact,boolean ending,float width){
        long minutes=live?p.remainingMinutes(now):-1;
        if(timingCursor==timings.size())timings.add(new Timing());
        Timing saved=timings.get(timingCursor++);
        if(saved.display==null||saved.start!=p.start||saved.end!=p.end||saved.minutes!=minutes||saved.compact!=compact||saved.ending!=ending||saved.width!=width||saved.scale!=textScale){
            saved.start=p.start;saved.end=p.end;saved.minutes=minutes;saved.compact=compact;
            String remaining=live?LiveTvActivity.remainingText(minutes):"";
            saved.width=width;saved.scale=textScale;saved.ending=ending;
            String value=live&&compact?remaining:time(p.start)+"–"+time(p.end)+(live?"  ·  "+remaining:"");
            // Do not turn a clock or a remaining duration into a misleading partial number.
            paint.setTypeface(ending?Ui.semibold:Ui.regular);
            paint.setTextSize(19*textScale);
            if(paint.measureText(value)>width){
                value=live?remaining:time(p.start);
                if(live&&paint.measureText(value)>width)
                    value=minutes>60?minutes/60+" h"+(minutes%60==0?"":" "+minutes%60+" min"):minutes+" min";
            }
            saved.display=value;
        }
        return saved.display;
    }
    private void refreshStyle(){
        float scale=VelaReading.scale(getContext());
        if(textScale!=scale){textScale=scale;sizeCategory();}
        int accent=Appearance.accent(getContext());
        focusColor=VelaTheme.pearl(accent);
        cue=VelaTheme.cue(accent);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        int w=getWidth();
        labelRow=timingCursor=0;lastLabel=null;
        boolean integrated=categoryLabel!=null;
        label(c,categoryLabel==null?dateLabel:categoryLabel,12,35,stationWidth()-24,integrated?categorySize:20,VelaTheme.WHITE,Ui.semibold);
        boolean onAir=now>=start&&now<start+SECONDS&&!channels.isEmpty();
        float hand=onAir?x(now):-200;
        paint.setTextSize(20*textScale);paint.setTypeface(Ui.semibold);
        String marker=onAir&&!clockInHeader?time(now):"";
        float tagWidth=marker.isEmpty()?0:28+paint.measureText(marker);
        float tag=Math.min(w-tagWidth-4,Math.max(stationWidth()+4,hand-tagWidth/2));
        for(int i=0;i<6;i++){
            float px=stationWidth()+(w-stationWidth())*i/6f;
            if(!onAir||clockInHeader||px+12+82*textScale<tag||px+6>tag+tagWidth){
                label(c,time(start+i*1800),px+10,35,(w-stationWidth())/6f-20,integrated?24:20,VelaTheme.SECONDARY,Ui.medium);
                paint.setColor(0x35FFFFFF);
                if(!integrated)c.drawRect(px,HEADER-14,px+2,HEADER-5,paint);
            }
        }
        finishLabels();
        for(int i=0;i<channels.size();i++){
            float top=HEADER+i*rowHeight;
            boolean focused=hasFocus()&&row==i;
            if(focused&&!integrated){
                // Connect the station and the selected slot without outlining every row.
                paint.setColor(VelaTheme.tint(cue,15));
                c.drawRoundRect(0,top,w,top+rowHeight-8,17,17,paint);
                paint.setColor(VelaTheme.tint(cue,18));
                c.drawRoundRect(0,top,stationWidth()-6,top+rowHeight-8,17,17,paint);
                paint.setColor(cue);
                c.drawRoundRect(0,top+21,4,top+rowHeight-29,2,2,paint);
            }
            boolean favorite=favoriteIds.contains(channels.get(i).id);
            int dial=dialWidth[i],reserve=dial==0?0:dial+12;
            if(favorite)label(c,"★",stationWidth()-27-reserve,top+24,24,16,cue,Ui.medium);
            boolean quality=dial==0&&!qualities[i].isEmpty();
            float middle=top+rowHeight/2f;
            float lineOffset=14*textScale;
            float width=nameWidth(favorite)-reserve;
            boolean twoLines=quality||secondLines[i]!=null;
            label(c,names[i],CHANNEL_X,middle+(twoLines?3-lineOffset:5),width,integrated&&!twoLines?24:22,focused?cue:VelaTheme.WHITE,Ui.semibold);
            if(quality)label(c,qualities[i],CHANNEL_X,middle+3+lineOffset,nameWidth(),18,focused?cue:VelaTheme.SECONDARY,Ui.medium);
            else if(secondLines[i]!=null)label(c,secondLines[i],CHANNEL_X,middle+3+lineOffset,nameWidth()-reserve,22,VelaTheme.WHITE,Ui.semibold);
            if(dial!=0)label(c,qualities[i],stationWidth()-12-dial,middle+3,dial,19,VelaTheme.SECONDARY,Ui.medium);
            c.save();c.clipRect(stationWidth(),top,w,top+rowHeight-2);
            List<ProgrammeSchedule.Slot> slots=rowSlots.get(i);
            for(int j=0;j<slots.size();j++){
                ProgrammeSchedule.Slot slot=slots.get(j);
                block(c,Math.max(start,slot.start),Math.min(start+SECONDS,slot.end),top,slot.programme,focused);
            }
            c.restore();
            finishLabels();
        }
        Arrays.fill(labelRows,labelRow,labelRows.length,null);
        if(onAir&&clockInHeader){
            // A quiet now marker rather than a second clock or a line through programme titles.
            paint.setColor(cue);
            c.drawCircle(hand,HEADER-17,5,paint);
            c.drawRect(hand-1,HEADER-17,hand+1,HEADER-1,paint);
            paint.setColor(VelaTheme.tint(cue,96));
            for(int i=1;i<channels.size();i++) {
                float bottom=HEADER+i*rowHeight;
                c.drawRect(hand-1,bottom-7,hand+1,bottom-1,paint);
            }
        }else if(onAir){
            float px=hand;
            paint.setColor(VelaTheme.tint(cue,56));
            c.drawRoundRect(tag,4,tag+tagWidth,42,19,19,paint);
            paint.setColor(cue);
            c.drawRect(px-1,42,px+1,HEADER-5,paint);
            c.drawCircle(px,HEADER-5,3,paint);
            String currentTime=marker;
            paint.setTextSize(20*textScale);
            paint.setTypeface(Ui.semibold);
            paint.setColor(VelaTheme.WHITE);
            c.drawText(currentTime,tag+(tagWidth-paint.measureText(currentTime))/2,23-(paint.ascent()+paint.descent())/2,paint);
            paint.setColor(VelaTheme.tint(cue,0x60));
            for(int i=1;i<=channels.size();i++){
                float bottom=HEADER+i*rowHeight;
                c.drawRect(px-1,bottom-7,px+1,bottom-1,paint);
            }
        }
        while(timings.size()>timingCursor)timings.remove(timings.size()-1);
    }
    // A ten-minute listing is just 56 px wide. Prefer a complete short title, then
    // a start time. Never ellipsize a clock or shrink the entire programme row.
    private void brief(Canvas c,LiveTvData.Programme p,float left,float right,float top,boolean chosen){
        float width=right-left;
        if(width<14)return;
        float center=(left+right)*.5f,middle=top+(rowHeight-8)*.5f;
        paint.setColor(chosen?VelaTheme.INK:VelaTheme.WHITE);
        paint.setTypeface(Ui.medium);
        paint.setTextSize(19*textScale);
        String value=p.title;
        float size=paint.measureText(value);
        if(size>width-10||size<=0){
            value=time(p.start);
            paint.setTextSize(17*textScale);
            paint.setColor(chosen?VelaTheme.INK:VelaTheme.SECONDARY);
            size=paint.measureText(value);
        }
        if(size<=width-6)c.drawText(value,center-size*.5f,middle-(paint.ascent()+paint.descent())*.5f,paint);
        else c.drawCircle(center,middle,3,paint);
    }
    private void block(Canvas c,long from,long to,float top,LiveTvData.Programme p,boolean focused){
        if(to<=from)return;
        boolean chosen=focused&&cursor>=from&&cursor<to;
        if(chosen&&p==null){
            // A gap can span the whole screen. Show the half-hour the remote is browsing.
            long halfHour=start+(cursor-start)/1800*1800;
            from=Math.max(from,halfHour);to=Math.min(to,halfHour+1800);
        }
        float left=Math.max(stationWidth(),x(from))+3,right=Math.min(getWidth(),x(to))-3;if(right-left<3){
            if(focused&&cursor>=from&&cursor<to){paint.setColor(focusColor);float mid=(left+right)/2;c.drawRect(mid-1,top+8,mid+1,top+rowHeight-16,paint);}
            return;
        }
        boolean live=p!=null&&from<=now&&now<to;
        boolean ending=live&&p.end-now<=300;
        boolean integrated=categoryLabel!=null;
        int color=chosen?focusColor:integrated?(p==null?0x08FFFFFF:p.end<=now?0x10FFFFFF:live?0x1DFFFFFF:0x18FFFFFF):
                live?VelaTheme.tint(cue,ending?42:25):
                p==null?0x04FFFFFF:p.end<=now?0x06FFFFFF:0x0AFFFFFF;
        paint.setColor(color);
        float radius=integrated?12:chosen?16:12;
        c.drawRoundRect(left,top,right,top+rowHeight-8,radius,radius,paint);
        if(ending){
            paint.setColor(chosen?VelaTheme.INK:cue);
            c.drawRoundRect(left+3,top+12,left+7,top+rowHeight-20,2,2,paint);
        }
        if(right-left<(integrated?112*textScale:96)){
            if(p!=null)brief(c,p,ending?left+8:left,right,top,chosen);
            return;
        }
        if(p==null&&!chosen&&right-left<180*textScale)return;
        // Only the integrated guide has a permanent details header. Paint each programme
        // once, on a fixed baseline, without allocating per-cell time strings or views.
        if(integrated){
            String value=p==null?(chosen?time(cursor):gapLabel()):p.title;
            float inset=Math.min(20,(right-left)*.1f);
            int size=right-left<200*textScale?23:26;
            float baseline=top+(rowHeight-8)*.5f+size*textScale*.35f;
            // Changing the weight can displace the ellipsis on a half-hour slot.
            label(c,value,left+inset,baseline,right-left-inset*2,size,
                    chosen?VelaTheme.INK:p==null?VelaTheme.MUTED:VelaTheme.WHITE,Ui.medium);
            return;
        }
        int subtitleSize=19;
        float reading=textScale,titleBaseline=top+rowHeight/2f-10,timingBaseline=top+Math.min(rowHeight-18-5*reading,rowHeight/2f+23*reading),lineStep=27*reading;
        float firstLine=top+23*reading;
        boolean showTime=fitsTiming(right-left);
        if((p==null&&!chosen)||(p!=null&&!showTime))titleBaseline=top+rowHeight/2f+3;
        if(chosen&&p==null){
            label(c,time(cursor),left+14,titleBaseline,right-left-28,TITLE_SIZE,VelaTheme.INK,Ui.medium);
            label(c,gapLabel(),left+14,timingBaseline,right-left-28,subtitleSize,0xFF393F40,Ui.regular);
            return;
        }
        String title=p==null?gapLabel():p.title;
        boolean expanded=false;
        if(chosen&&p!=null){
            paint.setTypeface(Ui.semibold);paint.setTextSize(TITLE_SIZE*reading);
            float descent=paint.descent();
            boolean needsWrap=paint.measureText(title)>right-left-28;
            paint.setTextSize(subtitleSize*reading);
            float timingTop=timingBaseline+paint.ascent();
            if(!showTime)firstLine=titleBaseline-lineStep*.5f;
            expanded=needsWrap&&firstLine+lineStep+descent<=(showTime?timingTop-3:top+rowHeight-14);
            if(expanded)titleBaseline=firstLine;
        }
        if(expanded){int width=(int)(right-left-28);if(!title.equals(wrapTitle)||width!=wrapWidth||wrapScale!=reading){wrapTitle=title;wrapWidth=width;wrapScale=reading;paint.setTypeface(Ui.semibold);paint.setTextSize(TITLE_SIZE*reading);int n=paint.breakText(title,true,width,null);if(n<title.length()){int space=title.lastIndexOf(' ',n);if(space>n/2)n=space;if(n>0&&Character.isHighSurrogate(title.charAt(n-1)))n--;wrapFirst=title.substring(0,n);wrapSecond=title.substring(n).trim();}else{wrapFirst=title;wrapSecond="";}}label(c,wrapFirst,left+14,titleBaseline,width,TITLE_SIZE,VelaTheme.INK,Ui.semibold);if(!wrapSecond.isEmpty())label(c,wrapSecond,left+14,titleBaseline+lineStep,width,TITLE_SIZE,VelaTheme.INK,Ui.semibold);}
        else label(c,title,left+14,titleBaseline,right-left-28,TITLE_SIZE,chosen?VelaTheme.INK:p==null?VelaTheme.MUTED:VelaTheme.WHITE,chosen?Ui.semibold:Ui.medium);
        if(p!=null&&showTime){
            String timing=timing(p,live,ending||right-left<350*reading,ending,right-left-28);
            label(c,timing,left+14,timingBaseline,right-left-28,subtitleSize,chosen?0xFF393F40:live?cue:VelaTheme.SECONDARY,ending?Ui.semibold:Ui.regular);
        }
        if(live&&chosen&&showTime&&timingBaseline+6*reading<=top+rowHeight-18){
            float bottom=top+rowHeight-12;
            paint.setColor(0x30171819);
            c.drawRoundRect(left+14,bottom-4,right-14,bottom,2,2,paint);
            paint.setColor(VelaTheme.INK);
            c.drawRoundRect(left+14,bottom-4,left+14+(right-left-28)*p.progress(now)/1000f,bottom,2,2,paint);
        }
    }
    // CH+ follows increasing channel numbers. Page Down follows the direction of the list.
    static int pageDirection(int key){
        if(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_PAGE_DOWN)return 1;
        if(key==KeyEvent.KEYCODE_CHANNEL_DOWN||key==KeyEvent.KEYCODE_PAGE_UP)return -1;
        return 0;
    }
    @Override public boolean onKeyDown(int key,KeyEvent event){
        if(key==KeyEvent.KEYCODE_INFO&&!channels.isEmpty()){if(event.getRepeatCount()==0)actions.correction(channels.get(row));return true;}
        if(remote.key(event))return true;
        if(channels.isEmpty())return super.onKeyDown(key,event);
        int page=pageDirection(key);
        if(page!=0&&hasFocus()){
            // A single press should not skip through pages while metadata is loading.
            // Consume repeats and keep focus at either end of the catalogue.
            if(event.getRepeatCount()==0)actions.channels(page);
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){int direction=key==KeyEvent.KEYCODE_DPAD_UP?-1:1,target=row+direction;if(target<0||target>=channels.size()){if(actions.channels(direction))return true;return super.onKeyDown(key,event);}row=Math.max(0,Math.min(channels.size()-1,row+direction*VelaPerformance.stride(event.getRepeatCount())));invalidate();notifySelection();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){
            int direction=key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
            long target=horizontalTarget(direction);
            if(target<start||target>=start+SECONDS){
                if(direction<0&&start<=present(now)-(actions.history()?HISTORY_SECONDS:0)){
                    // A canvas spans every channel. Geometric focus search may choose
                    // the last visible category instead of the selected one.
                    return actions.categories()||super.onKeyDown(key,event);
                }
                actions.time(direction,target);
            }else{
                // Moving back onto the live slot should follow the clock again. Otherwise
                // the next channel is selected at the end of the show, not at the current time.
                if(returnsToLive(target))followNow(now);else cursor(target);
            }
            return true;
        }
        return super.onKeyDown(key,event);
    }
    @Override protected void onDetachedFromWindow(){remote.cancel();super.onDetachedFromWindow();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus)remote.cancel();}
    @Override public boolean onKeyUp(int key,KeyEvent event){
        if(remote.key(event)||pageDirection(key)!=0&&hasFocus())return true;
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)return true;
        return super.onKeyUp(key,event);
    }
    int logoY(int index){return HEADER+index*rowHeight+(rowHeight-60)/2-4;}
}
