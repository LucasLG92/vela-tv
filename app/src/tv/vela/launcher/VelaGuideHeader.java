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
import android.widget.TextView;

/** One programme summary for the two guide hosts. Coordinates are relative to the time ruler. */
final class VelaGuideHeader {
    static final int RULER=504;
    private static final int WIDTH=946, MARK=76, INDENT=94;
    private final TextView station,title,state,prompt,next;
    private final Interval progress;
    private final TextView command;
    private final int commandWidth;
    private final String returnHint,returnLabel;
    private final Key returnKey;
    private boolean returning;
    private final int left,base;
    private TextView contextTitle,contextBody;
    private final VelaGuideBackdrop photo;
    private LiveTvData.Programme pending;
    private TvTimelineView pendingGrid;

    // One shape across three independent D-pad targets. No overlay or extra view hierarchy.
    private static final class Segment extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int index;
        private final int pearl;
        private final VelaTheme.Mark icon;
        private boolean focused,plain;
        Segment(int index,int accent,VelaTheme.Mark icon){this.index=index;this.icon=icon;pearl=VelaTheme.pearl(accent);}
        @Override public void draw(Canvas canvas){
            Rect r=getBounds();
            float radius=r.height()*.5f;
            if(plain){
                if(focused){
                    pen.setColor(pearl);
                    canvas.drawRoundRect(r.left,r.top,r.right,r.bottom,radius,radius,pen);
                }
                return;
            }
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
        Segment background=new Segment(index,VelaReading.accent(button.getContext()),icon);
        View.OnFocusChangeListener original=button.getOnFocusChangeListener();
        button.setPadding(22,0,22,0);
        button.setHorizontallyScrolling(false);
        button.setAutoSizeTextTypeUniformWithConfiguration(16,21,1,TypedValue.COMPLEX_UNIT_PX);
        button.setOnFocusChangeListener((v,focus)->{
            if(original!=null)original.onFocusChange(v,focus);
            actionStyle(button,background,focus);
        });
        actionStyle(button,background,button.hasFocus());
        if(icon==null)return;
        // Centre icon and label as a single unit, including translated toolbar actions.
        button.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(background.plain||r-l==or-ol)return;
            android.text.TextPaint ink=new android.text.TextPaint(button.getPaint());
            ink.setTextSize(21);
            int copy=(int)Math.ceil(android.text.Layout.getDesiredWidth(button.getText(),ink));
            int pad=Math.max(15,(r-l-copy-22-button.getCompoundDrawablePadding())/2);
            if(button.getPaddingLeft()!=pad)button.setPadding(pad,0,pad,0);
        });
    }
    private static void actionStyle(TextView button,Segment background,boolean focused){
        background.focused=focused;
        button.setBackground(background);
        button.setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
        if(background.plain)button.setCompoundDrawables(null,null,null,null);
        else if(background.icon!=null)VelaTheme.icon(button,background.icon,22,focused?VelaTheme.INK:VelaTheme.SILVER);
    }

    // Use one size for all translated actions. Their allocated widths follow the
    // actual labels, leaving equal gaps before the widget strip at x=800.
    static void toolbar(int parentX,int parentY,TextView first,TextView second,TextView third,boolean guide){
        TextView[] buttons={first,second,third};
        int x=194,end=794-parentX,size=21;
        int firstWidth=184,secondWidth=208;
        if(guide){
            android.text.TextPaint ink=new android.text.TextPaint();
            ink.setTextSize(48);ink.setTypeface(Ui.displaySemibold);
            x=190+(int)Math.ceil(ink.measureText(L10n.text("Guide")))+24-parentX;
            ink.setTextSize(26);ink.setTypeface(first.getTypeface());
            float one=android.text.Layout.getDesiredWidth(first.getText(),ink);
            float two=android.text.Layout.getDesiredWidth(second.getText(),ink);
            float total=one+two+android.text.Layout.getDesiredWidth(third.getText(),ink);
            int room=end-x;
            size=Math.max(16,Math.min(26,(int)((room-96)*26/Math.max(1,total))));
            float gap=(room-total*size/26)/3;
            firstWidth=Math.round(one*size/26+gap);
            secondWidth=Math.round(two*size/26+gap);
        }
        for(int i=0;i<3;i++){
            TextView button=buttons[i];
            Segment segment=(Segment)button.getBackground();
            segment.plain=guide;
            segment.invalidateSelf();
            int w=i==0?firstWidth:i==1?secondWidth:guide?end-x:252;
            int pad=guide?9:22;
            button.setPadding(pad,0,pad,0);
            button.setAutoSizeTextTypeUniformWithConfiguration(15,size,1,TypedValue.COMPLEX_UNIT_PX);
            actionStyle(button,segment,button.hasFocus());
            place(button,x,guide?53-parentY:138,w,guide?54:46);
            x+=w;
        }
    }

    /** Keep D-pad targets attached while the category drawer is folded. */
    static final class Categories extends FrameLayout {
        static final int WIDTH=422, LIST=456, HEIGHT=588;
        Categories(android.content.Context c){
            super(c);
            setBackground(VelaTheme.shape(0xff191a1d,26));
            reveal(false);
        }
        void reveal(boolean visible){
            setAlpha(visible?1:0);
            setImportantForAccessibility(visible?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
            return getAlpha()>0&&super.dispatchTouchEvent(event);
        }
    }

    /** One small view for the two clocks, line and playhead. No progress animator. */
    static final class Interval extends View {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int accent;
        private int progress;
        private String start="",end="";
        Interval(android.content.Context c){
            super(c);
            accent=VelaTheme.cue(VelaReading.accent(c));
            ink.setTypeface(Ui.medium);
            ink.setTextSize(25*VelaReading.scale(c));
        }
        void bind(String from,String until,int value){
            if(progress==value&&from.equals(start)&&until.equals(end))return;
            if(!from.equals(start)||!until.equals(end))setContentDescription(from+"–"+until);
            start=from;end=until;progress=value;invalidate();
        }
        int getProgress(){return progress;}
        @Override protected void onDraw(Canvas c){
            float middle=getHeight()*.5f,baseline=middle-(ink.ascent()+ink.descent())*.5f;
            float left=ink.measureText(start)+24,right=getWidth()-ink.measureText(end)-24;
            ink.setColor(VelaTheme.WHITE);
            c.drawText(start,0,baseline,ink);
            c.drawText(end,right+24,baseline,ink);
            float head=left+(right-left)*progress/1000f;
            ink.setColor(0x49FFFFFF);
            c.drawRoundRect(left,middle-5,right,middle+5,5,5,ink);
            ink.setColor(accent);
            c.drawRoundRect(left,middle-5,head,middle+5,5,5,ink);
            c.drawCircle(head,middle,8,ink);
        }
    }

    // Non-interactive key legend. Only the programme cell owns focus.
    private static final class Key extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        Key(String label){
            this.label=label;
            pen.setTextSize(22);pen.setTextAlign(Paint.Align.CENTER);pen.setTypeface(Ui.medium);
            setBounds(0,0,Math.max(64,(int)Math.ceil(pen.measureText(label))+30),34);
        }
        @Override public void draw(Canvas c){
            int width=getBounds().width();
            pen.setColor(0x32ffffff);c.drawRoundRect(0,0,width,34,17,17,pen);
            pen.setColor(VelaTheme.WHITE);c.drawText(label,width*.5f,17-(pen.ascent()+pen.descent())/2,pen);
        }
        @Override public void setAlpha(int a){pen.setAlpha(a);}
        @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    VelaGuideHeader(int left,int ruler,TextView station,TextView title,TextView state,TextView prompt,TextView next,VelaGuideBackdrop photo){
        this.left=left;this.base=ruler-381;this.photo=photo;
        this.station=station;this.title=title;this.state=state;
        this.prompt=prompt;this.next=next;
        FrameLayout panel=(FrameLayout)station.getParent();
        progress=new Interval(station.getContext());
        command=new TextView(station.getContext());
        panel.addView(progress);panel.addView(command);
        line(station,27,Ui.semibold,VelaTheme.WHITE);
        line(state,25,Ui.medium,VelaTheme.WHITE);
        line(prompt,25,Ui.medium,VelaTheme.SECONDARY);
        // Keep the prompt's measured size independent of the previous programme.
        prompt.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        VelaReading.textSize(prompt,25);
        line(next,24,Ui.medium,VelaTheme.WHITE);
        line(command,24,Ui.medium,VelaTheme.SILVER);
        Key ok=new Key("OK");
        command.setCompoundDrawables(ok,null,null,null);
        command.setCompoundDrawablePadding(14);
        // Keep the entire translated hint available to screen readers. Split
        // only a labelled key, leaving any unstructured translation intact.
        returnHint=L10n.text("Back · Return to live TV");
        int split=returnHint.indexOf('·');
        returnKey=split>0?new Key(returnHint.substring(0,split).trim()):null;
        returnLabel=split>0?returnHint.substring(split+1).trim():returnHint;
        android.text.TextPaint ink=new android.text.TextPaint(command.getPaint());
        ink.setTextSize(24);
        commandWidth=Math.min(WIDTH/2,ok.getBounds().width()+22+(int)Math.ceil(
                Math.max(ink.measureText(L10n.text("Watch")),ink.measureText(L10n.text("View details")))));
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setLineSpacing(0,.94f);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        title.setAutoSizeTextTypeUniformWithConfiguration(28,66,2,TypedValue.COMPLEX_UNIT_PX);
        place(station,left+INDENT,base,WIDTH-INDENT,48);
        place(title,left,base+49,WIDTH,147);
        place(progress,left,base+199,564,42);
        place(prompt,left,base+243,252,44);
        place(next,left+272,base+243,WIDTH-272,44);
        place(command,left,base+298,commandWidth,46);
        position(false);
    }
    void logo(View mark){place(mark,left,base,MARK,48);}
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
    private void position(boolean live){
        int bar=live?596:0;
        place(state,left+bar,base+199,WIDTH-bar,42);
        progress.setVisibility(live?View.VISIBLE:View.INVISIBLE);
        if(!live)progress.bind("","",0);
    }
    void empty(String headline,String help){
        position(false);
        returnAction(false);
        finishRequest();
        hideContext();
        station.setText("");title.setText(headline);state.setText(help);
        prompt.setText("");next.setText("");command.setVisibility(View.INVISIBLE);
    }
    void show(TvTimelineView grid,String channel,LiveTvData.Programme p,long now,boolean scheduled){
        boolean live=p!=null&&p.current(now),future=p!=null&&p.start>now;
        position(live);
        station.setText(live?channel+"  ·  "+L10n.text("Live now"):grid.stationLine(channel,p));
        title.setText(p==null?grid.gapLabel():p.title);
        String status="";
        if(live){
            progress.bind(grid.time(p.start),grid.time(p.end),p.progress(now));
            status=LiveTvActivity.remainingText(p.remainingMinutes(now));
        }else if(future)status=TvTimelineView.startsIn(p.start-now)+(scheduled?"  ·  "+L10n.text("Switch scheduled"):"");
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
        returnAction(!grid.followsNow()&&!live);
        if(live&&upcoming!=null){
            String label=L10n.text("Coming up");
            if(upcoming.start!=p.end)label+="   "+grid.time(upcoming.start);
            prompt.setText(label);
            next.setText(upcoming.programme.title);
            TvTimelineView.alignNext(prompt,next,left+WIDTH);
        }else{
            prompt.setText("");
            if(!returning)next.setText("");
        }
        String action=L10n.text(live||p==null?"Watch":"View details");
        if(!action.contentEquals(command.getText())){
            command.setText(action);
            command.setContentDescription("OK  ·  "+action+"  ·  "+L10n.text("Hold OK")+"  ·  "+L10n.text("Options"));
        }
        focus(grid.hasFocus());
    }
    // A future broadcast has no up-next title. Reuse that view for the second
    // key hint without adding a focus target or a new row.
    private void returnAction(boolean show){
        if(returning==show)return;
        returning=show;
        next.setCompoundDrawables(show?returnKey:null,null,null,null);
        next.setCompoundDrawablePadding(show?14:0);
        next.setContentDescription(show?returnHint:null);
        next.setTextColor(show?VelaTheme.SILVER:VelaTheme.WHITE);
        if(show){
            int inset=commandWidth+40;
            place(next,left+inset,base+298,WIDTH-inset,46);
            next.setText(returnLabel);
        }else{
            next.setVisibility(View.VISIBLE);
            place(next,left,base+243,WIDTH,44);
        }
    }
    void focus(boolean active){
        int visibility=active?View.VISIBLE:View.INVISIBLE;
        command.setVisibility(visibility);
        if(returning)next.setVisibility(visibility);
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
            place(contextTitle,left+996,base+54,634,40);
            place(contextBody,left+996,base+103,634,184);
        }
        contextTitle.setText(caption);
        contextBody.setMaxLines(synopsis?4:3);
        contextBody.setTypeface(synopsis?Ui.regular:Ui.displaySemibold);
        contextBody.setTextSize(TypedValue.COMPLEX_UNIT_PX,synopsis?24:36);
        contextBody.setLineSpacing(4,1);contextBody.setText(body);
        contextTitle.setVisibility(View.VISIBLE);contextBody.setVisibility(View.VISIBLE);
    }
}
