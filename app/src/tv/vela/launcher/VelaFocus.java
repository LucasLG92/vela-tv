package tv.vela.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;

/** Keep focus and section motion local to the foreground, without relayout. */
final class VelaFocus {
    static boolean reduced(Context c){return VelaPerformance.limitMotion(c)||!ValueAnimator.areAnimatorsEnabled()||VelaWorkspace.prefs(c,"visuals").getBoolean("reducedMotion",false)||VelaEdition.lite(c)&&VelaWorkspace.prefs(c,"lite_home").getBoolean("reduce_motion",false);}
    private static final android.view.animation.DecelerateInterpolator EASE=new android.view.animation.DecelerateInterpolator(1.5f);
    static void card(View v,boolean focused){
        boolean instant=reduced(v.getContext());
        float scale=focused&&!instant?1.028f:1;
        v.animate().scaleX(scale).scaleY(scale).translationY(focused&&!instant?-2:0)
                .translationZ(focused?10:0).setDuration(instant?0:130).setInterpolator(EASE).start();
    }
    static void enter(View content){enter(content,false);}
    static void enter(View content,boolean returning){
        settle(content);
        // A newly mounted pane has no layout yet. Check the window so a cold
        // start draws in place and a live switch can begin on its first frame.
        if(!content.isAttachedToWindow()||!content.getRootView().isLaidOut()||!content.isShown()
                ||reduced(content.getContext()))return;
        boolean balanced=VelaPerformance.balanced(content.getContext());
        int offset=balanced?22:32;
        content.setTranslationX(returning?-offset:offset);
        content.animate().translationX(0).setDuration(balanced?150:180).setInterpolator(EASE).start();
    }
    static void settle(View content){
        if(content==null||content.getTranslationX()==0&&content.getTranslationY()==0)return;
        content.animate().cancel();
        content.setTranslationX(0);
        content.setTranslationY(0);
    }
}
