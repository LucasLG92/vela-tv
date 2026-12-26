package tv.vela.launcher;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.TabStopSpan;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A bounded, native content sheet. Owners supply existing metadata and own every request. */
final class VelaContentDetails extends FrameLayout {
    final ImageView image;final TextView heading,metadata,description;final LinearLayout actions;private final ScrollView scroll,synopsis;private ProgressBar progressBar;private TextView eventState,eventHint;private boolean broadcast,hasArtwork;private Drawable artworkBackground;private int artworkLeft=-1;java.util.function.BooleanSupplier ready=()->true;
    VelaContentDetails(Context c,String title,String meta,String summary,float progress){super(c);setBackground(VelaTheme.panel());setPadding(34,28,34,28);image=new Artwork(c);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackground(VelaTheme.shape(VelaTheme.CARD,18));image.setClipToOutline(true);put(image,0,0,320,480);heading=text(title,38,VelaTheme.WHITE);heading.setTypeface(Ui.displayMedium);heading.setMaxLines(2);put(heading,358,0,962,92);metadata=text(meta,20,VelaTheme.SECONDARY);metadata.setMaxLines(2);put(metadata,358,104,962,62);description=text(summary.isEmpty()?L10n.text("No description supplied by this source."):summary,22,VelaTheme.SECONDARY);description.setGravity(Gravity.TOP);description.setPadding(12,10,12,14);synopsis=new ScrollView(c);synopsis.setVerticalScrollBarEnabled(true);synopsis.setScrollBarSize(3);synopsis.setOverScrollMode(OVER_SCROLL_NEVER);synopsis.setFocusable(true);synopsis.setDefaultFocusHighlightEnabled(false);synopsis.setContentDescription(L10n.text("Synopsis"));synopsis.addView(description,new ScrollView.LayoutParams(-1,-2));synopsis.setOnFocusChangeListener((v,f)->{synopsis.setBackground(VelaTheme.shape(f?Appearance.accent(c):Color.TRANSPARENT,16));description.setTextColor(f?VelaTheme.INK:VelaTheme.SECONDARY);});put(synopsis,346,172,974,166);
        if(progress>=0){ProgressBar bar=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);progressBar=bar;bar.setMax(1000);bar.setProgress((int)(Math.max(0,Math.min(1,progress))*1000));bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Appearance.accent(c)));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x28FFFFFF));put(bar,358,350,962,6);}
        scroll=new ScrollView(c);scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(OVER_SCROLL_NEVER);actions=new ActionLayout(c);actions.setOrientation(LinearLayout.VERTICAL);actions.setPadding(2,4,2,22);scroll.addView(actions);put(scroll,358,378,962,338);if(VelaReading.scale(c)>1.1f){heading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.min(42,38*VelaReading.scale(c)));move(heading,358,0,962,104);move(metadata,358,118,962,66);move(synopsis,346,188,974,150);}}
    private boolean library,chapters,video,noSynopsis;
    private static final int COVER=456, COLUMN=526, COPY=910, ACTIONS_END=718;
    void chapters(){
        chapters=true;
        cinema();
    }
    void cinema(){
        library=true;
        setBackground(null);
        move(image,0,10,COVER,COVER*3/2);
        image.setBackground(VelaTheme.shape(VelaTheme.PANEL,26));
        android.graphics.drawable.GradientDrawable edge=VelaTheme.shape(Color.TRANSPARENT,26);
        edge.setStroke(2,VelaTheme.LINE);
        image.setForeground(edge);

        // Align the title, reading column and the first action with a single leading edge.
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTypeface(Ui.displaySemibold);
        heading.setLetterSpacing(-.024f);
        heading.setAutoSizeTextTypeUniformWithConfiguration(36,78,2,android.util.TypedValue.COMPLEX_UNIT_PX);
        heading.setShadowLayer(5,0,2,0x60000000);
        move(heading,COLUMN-2,14,1018,114);
        float scale=VelaReading.scale(getContext());
        metadata.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,24*scale);
        metadata.setTextColor(VelaTheme.cue(Appearance.accent(getContext())));
        metadata.setEllipsize(TextUtils.TruncateAt.END);
        metadata.setShadowLayer(4,0,1,0xB0000000);
        move(metadata,COLUMN,136,1000,LayoutParams.WRAP_CONTENT);
        description.setTypeface(Ui.regular);
        description.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,26*scale);
        description.setLineSpacing(6,1);
        description.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        description.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        description.setTextColor(VelaTheme.WHITE);
        description.setShadowLayer(5,0,1,0xB0000000);
        description.setPadding(12,10,22,10);
        synopsis.setScrollbarFadingEnabled(false);
        synopsis.setOnFocusChangeListener((v,focus)->{
            v.setBackground(focus?VelaTheme.shape(VelaTheme.pearl(Appearance.accent(getContext())),18):null);
            description.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);
            if(focus)description.setShadowLayer(0,0,0,0);
            else description.setShadowLayer(5,0,1,0xB0000000);
        });
        move(synopsis,COLUMN-12,180,COPY+34,144);
        if(progressBar!=null)move(progressBar,0,712,COVER,6);
        move(scroll,COLUMN-2,330,chapters?924:750,388);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollBarSize(4);
        scroll.setScrollbarFadingEnabled(false);
        actions.setPadding(2,4,16,6);
    }
    // Metadata and copy can arrive asynchronously. Measure the natural height first, then
    // give all remaining space to actions. A short plot never creates an empty scroll stop.
    @Override protected void measureChildWithMargins(View child,int widthSpec,int widthUsed,
                                                      int heightSpec,int heightUsed){
        if(library&&!noSynopsis&&!(video&&artworkLeft==2)){
            if(child==synopsis){
                LayoutParams lp=(LayoutParams)child.getLayoutParams();
                lp.topMargin=((LayoutParams)metadata.getLayoutParams()).topMargin+metadata.getMeasuredHeight()+14;
                int lines=chapters||description.getTextSize()>29?2:3;
                int limit=lines*description.getLineHeight()+description.getPaddingTop()+description.getPaddingBottom()
                        -Math.round(description.getLineSpacingExtra());
                child.measure(MeasureSpec.makeMeasureSpec(lp.width,MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
                return;
            }
            if(child==scroll){
                LayoutParams lp=(LayoutParams)child.getLayoutParams();
                lp.topMargin=((LayoutParams)synopsis.getLayoutParams()).topMargin+synopsis.getMeasuredHeight()+22;
                lp.height=ACTIONS_END-lp.topMargin;
            }
        }
        super.measureChildWithMargins(child,widthSpec,widthUsed,heightSpec,heightUsed);
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        super.onLayout(changed,left,top,right,bottom);
        if(!library||noSynopsis)return;
        boolean overflows=description.getHeight()>synopsis.getHeight();
        if(overflows==synopsis.isFocusable())return;
        if(!overflows&&synopsis.hasFocus())actions.requestFocus();
        synopsis.setFocusable(overflows);
    }
    /** Guide detail, in the same canvas: two primary controls and one quiet secondary row. */
    void broadcast(boolean artwork){
        broadcast=true;setBackground(VelaTheme.panel());hasArtwork=artwork;artworkBackground=image.getBackground();((ActionLayout)actions).compact=true;actions.setPadding(0,0,0,0);
        move(image,942,4,346,200);move(synopsis,-12,222,1300,96);move(scroll,0,340,1320,196);
        if(eventState==null){eventState=text("",18,VelaTheme.WHITE);eventState.setPadding(12,0,16,0);eventState.setBackground(VelaTheme.shape(VelaTheme.SELECTED,12));eventState.setCompoundDrawablePadding(10);eventState.setCompoundDrawablesRelative(new ClockMark(VelaTheme.WHITE),null,null,null);eventState.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);eventState.setVisibility(INVISIBLE);addView(eventState);eventHint=text("",17,VelaTheme.SECONDARY);eventHint.setMaxLines(2);put(eventHint,0,550,1320,48);}
        positionArtwork();
        if(progressBar!=null){
            move(progressBar,0,322,1320,4);
            move(scroll,0,356,1320,186);
        }
    }
    void video(boolean empty){
        video=true;
        noSynopsis=empty;
        if(empty){
            synopsis.setVisibility(GONE);
            move(scroll,COLUMN-2,224,750,510);
        }
        positionArtwork();
    }
    private void positionVideo(){
        Drawable d=image.getDrawable();
        if(d==null||d.getIntrinsicHeight()<=0)return;
        float ratio=(float)d.getIntrinsicWidth()/d.getIntrinsicHeight();
        if(ratio<1.20f||artworkLeft==2)return;
        artworkLeft=2;
        // A video still is the cover. Keep the whole frame, with its own progress line.
        int width=608,height=Math.round(width/ratio);
        int y=300-height/2;
        move(image,0,y,width,height);
        if(progressBar!=null)move(progressBar,0,y+height+20,width,5);
        metadata.setSingleLine();
        metadata.setEllipsize(TextUtils.TruncateAt.END);
        move(metadata,0,y+height+(progressBar==null?12:34),width,48);
        int right=680;
        move(heading,right,0,860,156);
        heading.setAutoSizeTextTypeUniformWithConfiguration(34,62,2,android.util.TypedValue.COMPLEX_UNIT_PX);
        if(!noSynopsis)move(synopsis,right-12,180,860,116);
        int top=noSynopsis?198:318;
        move(scroll,right-2,top,728,746-top);
    }
    private void positionArtwork(){
        if(video){positionVideo();return;}
        if(!broadcast)return;
        Drawable d=image.getDrawable();
        boolean show=hasArtwork&&d!=null;
        // Only landscape programme photos bleed to the edge. Keep posters and logos intact.
        boolean wide=show&&image.getPaddingLeft()==0&&d.getIntrinsicHeight()>0
                &&d.getIntrinsicWidth()>=1.35f*d.getIntrinsicHeight();
        int style=wide?2:show?1:0;
        if(style==artworkLeft)return;
        artworkLeft=style;
        setClipToPadding(!wide);setClipToOutline(wide);
        image.setVisibility(hasArtwork?VISIBLE:GONE);
        image.setBackground(show&&!wide?artworkBackground:null);
        image.setClipToOutline(!wide);
        image.setScaleType(wide?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
        if(wide)move(image,806,-28,550,266);
        else move(image,942,4,346,200);
        heading.setAutoSizeTextTypeUniformWithConfiguration(31,50,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        move(heading,0,0,wide?798:show?902:1320,100);
        move(metadata,2,110,wide?798:show?890:1320,44);
        if(eventState!=null){
            LayoutParams state=new LayoutParams(-2,38);
            state.leftMargin=0;state.topMargin=166;eventState.setLayoutParams(state);
        }
    }
    private final class Artwork extends ImageView {
        private final Paint wash=new Paint();
        private LinearGradient left,bottom;
        Artwork(Context c){super(c);}
        @Override public void setImageDrawable(Drawable d){super.setImageDrawable(d);positionArtwork();}
        @Override public void setImageBitmap(Bitmap b){super.setImageBitmap(b);positionArtwork();}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            if(!broadcast||w==0||h==0)return;
            int panel=VelaTheme.PANEL,transparent=panel&0x00FFFFFF;
            left=new LinearGradient(0,0,w*.51f,0,panel,transparent,Shader.TileMode.CLAMP);
            bottom=new LinearGradient(0,h*.57f,0,h,transparent,panel,Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(!broadcast||artworkLeft!=2||left==null)return;
            wash.setShader(left);c.drawRect(0,0,getWidth(),getHeight(),wash);
            wash.setShader(bottom);c.drawRect(0,0,getWidth(),getHeight(),wash);
        }
    }
    static Drawable programmeScrim(){return new ProgrammeShade();}
    /** Edge-transparent shader: dim the guide without a rectangular seam or a blurred bitmap. */
    private static final class ProgrammeShade extends Drawable {
        private final Paint paint=new Paint();
        @Override protected void onBoundsChange(Rect b){
            if(b.isEmpty())return;
            // Keep the guide text behind the dialog quiet even at the left and right margins.
            if(android.os.Build.VERSION.SDK_INT>=28){
                Shader across=new LinearGradient(0,0,b.width(),0,
                        new int[]{0,0xf6090a0d,0xf6090a0d,0},new float[]{0,.04f,.96f,1},Shader.TileMode.CLAMP);
                Shader down=new LinearGradient(0,0,0,b.height(),
                        new int[]{0,Color.WHITE,Color.WHITE,0},new float[]{0,.105f,.85f,1},Shader.TileMode.CLAMP);
                paint.setShader(new ComposeShader(across,down,PorterDuff.Mode.DST_IN));
            }else{
                RadialGradient shade=new RadialGradient(0,0,1,new int[]{0xf6090a0d,0xf6090a0d,0},new float[]{0,.84f,1},Shader.TileMode.CLAMP);
                Matrix matrix=new Matrix();matrix.setScale(b.width()/2f,b.height()/2f);
                matrix.postTranslate(b.exactCenterX(),b.exactCenterY());shade.setLocalMatrix(matrix);paint.setShader(shade);
            }
        }
        public void draw(Canvas c){c.drawRect(getBounds(),paint);}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    void listActions(){((ActionLayout)actions).compact=false;actions.setPadding(2,4,2,22);scroll.setVerticalScrollBarEnabled(true);}
    void notice(String value){if(eventState!=null){eventState.setText(value);eventState.setVisibility(value.isEmpty()?INVISIBLE:VISIBLE);}}
    void broadcastProgress(float value){
        if(!broadcast||progressBar==null)return;
        progressBar.setVisibility(value<0?INVISIBLE:VISIBLE);
        if(value>=0)progressBar.setProgress(Math.round(value*1000));
    }
    void hint(String value){if(eventHint!=null)eventHint.setText(value);}
    void updateAction(TextView view,String label){if(view instanceof Action){Action a=(Action)view;a.title=label;a.paintFocus(a.hasFocus());}}
    void clockAction(TextView view){if(view instanceof Action){((Action)view).clock=true;((Action)view).paintFocus(view.hasFocus());}}
    @Override public View focusSearch(View focused,int direction){View next=FocusFinder.getInstance().findNextFocus(this,focused,direction);return next==null?focused:next;}
    private void move(View v,int x,int y,int w,int h){LayoutParams lp=new LayoutParams(w,h);lp.leftMargin=x;lp.topMargin=y;v.setLayoutParams(lp);}
    private TextView text(String value,int size,int color){TextView v=new TextView(getContext());v.setText(value);v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(getContext()));v.setTextColor(color);v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void put(View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;addView(v,p);}
    TextView action(String title,String detail,Runnable click){
        return action(null,title,detail,click);
    }
    TextView action(VelaTheme.Mark mark,String title,String detail,Runnable click){
        Action v=new Action(getContext(),mark,title,detail,actions.getChildCount());
        v.setOnClickListener(w->{if(ready.getAsBoolean())click.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                library&&!chapters?LayoutParams.WRAP_CONTENT:LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
        lp.bottomMargin=library?8:4;
        actions.addView(v,lp);
        return v;
    }
    private final class Action extends TextView {
        String title;
        final String detail;
        final VelaTheme.Mark mark;
        boolean clock;
        final boolean primary;
        Action(Context c,VelaTheme.Mark mark,String title,String detail,int index){
            super(c);
            this.mark=mark;
            this.title=title;
            this.detail=detail;
            primary=index<2;
            setTypeface(library&&!chapters&&mark==VelaTheme.Mark.PLAY?Ui.displaySemibold:Ui.medium);
            setIncludeFontPadding(false);
            int size=library?24:broadcast&&!primary?20:22;
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(c));
            setMinHeight(library?74:broadcast&&!primary?62:72);
            setGravity(broadcast?Gravity.CENTER:Gravity.CENTER_VERTICAL);
            if(library)setPadding(24,12,chapters?22:30,12);
            else if(broadcast){
                setPadding(20,12,20,12);
                setMaxLines(2);
                setEllipsize(TextUtils.TruncateAt.END);
            }else{
                setPadding(20,15,20,15);
                setBackground(VelaTheme.option(Appearance.accent(c)));
            }
            setFocusable(true);
            setFocusableInTouchMode(true);
            setDefaultFocusHighlightEnabled(false);
            setId(View.generateViewId());
            setOnFocusChangeListener((v,f)->paintFocus(f));
            paintFocus(false);
        }
        // A tab stop gives short episode rows a trailing metadata column without another
        // TextView per episode. Fall back to the full two-line label for long names.
        private boolean chapterLine(boolean focused){
            if(!chapters||detail.isEmpty()||title.indexOf('\n')>=0||detail.indexOf('\n')>=0)return false;
            int width=scroll.getLayoutParams().width-actions.getPaddingLeft()-actions.getPaddingRight()
                    -getCompoundPaddingLeft()-getCompoundPaddingRight();
            float scale=.84f;
            int tab=width-(int)Math.ceil(getPaint().measureText(detail)*scale)-8;
            if(tab<getPaint().measureText(title)+48)return false;
            SpannableString line=new SpannableString(title+"\t"+detail);
            int start=title.length()+1;
            line.setSpan(new TabStopSpan.Standard(tab),0,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setSpan(new RelativeSizeSpan(scale),start,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int secondary=focused?0xFF404748:VelaReading.prefs(getContext()).getBoolean("contrast",false)
                    ?VelaTheme.WHITE:VelaTheme.SECONDARY;
            line.setSpan(new ForegroundColorSpan(secondary),start,line.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
            setText(line);
            return true;
        }
        void paintFocus(boolean focused){
            if(broadcast){
                setText(title);
                setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
                setBackground(focused?VelaTheme.shape(Appearance.accent(getContext()),18)
                        :primary?VelaTheme.shape(VelaTheme.RAISED,18):VelaTheme.row(false,Appearance.accent(getContext())));
                if(clock){
                    setCompoundDrawablePadding(12);
                    setCompoundDrawablesRelative(new ClockMark(focused?VelaTheme.INK:VelaTheme.WHITE),null,null,null);
                }
            }else{
                if(library){
                    setBackground(focused?VelaTheme.shape(VelaTheme.pearl(Appearance.accent(getContext())),chapters?20:38):null);
                    if(mark!=null)VelaTheme.icon(this,mark,27,focused?VelaTheme.INK:VelaTheme.SECONDARY);
                    setCompoundDrawablePadding(16);
                }
                if(library&&detail.isEmpty()){
                    if(!TextUtils.equals(getText(),title))setText(title);
                    setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
                }else if(!chapterLine(focused))VelaTheme.rowText(this,title,detail,focused);
            }
            setContentDescription(title);
        }
    }
    private static final class ClockMark extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int color;
        ClockMark(int color){this.color=color;setBounds(0,0,22,22);}
        public void draw(Canvas c){paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.6f);paint.setStrokeCap(Paint.Cap.ROUND);Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/22f,b.height()/22f);c.drawCircle(11,11,8,paint);c.drawLine(11,6.5f,11,11,paint);c.drawLine(11,11,14.5f,13,paint);c.restore();}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private final class ActionLayout extends LinearLayout {
        boolean compact;private int firstHeight,secondHeight;
        ActionLayout(Context c){super(c);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){if(!compact){super.onMeasure(widthSpec,heightSpec);return;}int width=MeasureSpec.getSize(widthSpec),count=getChildCount(),first=Math.min(2,count),second=Math.max(0,count-first);firstHeight=secondHeight=0;for(int i=0;i<count;i++){int columns=i<first?first:second;View child=getChildAt(i);child.measure(MeasureSpec.makeMeasureSpec((width-12*(columns-1))/columns,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));if(i<first)firstHeight=Math.max(firstHeight,child.getMeasuredHeight());else secondHeight=Math.max(secondHeight,child.getMeasuredHeight());}setMeasuredDimension(width,firstHeight+(second>0?12+secondHeight:0));}
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){if(!compact){super.onLayout(changed,l,t,r,b);return;}int count=getChildCount(),first=Math.min(2,count),second=Math.max(0,count-first);for(int i=0;i<count;i++){boolean top=i<first;int columns=top?first:second,column=top?i:i-first,width=(getWidth()-12*(columns-1))/columns,x=column*(width+12),y=top?0:firstHeight+12;getChildAt(i).layout(x,y,x+width,y+(top?firstHeight:secondHeight));}}
    }
}
