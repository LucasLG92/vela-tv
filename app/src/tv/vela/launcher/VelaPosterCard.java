package tv.vela.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.widget.FrameLayout;

/** A short, bounded focus transition. No resident clock, blur layer, texture or extra artwork. */
final class VelaPosterCard extends FrameLayout {
    private static final android.view.animation.DecelerateInterpolator EASE=new android.view.animation.DecelerateInterpolator(1.5f);
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF rect=new RectF();
    private ValueAnimator motion;private float emphasis,shade;private boolean focused,dimmed;private final int pictureHeight,accent;private final boolean clear,night;
    private android.widget.ImageView croppedArt;
    private static final float CLEAN_ZOOM=1.21f;
    void cleanArtwork(android.widget.ImageView image){
        croppedArt=image;
        croppedArt.setScaleX(CLEAN_ZOOM);
        croppedArt.setScaleY(CLEAN_ZOOM);
    }
    private void updateArt(){
        if(croppedArt==null)return;
        // The surrounding posters keep their crop. The chosen one reveals the entire source.
        float scale=CLEAN_ZOOM+(1f-CLEAN_ZOOM)*emphasis;
        croppedArt.setScaleX(scale);
        croppedArt.setScaleY(scale);
    }
    VelaPosterCard(Context c,int height,boolean night){super(c);this.night=night;pictureHeight=height;accent=VelaReading.accent(c);clear=VelaLayout.clearFocus(c)||VelaReading.prefs(c).getBoolean("contrast",false);setClipChildren(false);}
    void focus(boolean yes){
        focused=yes;
        transition(!VelaFocus.reduced(getContext()));
    }
    void context(boolean dim,boolean visible){
        if(dimmed==dim)return;
        dimmed=dim;
        // A focused card is always bright. Its focus animation already targets this state.
        if(focused)return;
        transition(visible&&!VelaFocus.reduced(getContext()));
    }
    private void frame(float light,float dark,boolean move){
        float scale=move?1f+(night&&!clear?.035f:.055f)*light:1f;
        setScaleX(scale);
        setScaleY(scale);
        setTranslationY(move&&night?-5f*light:0f);
        setTranslationZ(12f*light);
        emphasis=light;
        shade=dark;
        updateArt();
        invalidate();
    }
    private void transition(boolean animated){
        if(motion!=null)motion.cancel();
        float target=focused?1:0,dark=dimmed&&!focused?1:0;
        if(!animated||emphasis==target&&shade==dark){
            frame(target,dark,animated);
            return;
        }
        // One clock keeps the border, artwork, shadow and lift in step, even
        // when a new D-pad event reverses an animation before the next frame.
        final float from=emphasis,fromShade=shade;
        motion=ValueAnimator.ofFloat(0,1);
        motion.setDuration(160);
        motion.setInterpolator(EASE);
        motion.addUpdateListener(a->{
            float t=a.getAnimatedFraction();
            frame(from+(target-from)*t,fromShade+(dark-fromShade)*t,true);
        });
        motion.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator a){if(motion==a)motion=null;}
        });
        motion.start();
    }
    protected void dispatchDraw(Canvas c){super.dispatchDraw(c);
        // Draw a small tint over existing pixels: no view-alpha layer or duplicate artwork bitmap.
        if(shade>0){rect.set(0,0,getWidth(),pictureHeight);paint.setStyle(Paint.Style.FILL);paint.setColor(Color.BLACK);paint.setAlpha(Math.round((night?53:48)*shade));c.drawRoundRect(rect,19,19,paint);}
        if(emphasis<=0)return;paint.setStyle(Paint.Style.STROKE);
        float inset=clear?3:2;rect.set(-inset,-inset,getWidth()+inset,pictureHeight+inset);paint.setColor(0xFF090A0D);paint.setAlpha(Math.round((clear?242:160)*emphasis));paint.setStrokeWidth(clear?11:8);c.drawRoundRect(rect,19+inset,19+inset,paint);
        paint.setColor(clear?Color.WHITE:accent);paint.setAlpha(Math.round((clear?255:246)*emphasis));paint.setStrokeWidth(clear?5:3.5f);c.drawRoundRect(rect,19+inset,19+inset,paint);
    }
    protected void onDetachedFromWindow(){if(motion!=null)motion.cancel();super.onDetachedFromWindow();}
}
