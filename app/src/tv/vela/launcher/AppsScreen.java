package tv.vela.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** The application library lives in Home and releases its recycled icon grid on pause. */
final class AppsScreen extends VelaScreen {
    private FrameLayout root;
    private InstalledAppsGrid grid;
    private int selection;
    private View recent;
    AppsScreen(Activity owner,Navigation navigation){super(owner,navigation);}
    protected void onCreate(Bundle state){if(state!=null)selection=state.getInt("selection",0);}
    protected void onResume(){
        root=new FrameLayout(this);
        TextView status=label(Ui.tr("Carregando aplicativos…","Loading apps…","Cargando aplicaciones…"),24);
        status.setFocusable(true);
        status.setFocusableInTouchMode(true);
        status.setDefaultFocusHighlightEnabled(false);
        VelaAppActions.toolbarSurface(root);
        TextView count=label("",22);
        count.setTypeface(Ui.displaySemibold);count.setGravity(Gravity.CENTER);count.setTextColor(VelaTheme.cue(Appearance.accent(this)));
        count.setSingleLine();count.setAutoSizeTextTypeUniformWithConfiguration(16,22,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        place(count,87,15,116,62);
        TextView organize=headerButton("Organize",VelaTheme.Mark.ORGANIZE);
        TextView visibility=headerButton("Visible apps",VelaTheme.Mark.VISIBLE);
        TextView history=headerButton("Recent apps",VelaTheme.Mark.HISTORY);
        TextView installed=headerButton("Recently installed",VelaTheme.Mark.DOWNLOAD);
        organize.setOnKeyListener((v,key,event)->{
            if(event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_LEFT){
                navigation.navigationTarget(this).requestFocus();return true;
            }
            return downToGrid(key,event);
        });
        visibility.setOnKeyListener((v,key,event)->downToGrid(key,event));
        history.setOnKeyListener((v,key,event)->downToGrid(key,event));
        installed.setOnKeyListener((v,key,event)->downToGrid(key,event));
        installed.setOnClickListener(v->VelaAppActions.installed(owner,v,this::startActivity));
        organize.setOnClickListener(v->{if(owner instanceof VelaHub.Owner)((VelaHub.Owner)owner).tools(6);});
        history.setOnClickListener(v->VelaAppActions.recent(owner,this::startActivity,()->updateRecent(installed)));
        visibility.setOnClickListener(v->VelaAppActions.visibility(owner,v,grid.appNames(),()->{
            grid.applyVisibility(false);
            updateRecent(installed);
            visibility.requestFocus();
        }));
        place(organize,211,18,194,56);
        place(visibility,410,18,273,56);
        place(history,688,18,249,56);
        place(installed,944,18,300,56);
        organize.setNextFocusRightId(visibility.getId());visibility.setNextFocusLeftId(organize.getId());
        visibility.setNextFocusRightId(history.getId());history.setNextFocusLeftId(visibility.getId());
        history.setNextFocusRightId(installed.getId());installed.setNextFocusLeftId(history.getId());
        place(status,80,130,1520,70);
        updateRecent(installed);
        TextView hint=label("",21);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        hint.setText(VelaAppActions.appHint());
        hint.setTextColor(VelaTheme.MUTED);
        hint.setSingleLine();
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setVisibility(View.GONE);
        place(hint,82,874,1180,46);
        TextView range=label("",21);
        range.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        range.setTextDirection(View.TEXT_DIRECTION_LTR);
        range.setVisibility(View.GONE);
        place(range,1288,874,420,46);
        grid=new InstalledAppsGrid(this,Arrays.asList(SidebarApps.slots(this)),history,visibility,status,count,hint,range,app->{
            Intent intent=HomeApps.launchIntent(getPackageManager(),app.pkg);
            if(intent!=null)startActivity(intent);
        });
        grid.setOnItemLongClickListener((parent,tile,position,id)->{
            SidebarApps.Choice app=(SidebarApps.Choice)parent.getItemAtPosition(position);
            if(app!=null)VelaAppActions.details(this,app.pkg,this::startActivity);
            return true;
        });
        place(grid,26,112,1738,748);
        grid.initialSelection(selection);
        setContentView(root);
        status.requestFocus();
    }
    private void updateRecent(View installed){
        if(recent!=null){root.removeView(recent);recent=null;}
        installed.setNextFocusRightId(View.NO_ID);
        org.json.JSONObject item=VelaRecentActivity.available(this);
        if(item.length()>0&&(owner instanceof HomeActivity||VelaRecentActivity.intent(this,item)!=null)){
            recent=new VelaRecentActivity.Card(this,item,()->{if(owner instanceof HomeActivity)((HomeActivity)owner).reopenActivity(item);else {Intent intent=VelaRecentActivity.intent(this,item);if(intent!=null)startActivity(intent);}});
            place(recent,1260,6,430,78);
            recent.setNextFocusLeftId(installed.getId());
            installed.setNextFocusRightId(recent.getId());
            recent.setOnKeyListener((v,k,e)->downToGrid(k,e));
        }
    }
    private boolean downToGrid(int key,KeyEvent event){
        return event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_DOWN&&grid!=null&&grid.returnFromToolbar();
    }
    private TextView headerButton(String title,VelaTheme.Mark mark){
        TextView button=label(L10n.text(title),22);
        button.setGravity(Gravity.CENTER);button.setId(View.generateViewId());button.setFocusable(true);button.setFocusableInTouchMode(true);
        button.setDefaultFocusHighlightEnabled(false);
        VelaAppActions.toolbarAction(button,mark);
        return button;
    }
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(VelaTheme.SECONDARY);v.setTypeface(Ui.medium);return v;}
    private void place(View v,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;root.addView(v,p);}
    void packagesChanged(String pkg){if(grid!=null)grid.packagesChanged(pkg);}
    void focusGrid(){if(grid!=null&&!root.hasFocus())grid.requestFocus();}
    @Override boolean standaloneChrome(){return false;}
    @Override boolean navigationLeft(){View focus=owner.getCurrentFocus();
        return grid==null||((focus==grid)?grid.getSelectedItemPosition()%InstalledAppsGrid.COLUMNS==0:
                focus==null||focus.getNextFocusLeftId()==View.NO_ID);}
    protected void onPause(){recent=null;if(grid!=null){selection=Math.max(0,grid.getSelectedItemPosition());grid.release();grid=null;}if(root!=null)root.removeAllViews();}
    protected void onDestroy(){onPause();}
    @Override void onTrimMemory(int level){if(grid!=null)grid.trim();}
    protected void onSaveInstanceState(Bundle out){out.putInt("selection",grid==null?selection:Math.max(0,grid.getSelectedItemPosition()));}
}
