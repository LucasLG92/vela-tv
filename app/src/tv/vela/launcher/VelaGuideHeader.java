package tv.vela.launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** One programme summary for the two guide hosts. Coordinates are relative to the time ruler. */
final class VelaGuideHeader {
    private static final int WIDTH=946, MARK=96, INDENT=120;
    private final TextView station,title,state,prompt,next;
    private final View progress;
    private final int left,base;
    private TextView contextTitle,contextBody;
    private final VelaGuideBackdrop photo;
    private LiveTvData.Programme pending;
    private TvTimelineView pendingGrid;
    private boolean command;

    // One shape across three independent D-pad targets. No overlay or extra view hierarchy.
    private static final class Segment extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int index;
        private final int pearl;
        private boolean focused;
        Segment(int index,int accent){this.index=index;pearl=VelaTheme.pearl(accent);}
        @Override public void draw(Canvas canvas){
            Rect r=getBounds();
            float radius=r.height()*.5f;
            int save=canvas.save();
            canvas.clipRect(r);
            pen.setColor(0xe52b2b2e);
            canvas.drawRoundRect(index==0?r.left:r.left-radius,r.top,index==2?r.right:r.right+radius,r.bottom,radius,radius,pen);
            if(focused){
                pen.setColor(pearl);
                canvas.drawRoundRect(r.left,r.top,r.right,r.bottom,radius,radius,pen);
            }else if(index<2){
                pen.setColor(0x32ffffff);
                canvas.drawRect(r.right-1,r.top+12,r.right,r.bottom-12,pen);
            }
            canvas.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(ColorFilter filter){pen.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    /** Local three-option sheet, shared by guide sources and the antenna toolbar. */
    static final class Menu extends FrameLayout {
        private final int accent;
        private final TextView[] items=new TextView[3];
        private final TextView check;
        private final Paint wash=new Paint();
        private final int selected;
        private final int column=526,top=288,width=644;
        Menu(android.content.Context c,String name,int selected){
            super(c);
            this.selected=selected;
            accent=VelaReading.accent(c);
            setWillNotDraw(false);
            // Fade to zero on all four boundaries of the embedded 1790 × 940 content area.
            android.graphics.RadialGradient fade=new android.graphics.RadialGradient(895,470,469,
                new int[]{0xf0090a0d,0xc0090a0d,0x00090a0d},new float[]{0,.63f,1},android.graphics.Shader.TileMode.CLAMP);
            android.graphics.Matrix transform=new android.graphics.Matrix();
            transform.setScale(1.9f,1,895,470);
            fade.setLocalMatrix(transform);wash.setShader(fade);
            TextView title=new TextView(c);
            line(title,34,Ui.displaySemibold,VelaTheme.WHITE);title.setText(name);
            add(title,48,20,width-96,60);
            check=selected<0?null:new TextView(c);
            if(check!=null){
                check.setText("✓");check.setGravity(Gravity.CENTER);check.setTypeface(Ui.semibold);
                check.setIncludeFontPadding(false);check.setTextSize(TypedValue.COMPLEX_UNIT_PX,24);
                check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
        }
        private void add(View child,int x,int y,int w,int h){
            LayoutParams lp=new LayoutParams(w,h);lp.leftMargin=column+x;lp.topMargin=top+y;
            addView(child,lp);
        }
        void item(int index,String label,VelaTheme.Mark mark,Runnable run){
            TextView v=new TextView(getContext());
            items[index]=v;
            v.setText(label);v.setId(View.generateViewId());
            v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);
            v.setSelected(index==selected);
            line(v,28,Ui.medium,VelaTheme.WHITE);
            v.setPadding(26,0,selected==index?96:26,0);
            v.setOnClickListener(view->run.run());
            v.setOnFocusChangeListener((view,focus)->style(v,mark,focus));
            style(v,mark,false);
            int y=95+index*90;
            add(v,22,y,width-44,82);
            if(index==selected)add(check,width-88,y+23,36,36);
            if(index==items.length-1){
                for(int n=0;n<items.length;n++){
                    items[n].setNextFocusUpId(items[Math.max(0,n-1)].getId());
                    items[n].setNextFocusDownId(items[Math.min(items.length-1,n+1)].getId());
                    items[n].setNextFocusLeftId(items[n].getId());
                    items[n].setNextFocusRightId(items[n].getId());
                }
            }
        }
        void focusChoice(){items[Math.max(0,selected)].requestFocus();}
        @Override public boolean dispatchKeyEvent(android.view.KeyEvent event){
            int key=event.getKeyCode();
            if(key==android.view.KeyEvent.KEYCODE_DPAD_LEFT||key==android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                    ||key==android.view.KeyEvent.KEYCODE_DPAD_UP&&items[0].hasFocus()
                    ||key==android.view.KeyEvent.KEYCODE_DPAD_DOWN&&items[items.length-1].hasFocus())return true;
            return super.dispatchKeyEvent(event);
        }
        private void style(TextView v,VelaTheme.Mark mark,boolean focus){
            int color=focus?VelaTheme.INK:VelaTheme.WHITE;
            v.setTextColor(color);v.setBackground(focus?VelaTheme.shape(VelaTheme.pearl(accent),20):null);
            VelaTheme.icon(v,mark,30,focus?color:VelaTheme.SILVER);
            v.setCompoundDrawablePadding(23);
            if(v.isSelected()){
                check.setTextColor(focus?VelaTheme.pearl(accent):VelaTheme.INK);
                check.setBackground(VelaTheme.shape(focus?VelaTheme.INK:VelaTheme.cue(accent),18));
            }
        }
        @Override protected void onDraw(Canvas c){
            c.drawRect(0,0,getWidth(),getHeight(),wash);
            pen.setColor(0xFF202023);
            c.drawRoundRect(column,top,column+width,top+381,36,36,pen);
            pen.setColor(VelaTheme.LINE);pen.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(column,top,column+width,top+381,36,36,pen);
            pen.setStyle(Paint.Style.FILL);
            for(int i=1;i<3;i++){
                float y=top+91+90*i;
                c.drawRect(column+48,y,column+width-48,y+1,pen);
            }
        }
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    static void action(TextView button,VelaTheme.Mark icon,int index){
        Segment background=new Segment(index,VelaReading.accent(button.getContext()));
        View.OnFocusChangeListener original=button.getOnFocusChangeListener();
        button.setPadding(22,0,22,0);
        button.setHorizontallyScrolling(false);
        button.setAutoSizeTextTypeUniformWithConfiguration(16,21,1,TypedValue.COMPLEX_UNIT_PX);
        button.setOnFocusChangeListener((v,focus)->{
            if(original!=null)original.onFocusChange(v,focus);
            actionStyle(button,icon,background,focus);
        });
        actionStyle(button,icon,background,button.hasFocus());
        if(icon==null)return;
        // Centre icon and label as a single unit, including translated toolbar actions.
        button.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l==or-ol)return;
            android.text.TextPaint ink=new android.text.TextPaint(button.getPaint());
            ink.setTextSize(21);
            int copy=(int)Math.ceil(android.text.Layout.getDesiredWidth(button.getText(),ink));
            int pad=Math.max(15,(r-l-copy-22-button.getCompoundDrawablePadding())/2);
            if(button.getPaddingLeft()!=pad)button.setPadding(pad,0,pad,0);
        });
    }
    private static void actionStyle(TextView button,VelaTheme.Mark icon,Segment background,boolean focused){
        background.focused=focused;
        button.setBackground(background);
        button.setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
        if(icon!=null)VelaTheme.icon(button,icon,22,focused?VelaTheme.INK:VelaTheme.SILVER);
    }

    VelaGuideHeader(int left,int ruler,TextView station,TextView title,TextView state,View progress,TextView prompt,TextView next,VelaGuideBackdrop photo){
        this.left=left;this.base=ruler-213;this.photo=photo;
        this.station=station;this.title=title;this.state=state;
        this.progress=progress;this.prompt=prompt;this.next=next;
        line(station,23,Ui.semibold,VelaTheme.SILVER);
        line(state,22,Ui.medium,VelaTheme.WHITE);
        line(prompt,22,Ui.medium,VelaTheme.SECONDARY);
        // alignNext measures the prompt. Always measure at its final size, never the prior slot's.
        prompt.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX,22);
        line(next,24,Ui.semibold,VelaTheme.WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setLineSpacing(0,.97f);
        title.setAutoSizeTextTypeUniformWithConfiguration(26,62,2,TypedValue.COMPLEX_UNIT_PX);
        place(station,left+INDENT,base,WIDTH-INDENT,33);
        place(progress,left,base+127,312,6);
        if(progress instanceof ProgressBar){
            progress.setScaleY(1.7f);
            ((ProgressBar)progress).setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x49FFFFFF));
        }
        place(prompt,left,base+159,252,36);
        place(next,left+272,base+157,WIDTH-272,40);
        position(false,false);
    }
    void logo(View mark){place(mark,left,base+2,MARK,MARK);}
    private static void line(TextView view,int size,android.graphics.Typeface font,int color){
        view.setSingleLine(true);view.setHorizontallyScrolling(false);
        view.setEllipsize(TextUtils.TruncateAt.END);view.setIncludeFontPadding(false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTextColor(color);view.setTypeface(font);
        view.setAutoSizeTextTypeUniformWithConfiguration(18,size,1,TypedValue.COMPLEX_UNIT_PX);
    }
    private static void place(View v,int x,int y,int w,int h){
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)v.getLayoutParams();
        if(lp.leftMargin==x&&lp.topMargin==y&&lp.width==w&&lp.height==h)return;
        lp.leftMargin=x;lp.topMargin=y;lp.width=w;lp.height=h;
        v.setLayoutParams(lp);
    }
    private void position(boolean hasStation,boolean live){
        int inset=hasStation?INDENT:0,bar=live?336:0;
        place(title,left+inset,base+31,WIDTH-inset,76);
        place(state,left+bar,base+111,WIDTH-bar,38);
        progress.setVisibility(live?View.VISIBLE:View.INVISIBLE);
    }
    void empty(String headline,String help){
        position(false,false);
        finishRequest();
        command(false);
        hideContext();
        station.setText("");title.setText(headline);state.setText(help);
        prompt.setText("");next.setText("");
    }
    void show(TvTimelineView grid,String channel,LiveTvData.Programme p,long now,boolean scheduled){
        boolean live=p!=null&&p.current(now),future=p!=null&&p.start>now;
        position(true,live);
        station.setText(grid.stationLine(channel,p));
        title.setText(p==null?grid.gapLabel():p.title);
        String status="";
        if(live)status=L10n.text("Live now")+"  ·  "+LiveTvActivity.remainingText(p.remainingMinutes(now));
        else if(future)status=TvTimelineView.startsIn(p.start-now)+(scheduled?"  ·  "+L10n.text("Switch scheduled"):"");
        else if(p!=null)status=L10n.text("Programme ended");
        state.setText(status);
        ProgrammeSchedule.Slot upcoming=grid.following(p);
        // The only retained fallback is the current selection, never an entire EPG history.
        if(p!=null&&photo.expecting(this)){
            if(photo.getDrawable()==null){pending=p;pendingGrid=grid;}
            else finishRequest();
            hideContext();
        }else{
            finishRequest();
            updateContext(grid,p,now);
        }
        String first="",second="";
        if(future){
            first="OK  ·  "+L10n.text(scheduled?"Cancel switch":"Switch when it starts");
        }else if(p==null&&!grid.waiting()){
            first="OK  ·  "+L10n.text("Watch live");
        }else if(live&&upcoming!=null){
            first=L10n.text("Coming up")+"  ·  "+grid.time(upcoming.start);
            second=upcoming.programme.title;
        }
        if(!grid.followsNow()&&!live)second=L10n.text("Back to live guide");
        command(future||p==null&&!grid.waiting());
        prompt.setText(first);
        next.setText(second);
        if(first.isEmpty())place(next,left,base+157,WIDTH,40);
        else TvTimelineView.alignNext(prompt,next,left+WIDTH);
    }
    private void command(boolean active){
        if(command==active)return;
        command=active;
        prompt.setBackground(active?VelaTheme.shape(0x26ffffff,18):null);
        prompt.setPadding(active?16:0,0,active?16:0,0);
        prompt.setTextColor(active?VelaTheme.WHITE:VelaTheme.SECONDARY);
        next.setTextColor(active?VelaTheme.SECONDARY:VelaTheme.WHITE);
        next.setTypeface(active?Ui.medium:Ui.semibold);
    }
    void finishRequest(){pending=null;pendingGrid=null;}
    void unavailable(){
        if(pending!=null)updateContext(pendingGrid,pending,System.currentTimeMillis()/1000);
        finishRequest();
    }
    private void hideContext(){
        if(contextTitle==null||contextTitle.getVisibility()==View.GONE)return;
        contextTitle.setVisibility(View.GONE);contextBody.setVisibility(View.GONE);
        contextTitle.setText("");contextBody.setText("");
    }
    // With no still in the listing, use only metadata already on the visible page.
    private void updateContext(TvTimelineView grid,LiveTvData.Programme p,long now){
        if(p==null){hideContext();return;}
        String caption,body;
        boolean synopsis=!TextUtils.isEmpty(p.description)&&!p.title.equals(p.description);
        if(synopsis){
            caption=L10n.text("Synopsis");
            body=p.description.length()<=480?p.description:p.description.substring(0,480);
        }else{
            LiveTvData.Programme air=grid.onAir(now);
            if(air==null||p.current(now)){hideContext();return;}
            caption=L10n.text("Live now")+"  ·  "+grid.time(air.start)+"–"+grid.time(air.end);
            body=air.title;
        }
        if(contextTitle==null){
            FrameLayout panel=(FrameLayout)station.getParent();
            contextTitle=new TextView(station.getContext());contextBody=new TextView(station.getContext());
            panel.addView(contextTitle);panel.addView(contextBody);
            line(contextTitle,22,Ui.semibold,VelaTheme.SECONDARY);
            contextBody.setTextColor(VelaTheme.WHITE);contextBody.setIncludeFontPadding(false);
            contextBody.setEllipsize(TextUtils.TruncateAt.END);
            place(contextTitle,left+996,base+2,634,34);
            place(contextBody,left+996,base+47,634,142);
        }
        contextTitle.setText(caption);
        contextBody.setMaxLines(synopsis?4:3);
        contextBody.setTypeface(synopsis?Ui.regular:Ui.displaySemibold);
        contextBody.setTextSize(TypedValue.COMPLEX_UNIT_PX,synopsis?24:36);
        contextBody.setLineSpacing(4,1);contextBody.setText(body);
        contextTitle.setVisibility(View.VISIBLE);contextBody.setVisibility(View.VISIBLE);
    }
}
