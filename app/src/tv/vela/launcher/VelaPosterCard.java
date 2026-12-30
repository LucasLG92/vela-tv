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
    private Action action;
    // One label and glyph shared by the entire Home screen. The footer has no
    // focus stop or artwork of its own. It uses the card's existing transition.
    static final class Action {
        static final int HEIGHT=56;
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triangle=new Path();
        private final float size;
        private String label,source;
        private int boundWidth;
        private boolean withGlyph;
        private float start,baseline;
        Action(Context c){
            size=26*VelaReading.scale(c);
            ink.setColor(VelaTheme.INK);ink.setTypeface(Ui.semibold);
            triangle.moveTo(0,-10);triangle.lineTo(17,0);triangle.lineTo(0,10);triangle.close();
            ink.setStrokeJoin(Paint.Join.ROUND);ink.setStrokeWidth(3);
        }
        void bind(int width,String full,boolean resume){
            // Moving along a row tends to keep the service and action.
            if(width==boundWidth&&full.equals(source))return;
            boundWidth=width;source=full;
            int space=width-56;
            ink.setTextSize(size);
            label=full;
            float measured=ink.measureText(full);
            // A near miss should not drop the service name. Prefer a short
            // translation over tiny type on narrow posters and large text.
            if(measured>space*1.1f&&!resume){
                label=L10n.text("Play");measured=ink.measureText(label);
            }
            withGlyph=measured<=space*1.2f;
            if(!withGlyph)space+=32;
            if(measured>space){
                ink.setTextSize(size*space/measured);measured=ink.measureText(label);
            }
            start=(width-measured-(withGlyph?32:0))*.5f;
            baseline=-(ink.ascent()+ink.descent())*.5f;
        }
        void draw(Canvas canvas,int bottom,float light){
            ink.setAlpha(Math.round(255*light));
            int save=canvas.save();
            canvas.translate(start,bottom+HEIGHT*.5f);
            if(withGlyph){
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                canvas.drawPath(triangle,ink);
                ink.setStyle(Paint.Style.FILL);
            }
            canvas.drawText(label,withGlyph?32:0,baseline,ink);
            canvas.restoreToCount(save);
        }
    }
    void action(Action value){action=value;invalidate();}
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
        if(!yes)action=null;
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
    private void drawFocus(Canvas canvas){
        float inset=clear?3:2,radius=19+inset;
        int bottom=pictureHeight+(action==null?0:Action.HEIGHT);
        rect.set(-inset,-inset,getWidth()+inset,bottom+inset);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF090A0D);paint.setAlpha(Math.round((clear?242:160)*emphasis));
        paint.setStrokeWidth(clear?11:8);canvas.drawRoundRect(rect,radius,radius,paint);
        paint.setColor(clear?Color.WHITE:accent);paint.setAlpha(Math.round((clear?255:246)*emphasis));
        paint.setStrokeWidth(clear?5:3.5f);canvas.drawRoundRect(rect,radius,radius,paint);
        if(action!=null){
            // Fill to the stroke centre, covering its dark inner edge. Both
            // the frame and the footer stay behind the untouched artwork.
            paint.setStyle(Paint.Style.FILL);paint.setAlpha(Math.round(255*emphasis));
            rect.top=pictureHeight-2*radius;
            canvas.drawRoundRect(rect,radius,radius,paint);
            action.draw(canvas,pictureHeight,emphasis);
        }
    }
    @Override protected void dispatchDraw(Canvas c){
        if(emphasis>0&&action!=null)drawFocus(c);
        super.dispatchDraw(c);
        // Draw a small tint over existing pixels: no view-alpha layer or duplicate artwork bitmap.
        if(shade>0){rect.set(0,0,getWidth(),pictureHeight);paint.setStyle(Paint.Style.FILL);paint.setColor(Color.BLACK);paint.setAlpha(Math.round((night?53:48)*shade));c.drawRoundRect(rect,19,19,paint);}
        if(emphasis>0&&action==null)drawFocus(c);
    }
    protected void onDetachedFromWindow(){if(motion!=null)motion.cancel();super.onDetachedFromWindow();}
}
