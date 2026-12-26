package tv.vela.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.List;

/** A small native illustration of the two guide layouts in the view picker. */
final class VelaGuidePreview extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean guide;
    private final int accent;
    VelaGuidePreview(Context context,boolean guide,int accent){
        super(context);
        this.guide=guide;
        this.accent=accent;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    static final int CARD_WIDTH=558,CARD_HEIGHT=176,CARD_STEP=576;
    /** One horizontal pair, one step down to the first regular setting. */
    static void tile(FrameLayout row,TextView label,TextView check,boolean guide,int accent){
        VelaGuidePreview sample=new VelaGuidePreview(row.getContext(),guide,VelaTheme.cue(accent));
        FrameLayout.LayoutParams image=new FrameLayout.LayoutParams(224,108);
        image.leftMargin=24;image.topMargin=(CARD_HEIGHT-image.height)/2;
        row.addView(sample,image);
        FrameLayout.LayoutParams name=(FrameLayout.LayoutParams)label.getLayoutParams();
        name.leftMargin=270;name.topMargin=0;name.width=212;name.height=CARD_HEIGHT;
        label.setGravity(android.view.Gravity.CENTER_VERTICAL);
        label.setMaxLines(2);label.setHorizontallyScrolling(false);
        label.setAutoSizeTextTypeUniformWithConfiguration(22,32,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        boolean chosen="✓".contentEquals(check.getText());
        row.setSelected(chosen);row.setContentDescription(label.getText());
        if(chosen){
            FrameLayout.LayoutParams marker=(FrameLayout.LayoutParams)check.getLayoutParams();
            marker.leftMargin=CARD_WIDTH-64;marker.topMargin=(CARD_HEIGHT-40)/2;
        }else check.setVisibility(GONE);
    }
    static void directions(List<? extends View> choices,int active){
        View guide=choices.get(0),channels=choices.get(1),below=choices.get(2);
        guide.setNextFocusRightId(channels.getId());channels.setNextFocusLeftId(guide.getId());
        guide.setNextFocusUpId(guide.getId());channels.setNextFocusUpId(channels.getId());
        channels.setNextFocusRightId(channels.getId());
        guide.setNextFocusDownId(below.getId());channels.setNextFocusDownId(below.getId());
        below.setNextFocusUpId(choices.get(active).getId());
    }
    private void block(Canvas c,float x,float y,float w,float h,int color){
        ink.setColor(color);
        c.drawRoundRect(x,y,x+w,y+h,3,3,ink);
    }
    @Override protected void onDraw(Canvas c){
        int saved=c.save();c.scale(getWidth()/224f,getHeight()/108f);
        ink.setColor(0xFF0A0A0C);c.drawRoundRect(0,0,224,108,14,14,ink);
        block(c,12,10,14,88,0xFF28282B);
        for(int i=0;i<4;i++){
            ink.setColor(i==1?accent:0xFF89898A);
            c.drawCircle(19,24+i*20,3,ink);
        }
        block(c,35,12,44,5,0xFFD8D8DB);
        if(guide){
            for(int i=0;i<3;i++){
                int y=30+22*i,split=45+18*((i+1)%3);
                block(c,35,y,29,18,0xFF545456);
                block(c,68,y,split,18,i==0?accent:0xFF434346);
                block(c,72+split,y,138-split,18,0xFF2C2C30);
            }
            block(c,97,23,2,70,0xAAE5E8E6);ink.setColor(accent);c.drawCircle(98,24,3,ink);
        }else{
            block(c,35,26,63,7,0xFFBDBDBE);block(c,35,39,41,4,0xFF626265);
            for(int i=0;i<4;i++){
                int x=35+45*i;block(c,x,53,40,30,i==0?accent:0xFF38383A);
                ink.setColor(i==0?0xFF2A2A2C:0xFFABABAE);c.drawCircle(x+20,68,6,ink);
                block(c,x+2,89,29,3,0xFF787879);
            }
        }
        c.restoreToCount(saved);
    }
}

/** Drawn at settings scale. No bitmaps or frame callbacks for these samples. */
final class SettingsSample extends View {
    static final int STYLE=1, HDMI=2, WIDGETS=3, BACKGROUND=4, POSTERS=5, COLOR=6;
    private static final int PAPER=0xFFEBEBE9, LIGHT=0xFFAAAAAB, MEDIUM=0xFF737375, DARK=0xFF434344;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind,choice;

    private SettingsSample(Context c,int kind,int choice){
        super(c);this.kind=kind;this.choice=choice;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    static void attach(FrameLayout row,TextView label,int kind,int choice){
        FrameLayout.LayoutParams text=(FrameLayout.LayoutParams)label.getLayoutParams();
        text.leftMargin+=110;text.width-=110;
        label.setLayoutParams(text);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(86,50);
        p.leftMargin=26;p.topMargin=(row.getLayoutParams().height-50)/2;
        row.addView(new SettingsSample(row.getContext(),kind,choice),p);
    }

    static void categoryText(TextView view){
        view.setHorizontallyScrolling(false);
        view.setAutoSizeTextTypeUniformWithConfiguration(21,27,1,android.util.TypedValue.COMPLEX_UNIT_PX);
    }

    /** Category selection stays visible while focus travels through its options. */
    static final class Surface extends android.graphics.drawable.Drawable {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int accent;
        private final boolean category;
        private boolean selected,focused,divider,joinedTop;
        Surface(int accent,boolean category){this.accent=accent;this.category=category;}
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] states){
            boolean active=false,focus=false;
            for(int state:states){
                if(state==android.R.attr.state_activated)active=true;
                if(state==android.R.attr.state_focused)focus=true;
            }
            if(focus==focused&&active==selected)return false;
            focused=focus;selected=active;
            invalidateSelf();
            return true;
        }
        @Override public void draw(Canvas c){
            android.graphics.Rect b=getBounds();
            if(focused||category&&selected){
                ink.setColor(focused?VelaTheme.pearl(accent):VelaTheme.tint(VelaTheme.cue(accent),24));
                c.drawRoundRect(b.left,b.top,b.right,b.bottom,VelaTheme.CONTROL_RADIUS,VelaTheme.CONTROL_RADIUS,ink);
                if(category&&selected&&!focused){
                    ink.setColor(VelaTheme.cue(accent));
                    c.drawCircle(b.right-25,b.exactCenterY(),4.5f,ink);
                }
            }else if(!category){
                // Grouped rows share one silhouette. No extra background View per section.
                int radius=VelaTheme.CONTROL_RADIUS;
                int clip=c.save();c.clipRect(b);
                ink.setColor(0xD9222224);
                c.drawRoundRect(b.left,b.top-(joinedTop?radius:0),b.right,b.bottom+(divider?radius:0),radius,radius,ink);
                c.restoreToCount(clip);
                if(divider){ink.setColor(VelaTheme.LINE);c.drawRect(b.left+28,b.bottom-1,b.right-28,b.bottom,ink);}
            }
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(android.graphics.ColorFilter filter){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /** Group contiguous options. Section captions and explicit gaps start fresh surfaces. */
    static void group(List<? extends View> rows){
        Surface last=null;int bottom=-100,left=0,width=0;
        for(int i=0;i<rows.size();i++){
            View row=rows.get(i);
            FrameLayout.LayoutParams bounds=(FrameLayout.LayoutParams)row.getLayoutParams();
            Surface current=row.getBackground() instanceof Surface?(Surface)row.getBackground():null;
            boolean join=last!=null&&current!=null&&bounds.topMargin>=bottom&&bounds.topMargin-bottom<=12
                    &&bounds.leftMargin==left&&bounds.width==width;
            if(current!=null){current.joinedTop=join;current.divider=false;}
            if(last!=null)last.divider=join;
            bottom=bounds.topMargin+bounds.height;left=bounds.leftMargin;width=bounds.width;last=current;
        }
    }

    /** Reuse the text control itself. The settings profile supplies all four preview values. */
    static void reading(TextView row,int index,int value,int accent){
        Surface surface=new Surface(accent,false);
        surface.joinedTop=index>0;
        surface.divider=index<3;
        row.setBackground(surface);
        android.widget.LinearLayout.LayoutParams lp=(android.widget.LinearLayout.LayoutParams)row.getLayoutParams();
        lp.bottomMargin=0;
        row.setPadding(26,18,26,18);
        row.setMinHeight(116);
        ReadingSample sample=new ReadingSample(index,value);
        sample.setBounds(0,0,124,72);
        row.setCompoundDrawablePadding(26);
        row.setCompoundDrawables(sample,null,null,null);
    }
    private static final class ReadingSample extends android.graphics.drawable.Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind,value;
        ReadingSample(int kind,int value){
            this.kind=kind;this.value=value;
            pen.setTypeface(Ui.displaySemibold);
            pen.setTextAlign(Paint.Align.CENTER);
        }
        @Override public void draw(Canvas c){
            pen.setColor(0xFF0B0B0D);
            c.drawRoundRect(0,0,124,72,12,12,pen);
            if(kind==1){
                float step=54f/value;
                for(int n=0;n<value;n++){
                    float y=10+n*step,cut=52+(n*21)%46;
                    pen.setColor(0xFF999B9D);
                    c.drawRoundRect(12,y,27,y+step-2.5f,2,2,pen);
                    pen.setColor(n==1?VelaTheme.WHITE:0xFF515255);
                    c.drawRoundRect(30,y,cut,y+step-2.5f,2,2,pen);
                    pen.setColor(0xFF313235);
                    c.drawRoundRect(cut+3,y,112,y+step-2.5f,2,2,pen);
                }
            }else if(kind==2){
                int edge=value*4;
                pen.setColor(0xFF48494B);
                c.drawRoundRect(11,8,113,64,5,5,pen);
                pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.5f);pen.setColor(VelaTheme.WHITE);
                c.drawRoundRect(15+edge,12+edge,109-edge,60-edge,4,4,pen);
                pen.setStyle(Paint.Style.FILL);
            }else{
                float size=kind==0?36+value*5:36;
                pen.setTextSize(size);pen.setColor(kind==3&&value==0?VelaTheme.MUTED:VelaTheme.WHITE);
                float y=36-(pen.ascent()+pen.descent())*.5f;
                if(kind==0)c.drawText("Aa",62,y,pen);
                else{
                    c.drawText("A",37,y,pen);
                    pen.setColor(value==0?VelaTheme.SECONDARY:VelaTheme.WHITE);
                    c.drawRoundRect(65,13,105,59,7,7,pen);
                    pen.setColor(VelaTheme.INK);c.drawText("A",85,y,pen);
                }
            }
        }
        @Override public void setAlpha(int alpha){pen.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter f){pen.setColorFilter(f);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /** Native on/off indicator in the value column. Its text remains exposed to accessibility. */
    static void toggle(TextView value,boolean on,int accent){
        Switch sw=new Switch(on,accent);sw.setBounds(0,0,64,36);
        value.setCompoundDrawablePadding(18);
        value.setTag(sw);
        sw.focused=value.getCurrentTextColor()==VelaTheme.INK;
        value.setCompoundDrawables(null,null,sw,null);
    }
    static void focusValue(TextView value,boolean focused){
        if(value.getTag() instanceof Switch){
            Switch sw=(Switch)value.getTag();
            sw.focused=focused;sw.invalidateSelf();
        }
    }
    private static final class Switch extends android.graphics.drawable.Drawable {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean on;private final int accent;
        private boolean focused;
        Switch(boolean on,int accent){this.on=on;this.accent=accent;}
        @Override public void draw(Canvas c){
            android.graphics.Rect b=getBounds();
            int cue=focused?VelaTheme.INK:VelaTheme.cue(accent);
            ink.setColor(on?cue:focused?0x80101012:0x50FFFFFF);
            c.drawRoundRect(b.left,b.top,b.right,b.bottom,18,18,ink);
            ink.setColor(on&&!focused?VelaTheme.INK:VelaTheme.WHITE);
            c.drawCircle(on?b.right-18:b.left+18,b.exactCenterY(),13,ink);
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(android.graphics.ColorFilter f){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    private void rect(Canvas c,int left,int top,int width,int height,int radius,int color){
        paint.setColor(color);
        c.drawRoundRect(left,top,left+width,top+height,radius,radius,paint);
    }
    @Override protected void onDraw(Canvas c){
        if(kind==COLOR){
            paint.setColor(MEDIUM);c.drawCircle(43,25,19,paint);
            paint.setColor(0xFF242425);c.drawCircle(43,25,17,paint);
            paint.setColor(choice);c.drawCircle(43,25,14,paint);
            return;
        }
        rect(c,0,0,86,50,9,0xFF111112);
        if(kind==STYLE){
            rect(c,6,6,7,38,4,MEDIUM);
            rect(c,19,9,28,4,2,PAPER);rect(c,19,17,18,3,1,LIGHT);
            if(choice!=VelaStyle.MINIMAL)rect(c,53,6,26,17,4,DARK);
            int count=choice==VelaStyle.COMPACT?6:choice==VelaStyle.CINEMA?3:4;
            int step=64/count;
            for(int i=0;i<count;i++)rect(c,19+step*i,28,step-3,15,2,i==0?PAPER:MEDIUM);
        }else if(kind==HDMI){
            if(choice==TvInputs.Layout.MONITOR.ordinal()){
                for(int i=0;i<3;i++)rect(c,7,8+i*12,23,9,2,i==0?PAPER:MEDIUM);
                rect(c,34,8,45,33,4,DARK);
            }else{
                boolean cinema=choice==TvInputs.Layout.CINEMA.ordinal();
                if(cinema)rect(c,5,5,76,40,6,DARK);
                else{rect(c,8,9,34,4,2,PAPER);rect(c,8,16,20,3,1,LIGHT);}
                for(int i=0;i<3;i++)rect(c,8+i*24,cinema?31:25,21,cinema?11:17,3,i==0?PAPER:MEDIUM);
            }
        }else if(kind==WIDGETS){
            rect(c,7,8,18,5,2,LIGHT);rect(c,42,7,16,7,3,PAPER);
            rect(c,62,7,16,7,3,PAPER);rect(c,7,20,72,22,4,DARK);
        }else if(kind==POSTERS){
            int w=12+choice*5,h=w*3/2;
            for(int i=-1;i<=1;i++)rect(c,43-w/2+i*(w+4),25-h/2,w,h,3,i==0?PAPER:MEDIUM);
        }else if(kind==BACKGROUND){
            int tone=choice==0?DARK:choice==1?MEDIUM:LIGHT;
            rect(c,5,5,76,40,6,tone);
            paint.setColor(PAPER);c.drawCircle(62,17,6,paint);
            rect(c,12,29,30,4,2,PAPER);rect(c,12,36,19,3,1,PAPER);
        }
    }
}
