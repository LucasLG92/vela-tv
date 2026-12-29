package tv.vela.launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import android.widget.FrameLayout;

/** Shared passive player styling. No timer, bitmap cache, request or decoder. */
final class VelaPlayerUi {
    static final int INFO_MS=4000,INTRO_MS=3000;
    private VelaPlayerUi(){}

    /** Reuse the minute callback when a broadcast changes between clock minutes. */
    static long boundaryDelay(long nowMs,LiveTvData.Programme current,LiveTvData.Programme next){
        long now=nowMs/1000,boundary=now+60;
        if(current!=null&&current.current(now))boundary=Math.min(boundary,current.end);
        if(next!=null&&next.start>now&&next.end>next.start)boundary=Math.min(boundary,next.start);
        return Math.min(60_000-nowMs%60_000,boundary*1000-nowMs);
    }
    static void alignTick(android.os.Handler handler,Runnable tick,LiveTvData.Programme current,LiveTvData.Programme next){
        long now=System.currentTimeMillis();
        long delay=boundaryDelay(now,current,next);
        if(delay<60_000-now%60_000){
            handler.removeCallbacks(tick);
            handler.postDelayed(tick,delay);
        }
    }

    /** Hold only the notice, never the tuner state, while reception settles. */
    static final class ReceptionNotice implements Runnable {
        private final android.os.Handler main;
        private final Runnable show;
        private boolean pending;
        ReceptionNotice(android.os.Handler main,Runnable show){this.main=main;this.show=show;}
        void request(boolean wasPlaying){
            if(pending)return;
            if(!wasPlaying){show.run();return;}
            pending=true;
            main.postDelayed(this,850);
        }
        boolean cancel(){
            if(!pending)return false;
            main.removeCallbacks(this);
            pending=false;
            return true;
        }
        @Override public void run(){if(pending){pending=false;show.run();}}
    }
    static GradientDrawable shade(){
        // Equal stops also work on API 26. The upper half is completely clear.
        int clear=0x00090A0D;
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            clear,clear,clear,clear,clear,clear,0x06090A0D,0x32090A0D,0x79090A0D,
            0xAD090A0D,0xDA090A0D,0xF0090A0D,0xFA090A0D});
    }
    static GradientDrawable wing(){
        return VelaTheme.shape(0xFF171719,0);
    }
    /** One surface over video for both tuner and streaming. It never samples the video layer. */
    static final class ChannelWing extends Drawable {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF edge=new android.graphics.RectF();
        @Override public void draw(Canvas c){
            android.graphics.Rect b=getBounds();
            float unit=b.height()/1080f;
            edge.set(b.left+unit,b.top+24*unit,b.right-24*unit,b.bottom-24*unit);
            ink.setStyle(Paint.Style.FILL);ink.setColor(0xFA131315);
            c.drawRoundRect(edge,40*unit,40*unit,ink);
            ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(Math.max(1,1.4f*unit));ink.setColor(0x40FFFFFF);
            c.drawRoundRect(edge,40*unit,40*unit,ink);
            ink.setStyle(Paint.Style.FILL);ink.setColor(0x16FFFFFF);
            c.drawRoundRect(b.left+28*unit,b.top+146*unit,b.right-52*unit,b.top+206*unit,30*unit,30*unit,ink);
            ink.setColor(0x24FFFFFF);
            c.drawRect(b.left+46*unit,b.top+897*unit,b.right-70*unit,b.top+899*unit,ink);
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(android.graphics.ColorFilter f){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    static String pickerHint(){
        return "OK  ·  "+L10n.text("Watch")+"       "+L10n.text("Hold OK")+"  ·  "+L10n.text("Options");
    }
    /** One drawing kit per drawer. These drawables are painted directly, never installed on a view. */
    static final class PickerRows {
        private final Drawable normal,selected;
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        PickerRows(Context context){
            int accent=VelaReading.accent(context);
            normal=VelaTheme.row(false,accent);
            selected=VelaTheme.row(true,accent);
        }
        void draw(Canvas canvas,int width,int height,float scale,boolean focused,boolean playing,int progress){
            Drawable background=focused?selected:normal;
            background.setBounds(0,0,width,height);
            background.draw(canvas);
            if(playing){
                ink.setColor(focused?VelaTheme.INK:VelaTheme.WHITE);
                canvas.drawCircle(13*scale,55*scale,4*scale,ink);
            }
            if(!focused||progress<0)return;
            float left=116*scale,top=91*scale,bottom=97*scale,length=478*scale,r=3*scale;
            ink.setColor(0x2817181E);
            canvas.drawRoundRect(left,top,left+length,bottom,r,r,ink);
            if(progress>0){
                ink.setColor(VelaTheme.INK);
                canvas.drawRoundRect(left,top,left+length*progress/1000f,bottom,r,r,ink);
            }
        }
    }
    /** Reuse one label and one clock while the channel list is being browsed. */
    static final class PickerCaption extends TextView {
        private java.text.SimpleDateFormat clock;
        private long stamp;
        private String programme,range="";
        PickerCaption(Context c){
            super(c);setGravity(Gravity.CENTER);setTextColor(VelaTheme.SILVER);setTypeface(Ui.medium);
            setIncludeFontPadding(false);setMaxLines(2);setEllipsize(android.text.TextUtils.TruncateAt.END);
            setTextSize(TypedValue.COMPLEX_UNIT_PX,21);
        }
        void message(String text){
            programme=null;
            if(!text.contentEquals(getText()))setText(text);
        }
        void preview(LiveTvData.Programme p,long now,String fallback,boolean paged){
            if(p==null||p.start<=now||p.end<=p.start||android.text.TextUtils.isEmpty(p.title)){
                message(fallback);return;
            }
            String window=paged?fallback:"";
            if(stamp==p.start&&p.title.equals(programme)&&range.equals(window))return;
            stamp=p.start;programme=p.title;range=window;
            if(clock==null)clock=new java.text.SimpleDateFormat("HH:mm",Ui.locale());
            String at=clock.format(new java.util.Date(p.start*1000L));
            // Keep the range and the next programme together, even on a long playlist.
            // Reuse the two caption lines between the paging buttons.
            SpannableStringBuilder line=new SpannableStringBuilder();
            if(paged)line.append(window).append("   ·   ");
            int prefix=line.length();
            line.append(L10n.text("Next")).append("   ").append(at);
            if(paged&&getWidth()>0&&getPaint().measureText(line,0,line.length())>getWidth()-2){
                line.delete(prefix,line.length()).append("→  ").append(at);
            }
            line.append(paged?"\n":"    ");
            line.setSpan(new ForegroundColorSpan(VelaTheme.SECONDARY),0,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int start=line.length();line.append(p.title);
            line.setSpan(new ForegroundColorSpan(VelaTheme.WHITE),start,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            setText(line);
        }
    }
    static final class Information extends FrameLayout {
        final TextView title,channel,remaining;
        private TextView shortcuts;
        final UpNextView next;
        final Timeline rail;
        private View logo;
        private LiveTvData.Programme current,following,replay;
        private String channelName="",onAir="",interval="";
        private LiveTvData.Programme timed;
        private boolean hasArtwork,hasLiveTitle;
        private long shownMinutes=Long.MIN_VALUE;
        private String shownStation="",shownInterval="";
        private float scale=1;

        Information(Context context){
            super(context);
            setBackground(shade());
            channel=label(context,Ui.semibold,VelaTheme.cue(VelaReading.accent(context)));
            title=label(context,Ui.displaySemibold,VelaTheme.WHITE);
            remaining=label(context,Ui.medium,VelaTheme.WHITE);
            remaining.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            title.setLetterSpacing(-.024f);
            title.setSingleLine(false);title.setMaxLines(1);title.setHorizontallyScrolling(false);
            title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
            title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            title.setLineSpacing(0,.98f);
            next=new UpNextView(context);
            rail=new Timeline(context);
            for(View v:new View[]{channel,title,next,rail,remaining})addView(v,new LayoutParams(0,0));
        }
        private static TextView label(Context c,Typeface face,int color){
            TextView t=new TextView(c);
            t.setTypeface(face);t.setTextColor(color);t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER_VERTICAL);t.setSingleLine();
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);legible(t);return t;
        }
        void logo(View view){
            if(logo!=null)removeView(logo);
            logo=view;addView(view,new LayoutParams(0,0));
        }
        void channelName(String name){
            if(name==null)name="";
            if(name.equals(channelName))return;
            channelName=name;shownStation=null;
            // Keep a favourite and a tuner dial visible even when the channel has a logo.
            onAir=name.contains(" · ")?name:(name.startsWith("★ ")?"★ ":"")+L10n.text("On now");
            updateLabel();
        }
        void artAvailable(boolean available){
            if(hasArtwork!=available){hasArtwork=available;updateLabel();}
        }
        private void updateLabel(){
            String station=hasLiveTitle&&hasArtwork?onAir:channelName;
            String slot=hasLiveTitle?interval:"";
            if(station.equals(shownStation)&&slot.equals(shownInterval))return;
            shownStation=station;shownInterval=slot;
            String label=slot.isEmpty()?station:station.isEmpty()?slot:station+"   ·   "+slot;
            channel.setText(label);
            channel.setContentDescription(channelName+(slot.isEmpty()?"":" · "+slot));
        }
        void bind(LiveTvData.Programme on,LiveTvData.Programme after,LiveTvData.Programme archive,long now){
            if(archive!=replay)shownMinutes=Long.MIN_VALUE;
            current=on;following=after;replay=archive;refresh(now);
        }
        private void refresh(long now){
            LiveTvData.Programme on=current!=null&&current.current(now)?current:
                    following!=null&&following.current(now)?following:null;
            if(on!=null&&(on.title==null||on.title.trim().isEmpty()))on=null;
            boolean live=replay==null&&on!=null;
            boolean future=replay==null&&following!=null&&(on==null||following.start>=on.end)
                    &&next.bind(following.title,following.start,following.end,now);
            if(!future)next.bind(null,0,0,now);
            if(timed!=on){
                timed=on;
                interval=on==null?"":time(on.start)+"–"+time(on.end);
            }
            hasLiveTitle=live;updateLabel();
            String programme=replay!=null?replay.title:live?on.title:L10n.text("Programme information unavailable");
            if(!programme.contentEquals(title.getText())){
                title.setText(programme);
                // A fixed-size TextView can redraw new text without remeasuring its parent.
                // Recompute the line count and size once at the programme boundary.
                requestLayout();
            }
            long minutes=live?on.remainingMinutes(now):replay==null?-1:-2;
            if(shownMinutes!=minutes){
                shownMinutes=minutes;
                remaining.setText(replay!=null?L10n.text("Past programme · ")+time(replay.start):
                        live?LiveTvActivity.remainingText(minutes):"");
            }
            boolean newRail=live&&rail.getVisibility()!=VISIBLE;
            rail.setVisibility(live?VISIBLE:GONE);
            rail.value(live?on.progress(now):0,future&&live&&following.start==on.end);
            if(newRail)rail.reveal();
            remaining.setVisibility(live||replay!=null?VISIBLE:GONE);
        }
        /** Only show the two directional actions when the viewer asks for information. */
        void remoteHints(){
            if(getVisibility()!=VISIBLE)return;
            if(shortcuts==null){
                shortcuts=label(getContext(),Ui.medium,VelaTheme.SILVER);
                shortcuts.setText("←  "+L10n.text("Playback controls")+"       "+L10n.text("Channels")+"  →");
                shortcuts.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
                addView(shortcuts,new LayoutParams(0,0));
            }
            shortcuts.setVisibility(VISIBLE);
        }
        void present(){
            if(shortcuts!=null)shortcuts.setVisibility(GONE);
            animate().cancel();setAlpha(1);setVisibility(VISIBLE);
            refresh(System.currentTimeMillis()/1000);
            rail.reveal();
        }
        void fadeOut(){
            if(VelaFocus.reduced(getContext())){setVisibility(GONE);return;}
            animate().alpha(0).setDuration(180).withEndAction(()->setVisibility(GONE)).start();
        }
        @Override public void setVisibility(int visibility){
            if(visibility!=getVisibility()&&visibility!=VISIBLE){
                animate().cancel();setAlpha(1);
                if(shortcuts!=null)shortcuts.setVisibility(GONE);
            }
            super.setVisibility(visibility);
        }
        private void place(View view,int x,int y,int w,int h,int size){
            LayoutParams p=(LayoutParams)view.getLayoutParams();
            p.width=Math.round(w*scale);p.height=Math.round(h*scale);
            p.leftMargin=Math.round(x*scale);p.topMargin=Math.round(y*scale);
            if(size>0){
                TextView t=(TextView)view;float px=size*scale;
                if(Math.abs(t.getTextSize()-px)>.1f)t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px);
            }
        }
        @Override protected void onMeasure(int w,int h){
            scale=Math.min(MeasureSpec.getSize(w)/1920f,MeasureSpec.getSize(h)/1080f);
            boolean withNext=next.getVisibility()==VISIBLE;
            int origin=100,span=1720,split=origin+Math.round(span*Timeline.NEXT);
            // Allocate each programme its own lane. Minutes never chase the playhead.
            int edge=withNext?split:origin+span;
            if(logo!=null)place(logo,origin,818,104,110,0);
            place(channel,230,810,edge-258,38,26);
            place(title,228,850,edge-252,90,0);
            fitTitle(title,(edge-252)*scale,62*scale,39*scale);
            place(next,split+18,810,origin+span-split-18,130,0);
            place(rail,origin,948,span,24,0);
            place(remaining,origin,982,870,42,25);
            if(shortcuts!=null)place(shortcuts,980,982,840,42,23);
            super.onMeasure(w,h);
        }
    }
    /** Bound headline measurement to one TextPaint pass per layout. */
    static void fitTitle(TextView text,float width,float preferred,float minimum){
        if(width<=0||text.length()==0||text.getTextSize()<=0)return;
        float px=text.getTextSize();
        float line=text.getPaint().measureText(text.getText(),0,text.length());
        float fit=line>0?Math.min(preferred,px*(width-3)/line):preferred;
        // A second line fits inside the original title band. The time rail stays anchored.
        int lines=fit<minimum*.91f?2:1;
        float size=lines==2?minimum*.91f:fit;
        if(text.getMaxLines()!=lines)text.setMaxLines(lines);
        if(Math.abs(size-px)>.45f)text.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);
    }
    static void legible(TextView label){
        label.setShadowLayer(3f,0,1.5f,0xEE000000);
    }
    /** Reflow short notices and multi-line recovery actions into the unobscured picture. */
    static final class Notice extends TextView {
        private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean drawer;
        Notice(Context c){
            super(c);
            setGravity(Gravity.CENTER);setTextSize(TypedValue.COMPLEX_UNIT_PX,26);
            setTextColor(VelaTheme.WHITE);setTypeface(Ui.medium);setIncludeFontPadding(false);
            setMaxLines(5);setEllipsize(android.text.TextUtils.TruncateAt.END);
            setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        void drawer(boolean open){
            if(drawer==open)return;
            drawer=open;
            if(getVisibility()==VISIBLE)requestLayout();
        }
        @Override protected void onMeasure(int width,int height){
            float scale=MeasureSpec.getSize(width)/1920f;
            int edge=Math.round((drawer?90:236)*scale);
            int far=drawer?edge+Math.round(696*scale):edge;
            if(getPaddingLeft()!=edge||getPaddingRight()!=far)setPadding(edge,0,far,0);
            super.onMeasure(width,height);
        }
        @Override protected void onDraw(Canvas c){
            android.text.Layout text=getLayout();
            if(text==null||length()==0)return;
            float w=0,center=(getPaddingLeft()+getWidth()-getPaddingRight())*.5f;
            for(int i=0;i<text.getLineCount();i++)w=Math.max(w,text.getLineWidth(i));
            float half=Math.min(text.getWidth(),w)*.5f+getTextSize()*1.25f;
            float radius=text.getLineCount()==1?getTextSize()*1.7f:getTextSize();
            float top=Math.max(1,(getHeight()-text.getHeight())*.5f-getTextSize()*.81f);
            fill.setStyle(Paint.Style.FILL);fill.setColor(0xED1D1D1F);
            c.drawRoundRect(center-half,top,center+half,getHeight()-top,radius,radius,fill);
            fill.setStyle(Paint.Style.STROKE);fill.setColor(0x32FFFFFF);
            c.drawRoundRect(center-half,top,center+half,getHeight()-top,radius,radius,fill);
            super.onDraw(c);
        }
    }

    static final class Signal extends TextView {
        private boolean replay;
        private String quality="";
        Signal(Context c){
            super(c);setSingleLine();setIncludeFontPadding(false);setGravity(Gravity.CENTER);
            setTextSize(TypedValue.COMPLEX_UNIT_PX,18);setTypeface(Ui.semibold);setTextColor(VelaTheme.WHITE);
            setLetterSpacing(.045f);
            GradientDrawable badge=VelaTheme.shape(VelaTheme.PANEL,100);
            setBackground(badge);drawLabel();
        }
        void reset(boolean archived){replay=archived;quality="";drawLabel();}
        void resolution(int height){
            String value=height==2160?"4K UHD":height>0?height+"p":"";
            if(!quality.equals(value)){quality=value;drawLabel();}
        }
        private void drawLabel(){
            String label=replay?Ui.tr("ARQUIVO","REPLAY","ARCHIVO"):Ui.tr("AO VIVO","LIVE","EN DIRECTO");
            SpannableStringBuilder line=new SpannableStringBuilder(replay?"↺  ":"●  ").append(label);
            line.setSpan(new ForegroundColorSpan(replay?VelaTheme.WHITE:VelaTheme.cue(VelaReading.accent(getContext()))),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if(!quality.isEmpty()){
                int start=line.length();line.append("   ·   ").append(quality);
                line.setSpan(new ForegroundColorSpan(VelaTheme.SECONDARY),start,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            setText(line);setContentDescription(label+(quality.isEmpty()?"":", "+quality));
        }
        @Override protected void onMeasure(int w,int h){
            int pad=Math.round(getTextSize()*1.05f);
            if(getPaddingLeft()!=pad)setPadding(pad,0,pad,0);
            super.onMeasure(w,h);
        }
    }
    static final class Timeline extends View {
        static final float NEXT=.70f;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int progress;
        private final int elapsedColor;
        private boolean next;
        private float reveal=1;
        private android.animation.ValueAnimator entrance;
        Timeline(Context c){super(c);elapsedColor=VelaTheme.cue(VelaReading.accent(c));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void value(int elapsed,boolean hasNext){
            if(progress==elapsed&&next==hasNext)return;
            progress=Math.max(0,Math.min(1000,elapsed));next=hasNext;invalidate();
        }
        float position(){return (next?NEXT:1f)*progress/1000f;}
        void reveal(){
            if(entrance!=null)entrance.cancel();
            if(!isShown()||VelaFocus.reduced(getContext())){reveal=1;invalidate();return;}
            if(entrance==null){
                entrance=android.animation.ValueAnimator.ofFloat(0,1);entrance.setDuration(260);
                entrance.setInterpolator(new android.view.animation.DecelerateInterpolator());
                entrance.addUpdateListener(a->{reveal=(float)a.getAnimatedValue();invalidate();});
            }
            entrance.start();
        }
        @Override protected void onVisibilityChanged(View v,int state){
            super.onVisibilityChanged(v,state);
            if(state!=VISIBLE&&entrance!=null){entrance.cancel();reveal=1;}
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),mid=getHeight()/2f,stroke=Math.max(1,mid*.21f),r=mid*.58f;
            float end=next?w*NEXT:w,head=Math.max(r*1.35f,Math.min(end-r*1.35f,w*position()));
            int save=c.save();c.clipRect(0,0,end*reveal,getHeight());
            paint.setColor(0x54FFFFFF);c.drawRoundRect(0,mid-stroke,end,mid+stroke,stroke,stroke,paint);
            paint.setColor(elapsedColor);c.drawRoundRect(0,mid-stroke,head,mid+stroke,stroke,stroke,paint);
            paint.setColor(0xFF171719);c.drawCircle(head,mid,r*1.35f,paint);
            paint.setColor(elapsedColor);c.drawCircle(head,mid,r,paint);c.restoreToCount(save);
        }
    }
    // Sample only the small software logo. Ignore transparent padding and bright, saturated brand inks.
    static boolean needsContrast(Bitmap bitmap){
        if(bitmap==null||bitmap.getConfig()==Bitmap.Config.HARDWARE)return false;
        int count=0,dark=0;
        int dx=Math.max(1,bitmap.getWidth()/12),dy=Math.max(1,bitmap.getHeight()/12);
        for(int y=dy/2;y<bitmap.getHeight();y+=dy)for(int x=dx/2;x<bitmap.getWidth();x+=dx){
            int pixel=bitmap.getPixel(x,y);
            if(Color.alpha(pixel)<135)continue;
            count++;
            if(Color.luminance(pixel)<.105f)dark++;
        }
        return count>1&&dark*10>=count*6;
    }
    static String time(long seconds){return new java.text.SimpleDateFormat("HH:mm",Ui.locale()).format(new java.util.Date(seconds*1000));}
    static Drawable row(Context c,boolean focus){return VelaTheme.row(focus,VelaReading.accent(c));}
    static void tab(TextView v,boolean selected){
        v.setSelected(selected);control(v,selected,true);
    }
    static void control(TextView v,boolean selected,boolean quiet){
        boolean focus=v.hasFocus();
        int accent=VelaReading.accent(v.getContext()),cue=VelaTheme.cue(accent);
        v.setTextColor(focus?VelaTheme.INK:selected?cue:quiet?VelaTheme.SECONDARY:VelaTheme.WHITE);
        if(focus||(!selected&&!quiet)){
            v.setBackground(VelaTheme.pill(focus,accent));
            return;
        }
        v.setBackground(selected?VelaTheme.shape(0x32FFFFFF,40):null);
    }
}
