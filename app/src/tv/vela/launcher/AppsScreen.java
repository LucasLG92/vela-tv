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
        TextView count=label("",22);
        count.setGravity(Gravity.CENTER_VERTICAL);
        place(count,80,16,230,62);
        TextView organize=headerButton("Organize");
        TextView history=headerButton("Recent apps");
        TextView installed=headerButton("Recently installed");
        organize.setOnKeyListener((v,key,event)->{
            if(event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_LEFT){
                navigation.navigationTarget(this).requestFocus();return true;
            }
            return downToGrid(key,event);
        });
        history.setOnKeyListener((v,key,event)->downToGrid(key,event));
        installed.setOnKeyListener((v,key,event)->downToGrid(key,event));
        installed.setOnClickListener(v->VelaAppActions.installed(owner,v,this::startActivity));
        organize.setOnClickListener(v->{if(owner instanceof VelaHub.Owner)((VelaHub.Owner)owner).tools(6);});
        history.setOnClickListener(v->VelaAppActions.recent(owner,this::startActivity,()->{
            if(recent!=null&&VelaRecentActivity.available(this).length()==0){
                recent.setVisibility(View.GONE);installed.setNextFocusRightId(View.NO_ID);
            }
        }));
        place(history,553,18,288,56);
        place(installed,855,18,292,56);
        history.setNextFocusRightId(installed.getId());installed.setNextFocusLeftId(history.getId());
        organize.setNextFocusRightId(history.getId());history.setNextFocusLeftId(organize.getId());
        place(organize,325,18,206,56);
        place(status,80,130,1520,70);
        org.json.JSONObject item=VelaRecentActivity.available(this);
        if(item.length()>0&&(owner instanceof HomeActivity||VelaRecentActivity.intent(this,item)!=null)){
            recent=new VelaRecentActivity.Card(this,item,()->{if(owner instanceof HomeActivity)((HomeActivity)owner).reopenActivity(item);else {Intent intent=VelaRecentActivity.intent(this,item);if(intent!=null)startActivity(intent);}});
            place(recent,1170,6,520,78);
            recent.setNextFocusLeftId(installed.getId());
            installed.setNextFocusRightId(recent.getId());
            recent.setOnKeyListener((v,k,e)->e.getAction()==KeyEvent.ACTION_DOWN&&k==KeyEvent.KEYCODE_DPAD_DOWN&&grid!=null&&grid.requestFocus());
        }
        grid=new InstalledAppsGrid(this,Arrays.asList(SidebarApps.slots(this)),history,status,count,app->{
            Intent intent=HomeApps.launchIntent(getPackageManager(),app.pkg);
            if(intent!=null)startActivity(intent);
        },false);
        grid.setOnItemLongClickListener((parent,tile,position,id)->{
            SidebarApps.Choice app=(SidebarApps.Choice)parent.getItemAtPosition(position);
            if(app!=null)VelaAppActions.details(this,app.pkg,this::startActivity);
            return true;
        });
        place(grid,26,128,1738,770);
        place(label(L10n.text("OK · Open app     Hold OK · App info"),20),80,906,1500,52);
        grid.initialSelection(selection);
        setContentView(root);
    }
    private boolean downToGrid(int key,KeyEvent event){
        return event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_DOWN&&grid!=null&&grid.requestFocus();
    }
    private TextView headerButton(String title){
        TextView button=label(L10n.text(title),22);
        button.setGravity(Gravity.CENTER);button.setId(View.generateViewId());button.setFocusable(true);button.setFocusableInTouchMode(true);
        button.setDefaultFocusHighlightEnabled(false);
        button.setBackground(VelaTheme.shape(VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));
        button.setOnFocusChangeListener((v,focused)->{
            button.setTextColor(focused?VelaTheme.INK:VelaTheme.SECONDARY);
            button.setBackground(VelaTheme.shape(focused?Appearance.accent(this):VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));
        });
        return button;
    }
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(VelaTheme.SECONDARY);v.setTypeface(Ui.medium);return v;}
    private void place(View v,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;root.addView(v,p);}
    void packagesChanged(String pkg){if(grid!=null)grid.packagesChanged(pkg);}
    void focusGrid(){if(grid!=null)grid.requestFocus();}
    @Override boolean standaloneChrome(){return false;}
    @Override boolean navigationLeft(){View focus=owner.getCurrentFocus();
        return grid==null||((focus==grid)?grid.getSelectedItemPosition()%InstalledAppsGrid.COLUMNS==0:
                focus==null||focus.getNextFocusLeftId()==View.NO_ID);}
    protected void onPause(){recent=null;if(grid!=null){selection=Math.max(0,grid.getSelectedItemPosition());grid.release();grid=null;}if(root!=null)root.removeAllViews();}
    protected void onDestroy(){onPause();}
    @Override void onTrimMemory(int level){if(grid!=null)grid.trim();}
    protected void onSaveInstanceState(Bundle out){out.putInt("selection",grid==null?selection:Math.max(0,grid.getSelectedItemPosition()));}
}
