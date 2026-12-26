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
    static final class Information extends FrameLayout {
        final TextView title,channel,remaining;
        final UpNextView next;
        final Timeline rail;
        private View logo;
        private LiveTvData.Programme current,following,replay;
        private String channelName="",interval="";
        private LiveTvData.Programme timed;
        private boolean hasArtwork,hasLiveTitle;
        private float scale=1;

        Information(Context context){
            super(context);
            setBackground(shade());
            channel=label(context,Ui.semibold,VelaTheme.cue(VelaReading.accent(context)));
            title=label(context,Ui.displaySemibold,VelaTheme.WHITE);
            remaining=label(context,Ui.medium,VelaTheme.WHITE);
            remaining.setGravity(Gravity.CENTER);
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
            channelName=name;channel.setContentDescription(name);
            updateLabel();
        }
        void artAvailable(boolean available){
            if(hasArtwork!=available){hasArtwork=available;updateLabel();}
        }
        private void updateLabel(){
            String station=hasLiveTitle&&hasArtwork?L10n.text("On now"):channelName;
            channel.setText(hasLiveTitle&&!interval.isEmpty()?station+"   ·   "+interval:station);
        }
        void bind(LiveTvData.Programme on,LiveTvData.Programme after,LiveTvData.Programme archive,long now){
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
            title.setText(replay!=null?replay.title:live?on.title:L10n.text("Programme information unavailable"));
            remaining.setText(replay!=null?L10n.text("Past programme · ")+time(replay.start):
                    live?LiveTvActivity.remainingText(on.remainingMinutes(now)):"");
            boolean newRail=live&&rail.getVisibility()!=VISIBLE;
            rail.setVisibility(live?VISIBLE:GONE);
            rail.value(live?on.progress(now):0,future&&live&&following.start==on.end);
            if(newRail)rail.reveal();
            remaining.setVisibility(live||replay!=null?VISIBLE:GONE);
            requestLayout();
        }
        void present(){
            animate().cancel();setAlpha(1);setVisibility(VISIBLE);
            refresh(System.currentTimeMillis()/1000);
            rail.reveal();
        }
        void fadeOut(){
            if(!android.animation.ValueAnimator.areAnimatorsEnabled()){setVisibility(GONE);return;}
            animate().alpha(0).setDuration(180).withEndAction(()->setVisibility(GONE)).start();
        }
        @Override public void setVisibility(int visibility){
            if(visibility!=getVisibility()&&visibility!=VISIBLE){
                animate().cancel();setAlpha(1);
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
            if(logo!=null)place(logo,origin,850,88,96,0);
            place(channel,216,839,(withNext?split:1820)-246,36,24);
            place(title,214,878,(withNext?split:1820)-244,74,60);
            place(next,split,840,1820-split,93,0);
            place(rail,origin,965,span,24,0);
            int head=origin+Math.round(span*rail.position());
            float timingWidth=remaining.getPaint().measureText(remaining.getText(),0,remaining.length());
            int labelWidth=replay==null?Math.min(span,24+Math.round(timingWidth*23/remaining.getTextSize())):800;
            int left=replay!=null?origin:Math.max(origin,Math.min(head-labelWidth/2,1820-labelWidth));
            remaining.setGravity(replay!=null?Gravity.LEFT|Gravity.CENTER_VERTICAL:Gravity.CENTER);
            place(remaining,left,996,labelWidth,34,23);
            super.onMeasure(w,h);
        }
    }
    static void legible(TextView label){
        label.setShadowLayer(3f,0,1.5f,0xEE000000);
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
        private android.graphics.LinearGradient tail;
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
            if(!isShown()||!android.animation.ValueAnimator.areAnimatorsEnabled()){reveal=1;invalidate();return;}
            if(entrance==null){
                entrance=android.animation.ValueAnimator.ofFloat(0,1);entrance.setDuration(400);
                entrance.setInterpolator(new android.view.animation.DecelerateInterpolator());
                entrance.addUpdateListener(a->{reveal=(float)a.getAnimatedValue();invalidate();});
            }
            entrance.start();
        }
        @Override protected void onVisibilityChanged(View v,int state){
            super.onVisibilityChanged(v,state);
            if(state!=VISIBLE&&entrance!=null){entrance.cancel();reveal=1;}
        }
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            if(w>0)tail=new android.graphics.LinearGradient(w*NEXT,0,w,0,0x66FFFFFF,0x00FFFFFF,android.graphics.Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),mid=getHeight()/2f,stroke=Math.max(1,mid*.21f),r=mid*.58f;
            float end=next?w*NEXT:w,head=Math.max(r*1.35f,Math.min(w-r*1.35f,w*position()));
            int save=c.save();c.clipRect(0,0,w*reveal,getHeight());
            paint.setColor(0x54FFFFFF);c.drawRoundRect(0,mid-stroke,end,mid+stroke,stroke,stroke,paint);
            if(next){
                paint.setColor(0xFFFFFFFF);paint.setShader(tail);c.drawRect(end,mid-stroke,w,mid+stroke,paint);paint.setShader(null);
                paint.setColor(0xB0FFFFFF);c.drawRect(end-stroke,mid*.26f,end+stroke,mid+stroke,paint);
            }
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
        v.setBackground(selected?new Underline(cue):null);
    }
    private static final class Underline extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Underline(int cue){pen.setColor(cue);}
        public void draw(Canvas c){
            android.graphics.Rect b=getBounds();
            float x=b.exactCenterX(),d=b.height()*.39f,h=Math.max(2,b.height()*.065f);
            c.drawRoundRect(x-d,b.bottom-h,x+d,b.bottom,h/2,h/2,pen);
        }
        public void setAlpha(int a){pen.setAlpha(a);}
        public void setColorFilter(android.graphics.ColorFilter f){pen.setColorFilter(f);}
        public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
}
