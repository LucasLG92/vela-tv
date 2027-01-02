package tv.vela.launcher;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Real destination layout with no navigation authority. Never put it on the activity stack. */
final class RailDestination extends FrameLayout implements VelaScreen.Navigation,HomeLiveTvView.Host {
    private final View button;
    private VelaScreen screen;
    private HomeLiveTvView guide;
    private boolean closed;

    RailDestination(Activity owner,View button,String title,int index){
        super(owner);
        this.button=button;
        setBackground(VelaTheme.canvas());
        setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Keep the 1920 design grid intact, reserving room for the open capsule.
        FrameLayout stage=new FrameLayout(owner);
        stage.setPivotX(0);stage.setPivotY(0);
        float scale=index==6?.86f:.85f;
        stage.setScaleX(scale);stage.setScaleY(scale);
        stage.setTranslationX(index==6?269:276);stage.setTranslationY(index==6?0:72);
        addView(stage,new LayoutParams(1920,1080));
        if(index==6){
            guide=new HomeLiveTvView(owner,this,this,false,true);
            stage.addView(guide,new LayoutParams(1920,1080));
        }else{
            screen=index==4?new AppsScreen(owner,this):index==5?
                    new InputsScreen(owner,this,((HomeActivity)owner).createInputsSource()):new SettingsScreen(owner,this);
        }
        TextView heading=new TextView(owner);
        heading.setText(index==6?L10n.text("Guide"):title);
        heading.setTextColor(VelaTheme.WHITE);heading.setTypeface(Ui.displaySemibold);
        heading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,42);
        LayoutParams p=new LayoutParams(1410,66);p.leftMargin=190;p.topMargin=44;
        stage.addView(heading,p);
    }
    // D-pad stays in the rail, and pointer remotes must not activate a preview.
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event){return true;}
    @Override public boolean onTouchEvent(android.view.MotionEvent event){return true;}
    void show(){
        if(guide!=null)guide.resume();
        else{
            screen.create(new Intent(),null);
            if(!(screen instanceof SettingsScreen))screen.resume();
        }
    }
    void release(){
        closed=true;
        if(guide!=null)guide.destroy();
        if(screen!=null)screen.destroy();
        removeAllViews();
    }
    public boolean embedded(){return true;}
    public View navigationTarget(VelaScreen from){return button;}
    public void content(VelaScreen from,View view){
        if(closed)return;
        FrameLayout stage=(FrameLayout)getChildAt(0);
        if(stage.getChildCount()>1)stage.removeViewAt(1);
        LayoutParams p=new LayoutParams(1790,940);p.leftMargin=112;p.topMargin=116;
        stage.addView(view,p);
    }
    public void open(VelaScreen from,Intent intent){}
    public void close(VelaScreen from){}
    public void fullscreen(VelaScreen from,boolean enabled){}
    public void permission(VelaScreen from,String[] permissions,int request){}
    public void changed(VelaScreen from){}
    public boolean ownsFocus(){return false;}
    public void focusNavigation(){}
    public void contentFocused(View view){}
    public void modal(boolean open){}
}
