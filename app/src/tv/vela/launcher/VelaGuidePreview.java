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
    private void block(Canvas c,float x,float y,float w,float h,int color){
        ink.setColor(color);
        c.drawRoundRect(x,y,x+w,y+h,3,3,ink);
    }
    @Override protected void onDraw(Canvas c){
        int saved=c.save();c.scale(getWidth()/256f,getHeight()/108f);
        ink.setColor(0xff111112);c.drawRoundRect(0,0,256,108,10,10,ink);
        if(guide){
            for(int i=0;i<3;i++){
                int y=18+26*i,split=60+22*((i+1)%3);
                block(c,12,y,41,19,0xff676768);
                block(c,58,y,split,19,i==0?accent:0xff454547);
                block(c,62+split,y,181-split,19,0xff323234);
            }
            block(c,82,12,2,82,accent);
            ink.setColor(accent);c.drawCircle(83,12,4,ink);
        }else{
            for(int i=0;i<4;i++){
                int x=13+59*i;
                block(c,x,19,52,55,i==0?0xff676768:0xff323234);
                ink.setColor(i==0?accent:0xffa4a4a5);c.drawCircle(x+26,47,11,ink);
                block(c,x+6,81,40,4,0xff808081);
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

    /** Group contiguous options. Section captions and explicit gaps start fresh surfaces. */
    static void group(FrameLayout host,List<? extends View> rows){
        for(int i=0;i<rows.size();){
            FrameLayout.LayoutParams first=(FrameLayout.LayoutParams)rows.get(i++).getLayoutParams();
            int end=first.topMargin+first.height;
            while(i<rows.size()){
                FrameLayout.LayoutParams next=(FrameLayout.LayoutParams)rows.get(i).getLayoutParams();
                if(next.topMargin-end>12||next.width!=first.width||next.leftMargin!=first.leftMargin)break;
                end=next.topMargin+next.height;i++;
            }
            View background=new View(host.getContext());
            background.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            background.setBackground(VelaTheme.shape(0xDB242425,24));
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(first.width,end-first.topMargin);
            p.topMargin=first.topMargin;p.leftMargin=first.leftMargin;
            host.addView(background,0,p);
        }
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
