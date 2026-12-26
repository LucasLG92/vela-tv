package tv.vela.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;

/** One short focus treatment; geometry and the surrounding layout never move. */
final class VelaFocus {
    static boolean reduced(Context c){return VelaPerformance.limitMotion(c)||!ValueAnimator.areAnimatorsEnabled()||VelaWorkspace.prefs(c,"visuals").getBoolean("reducedMotion",false)||VelaEdition.lite(c)&&VelaWorkspace.prefs(c,"lite_home").getBoolean("reduce_motion",false);}
    private static final android.view.animation.DecelerateInterpolator EASE=new android.view.animation.DecelerateInterpolator(1.5f);
    static void card(View v,boolean focused){
        boolean instant=reduced(v.getContext());
        float scale=focused&&!instant?1.028f:1;
        v.animate().scaleX(scale).scaleY(scale).translationY(focused&&!instant?-2:0)
                .translationZ(focused?10:0).setDuration(instant?0:130).setInterpolator(EASE).start();
    }
    // Move only the new section. The navigation rail, widgets and wallpaper stay anchored.
    static void enter(View content){
        settle(content);
        if(reduced(content.getContext()))return;
        content.setTranslationY(16);
        content.animate().translationY(0).setDuration(170).setInterpolator(EASE).start();
    }
    static void settle(View content){
        if(content==null||content.getTranslationY()==0)return;
        content.animate().cancel();
        content.setTranslationY(0);
    }
}
