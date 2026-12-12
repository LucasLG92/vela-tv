package tv.vela.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Shared TV navigation. Only the capsule outline and label opacity animate. */
final class VelaNavigation {
    static final int LEFT=34, RAIL=78, DRAWER=328, RADIUS=39;
    static final int ACCOUNT_TOP=15, ACCOUNT_HEIGHT=68, ACCOUNT_CENTER=ACCOUNT_TOP+ACCOUNT_HEIGHT/2;
    static final int FIRST=108, STEP=60, ITEM=54, APP_STEP=56, MAX_PINS=5;
    static final int PIN_TOP=FIRST+4*STEP+ITEM+26, FOOT_STEP=57;
    static int pinHeight(int count){return Math.min(count,MAX_PINS)*APP_STEP;}
    static int footerTop(int count){return PIN_TOP+(count==0?0:pinHeight(count)+24);}
    static int liteFooterTop(int sections){return FIRST+sections*STEP+20;}
    static int height(int footerTop,int footerRows){return footerTop+(footerRows-1)*FOOT_STEP+ITEM+16;}
    static final int INSET=9, ROW=60, OPEN_ROW=DRAWER-2*INSET, LABEL=OPEN_ROW-82;

    private VelaNavigation(){}

    static final class Capsule extends FrameLayout {
        // An opaque smoked core keeps titles and bright artwork out of the rail.
        // Only the two lips catch light. Shaders change on resize, never on a motion tick.
        private final Paint skin=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bevel=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rule=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int footerTop;private boolean pinned;
        private final ValueAnimator slide=new ValueAnimator();
        private int edge=RAIL;
        private boolean expanded;
        private final ValueAnimator glide=new ValueAnimator();
        private final Paint reflection=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect focusRect=new Rect();
        private float highlight=-1;

        Capsule(Context context){
            super(context);
            setTag("vela-sidebar");
            bevel.setStyle(Paint.Style.STROKE);bevel.setStrokeWidth(1.2f);
            rule.setColor(0x20FFFFFF);rule.setStrokeWidth(1f);rule.setStrokeCap(Paint.Cap.ROUND);
            setWillNotDraw(false);
            setOutlineProvider(new ViewOutlineProvider(){
                @Override public void getOutline(View view,Outline outline){
                    outline.setRoundRect(0,0,edge,view.getHeight(),RADIUS);
                }
            });
            setClipToOutline(true);
            setElevation(5);
            int glow=VelaTheme.cue(Appearance.accent(context));
            reflection.setShader(new RadialGradient(0,0,72,VelaTheme.tint(glow,25),
                    VelaTheme.tint(glow,0),Shader.TileMode.CLAMP));
            glide.setInterpolator(new DecelerateInterpolator(1.8f));glide.setDuration(190);
            glide.addUpdateListener(a->{highlight=(Float)a.getAnimatedValue();invalidate();});
            slide.setInterpolator(new DecelerateInterpolator(1.5f));
            slide.addUpdateListener(animation->edge((Integer)animation.getAnimatedValue()));
            slide.addListener(new AnimatorListenerAdapter(){
                @Override public void onAnimationEnd(Animator animation){
                    if(!expanded&&edge==RAIL)layoutWidth(RAIL);
                }
            });
        }

        void fit(int footer,int rows,boolean hasPins){
            footerTop=footer;pinned=hasPins;
            int height=height(footer,rows);
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)getLayoutParams();
            int top=(1080-height)/2;
            if(lp.height!=height||lp.topMargin!=top){
                lp.height=height;lp.topMargin=top;setLayoutParams(lp);
            }
            invalidate();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);
            if(h==oldH||h<=0)return;
            skin.setShader(new LinearGradient(0,0,0,h,
                    new int[]{0xFF292A2A,0xFF1B1C1D,0xFF131415,0xFF1B1C1C},
                    new float[]{0,.18f,.74f,1},Shader.TileMode.CLAMP));
            bevel.setShader(new LinearGradient(0,0,12,h,
                    new int[]{0x62FFFFFF,0x18FFFFFF,0x09FFFFFF,0x10FFFFFF,0x39FFFFFF},
                    new float[]{0,.09f,.52f,.91f,1},Shader.TileMode.CLAMP));
        }
        void expand(boolean open){
            expanded=open;
            if(!open){glide.cancel();highlight=-1;}
            slide.cancel();
            int target=open?DRAWER:RAIL;
            if(open)layoutWidth(DRAWER);
            if(edge==target||!isLaidOut()||VelaFocus.reduced(getContext())){
                edge(target);layoutWidth(target);return;
            }
            slide.setIntValues(edge,target);
            slide.setDuration(open?180:150);
            slide.start();
        }
        @Override public void requestChildFocus(View child,View focused){
            super.requestChildFocus(child,focused);
            if(focused==null||!focused.isLaidOut())return;
            focused.getDrawingRect(focusRect);
            offsetDescendantRectToMyCoords(focused,focusRect);
            float next=focusRect.exactCenterY();
            glide.cancel();
            if(highlight<0||VelaFocus.reduced(getContext())||Math.abs(highlight-next)>260){
                highlight=next;invalidate();
            }else if(highlight!=next){
                glide.setFloatValues(highlight,next);glide.start();
            }
        }
        private void layoutWidth(int width){
            ViewGroup.LayoutParams p=getLayoutParams();
            if(p!=null&&p.width!=width){p.width=width;setLayoutParams(p);}
        }
        private void edge(int next){edge=next;invalidateOutline();invalidate();}
        @Override protected void onDraw(Canvas canvas){
            canvas.drawRoundRect(0,0,edge,getHeight(),RADIUS,RADIUS,skin);
            canvas.drawRoundRect(.6f,.6f,edge-.6f,getHeight()-.6f,RADIUS-.6f,RADIUS-.6f,bevel);
            divider(canvas,(ACCOUNT_TOP+ACCOUNT_HEIGHT+FIRST)/2f);
            if(pinned)divider(canvas,PIN_TOP-13);
            if(footerTop>0)divider(canvas,footerTop-13);
            if(expanded&&highlight>=0){
                canvas.save();canvas.translate(0,highlight);
                canvas.drawRect(0,-72,72,72,reflection);
                canvas.translate(edge,0);
                canvas.drawRect(-6,-62,0,62,reflection);
                canvas.restore();
            }
        }
        private void divider(Canvas canvas,float y){
            canvas.drawLine(23,y,edge-23,y,rule);
        }
        @Override protected void onDetachedFromWindow(){
            glide.cancel();slide.cancel();int width=expanded?DRAWER:RAIL;edge(width);layoutWidth(width);
            super.onDetachedFromWindow();
        }
    }
    static GradientDrawable shade(){
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF090A0C,0xFF090A0C,0xBB090A0C,0x91090A0C,0x74090A0C});
    }
    static void width(View row,boolean expanded){
        ViewGroup.LayoutParams p=row.getLayoutParams();
        int width=expanded?OPEN_ROW:ROW;
        if(p.width!=width){p.width=width;row.setLayoutParams(p);}
    }
    static void reveal(View view,boolean visible){
        view.animate().cancel();
        if(VelaFocus.reduced(view.getContext()))view.setAlpha(visible?1f:0f);
        else view.animate().alpha(visible?1f:0f).setDuration(visible?130:90).start();
    }
    static int foreground(boolean focused,boolean active){return focused?VelaTheme.INK:active?VelaTheme.WHITE:0xFFD4D4D5;}
    static void style(View row,boolean focused,boolean active,boolean expanded){
        Item item=row.getBackground() instanceof Item?(Item)row.getBackground():new Item();
        if(row.getBackground()!=item)row.setBackground(item);
        item.update(focused,active,expanded,Appearance.accent(row.getContext()));
    }
    private static final class Item extends GradientDrawable {
        private boolean focused,active,expanded;
        private int accent;
        void update(boolean focus,boolean selected,boolean open,int color){
            if(focused==focus&&active==selected&&expanded==open&&color==accent)return;
            focused=focus;active=selected;expanded=open;accent=color;
            setCornerRadius(27);
            setColor(focus?VelaTheme.pearl(color):Color.TRANSPARENT);
        }
        private final Paint marker=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas canvas){
            super.draw(canvas);
            if(!active||focused)return;
            Rect b=getBounds();
            float cy=b.exactCenterY();
            int cue=VelaTheme.cue(accent);
            if(!expanded){
                marker.setColor(VelaTheme.tint(cue,43));
                canvas.drawCircle(b.exactCenterX(),cy,24,marker);
            }
            marker.setColor(cue);
            if(expanded)canvas.drawCircle(b.right-16,cy,3.2f,marker);
            else canvas.drawRoundRect(b.left+.5f,cy-10,b.left+4.5f,cy+10,2,2,marker);
        }
    }
}
