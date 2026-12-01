package tv.vela.launcher;

import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import android.app.*;import android.content.*;import android.graphics.*;import android.os.*;import android.view.*;import java.io.*;import java.lang.reflect.*;import java.util.*;

/** Focused HDMI UI coverage, with simulated hardware and intercepted passthrough intents. */
public final class LiteInterfaceInputsTest extends Instrumentation {
    static final class Source implements TvInputs.Source {
        final Context c;Runnable listener;final List<TvInputs.Raw> entries=new ArrayList<>();
        Source(Context c){this.c=c;entries.add(new TvInputs.Raw("p1",null,"HDMI 1","",TvInputs.CONNECTED));entries.add(new TvInputs.Raw("box","p1","MECOOL KM2 Plus","",TvInputs.CONNECTED));entries.add(new TvInputs.Raw("p2",null,"HDMI 2","",TvInputs.CONNECTED));entries.add(new TvInputs.Raw("switch","p2","Nintendo Switch","",TvInputs.CONNECTED));entries.add(new TvInputs.Raw("p3",null,"HDMI 3","",TvInputs.DISCONNECTED));}
        public List<TvInputs.Entry> read(){return TvInputs.resolve(c,entries);}public void start(Runnable r){listener=r;}public void stop(){listener=null;}
    }
    public static final class Home extends LiteHomeActivity {Source source;Intent opened;int launches;
        @Override public void startActivity(Intent intent){if(Intent.ACTION_VIEW.equals(intent.getAction())&&intent.getData()!=null&&"android.media.tv".equals(intent.getData().getAuthority())){
            opened=new Intent(intent);launches++;return;
        }super.startActivity(intent);}
        protected boolean allowAutomaticChecks(){return false;}protected TvInputs.Source createInputsSource(){source=new Source(this);return source;}}
    private Home activity;private Context context;private String old,profile,language;
    public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{return name.equals(LiteHomeActivity.class.getName())?new Home():super.newActivity(loader,name,intent);}
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    Object field(Object value,String name)throws Exception{for(Class<?> c=value.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(value);}catch(NoSuchFieldException absent){}throw new NoSuchFieldException(name);}
    void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    View findText(View view,String label){
        if(view instanceof TextView&&label.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=findText(group.getChildAt(i),label);
                if(found!=null)return found;
            }
        }
        return null;
    }
    void press(View control){
        check(control!=null,"Missing control");
        while(!control.isClickable()&&control.getParent() instanceof View)control=(View)control.getParent();
        check(control.isClickable()&&control.isFocusable(),"Control is unreachable with the remote");
        ui(control::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }
    void hold(View control){
        ui(control::requestFocus);
        long down=SystemClock.uptimeMillis();
        sendKeySync(new KeyEvent(down,down,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+200);
        sendKeySync(new KeyEvent(down,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
        waitForIdleSync();
    }
    AccessibilityNodeInfo findDialogNode(AccessibilityNodeInfo node,String label,boolean port){
        if(node==null)return null;
        String value=node.getText()==null?"":node.getText().toString();
        boolean matches=label==null?node.isEditable():value.equalsIgnoreCase(label)||(port&&value.startsWith(label+" "));
        if(matches)return node;
        for(int i=0;i<node.getChildCount();i++){
            AccessibilityNodeInfo found=findDialogNode(node.getChild(i),label,port);
            if(found!=null)return found;
        }
        return null;
    }
    AccessibilityNodeInfo dialogNode(String label,boolean port){
        long end=SystemClock.uptimeMillis()+4000;
        do{
            if(!activity.hasWindowFocus()){
                AccessibilityNodeInfo found=findDialogNode(getUiAutomation().getRootInActiveWindow(),label,port);
                if(found!=null)return found;
            }
            SystemClock.sleep(60);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Native dialog missing "+(label==null?"name field":label));
    }
    void tapNode(AccessibilityNodeInfo control){
        while(control!=null&&!control.isClickable())control=control.getParent();
        check(control!=null,"Dialog item is not actionable");
        check(control.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Native dialog action failed");
        waitForIdleSync();
    }
    void waitForDialogClose(){
        long end=SystemClock.uptimeMillis()+4000;
        while(!activity.hasWindowFocus()&&SystemClock.uptimeMillis()<end){
            SystemClock.sleep(60);waitForIdleSync();
        }
        check(activity.hasWindowFocus(),"Launcher did not regain focus after closing the dialog");
    }
    void selectNextPort(View first,View next){
        ui(first::requestFocus);
        long end=SystemClock.uptimeMillis()+4000;
        while(!next.hasFocus()&&SystemClock.uptimeMillis()<end){
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            if(!next.hasFocus())SystemClock.sleep(80);
        }
        check(next.hasFocus(),"Remote did not reach the renamed port after editing");
    }
    void portControls(View content,List<View> tiles)throws Exception{
        String rename=L10n.text("Rename input"),manage=L10n.text("Manage HDMI inputs"),save=L10n.text("Save");
        hold(tiles.get(1));
        press(findText(content,rename));
        Bundle input=new Bundle();
        input.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Consola del salón");
        check(dialogNode(null,false).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,input),"Could not edit port name");
        tapNode(dialogNode(save,false));waitForDialogClose();
        check(TvInputs.alias(context,"p2").equals("Consola del salón")
                &&tiles.get(1).getContentDescription().toString().contains("Consola del salón"),"Edited name did not reach the card");
        selectNextPort(tiles.get(0),tiles.get(1));
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        long launchedBy=SystemClock.uptimeMillis()+1200;
        while(activity.launches==1&&SystemClock.uptimeMillis()<launchedBy){SystemClock.sleep(40);waitForIdleSync();}
        check(activity.launches==2&&activity.opened!=null
                &&android.media.tv.TvContract.buildChannelUriForPassthroughInput("switch").equals(activity.opened.getData()),
                "Renamed input missed CEC child: launches="+activity.launches+" data="+(activity.opened==null?"null":activity.opened.getData())+" focus="+activity.getCurrentFocus());

        hold(tiles.get(1));
        press(findText(content,L10n.text("Hide input")));
        check(TvInputs.hidden(context,"p2")&&tiles.size()==2&&tiles.contains(activity.getCurrentFocus()),
                "Hiding the selected port lost remote focus");
        for(View tile:tiles)check(!tile.getContentDescription().toString().contains("HDMI 2"),"Hidden port remained on the shelf");
        ui(()->{TvInputs.setHidden(context,"p1",true);TvInputs.setHidden(context,"p3",true);activity.source.listener.run();});
        long end=SystemClock.uptimeMillis()+4000;
        while(findText(content,manage)==null&&SystemClock.uptimeMillis()<end){SystemClock.sleep(75);waitForIdleSync();}
        press(findText(content,manage));
        AccessibilityNodeInfo row=dialogNode("HDMI 2",true);
        check(row.isCheckable()&&!row.isChecked(),"Hidden port should start unchecked in the manager");
        tapNode(row);key(KeyEvent.KEYCODE_BACK);waitForDialogClose();
        check(TvInputs.hidden(context,"p2"),"Dismissing the manager committed a pending visibility change");

        press(findText(content,manage));tapNode(dialogNode("HDMI 2",true));tapNode(dialogNode(save,false));waitForDialogClose();
        check(tiles.size()==1&&tiles.get(0).getContentDescription().toString().contains("Consola del salón")
                &&TvInputs.hidden(context,"p1")&&!TvInputs.hidden(context,"p2")&&TvInputs.hidden(context,"p3"),
                "Recovery did not restore the chosen port and retain its custom name");
        hold(tiles.get(0));press(findText(content,rename));
        tapNode(dialogNode(L10n.text("Automatic"),false));waitForDialogClose();
        check(TvInputs.alias(context,"p2").isEmpty()&&tiles.get(0).getContentDescription().toString().contains("Nintendo Switch"),
                "Removing the alias failed to restore the manufacturer's name");
        check(activity.launches==2,"A long press, dialog action or return also launched playback");
    }
    void settingsManager(View content,View[] nav)throws Exception{
        press(nav[3]);
        View[] categories=(View[])field(field(activity,"settingsView"),"categories");
        press(categories[1]);
        press(findText(content,L10n.text("HDMI layout")));
        View manage=findText(content,L10n.text("Manage HDMI inputs"));
        check(manage!=null&&manage.isShown(),"The HDMI layout settings are missing the input manager");
    }
    private boolean captures;
    private void capture(String name)throws IOException{
        if(!captures)return;
        Bitmap image=getUiAutomation().takeScreenshot();check(image!=null&&image.getWidth()==3840,"Native 4K required");
        try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),name))){
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }finally{image.recycle();}
    }
    public void onCreate(Bundle args){super.onCreate(args);captures=args==null||!"false".equals(args.getString("captures"));start();}
    public void onStart(){Bundle result=new Bundle();context=getTargetContext();try{
        try(ParcelFileDescriptor p=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(p)){check(in.read()=='1',"Owned emulator required");}
        old=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"HDMI "+SystemClock.elapsedRealtime());VelaWorkspace.select(context,profile);Ui.init(context);language=L10n.choice();L10n.choose(context,"es");Ui.init(context);activity=(Home)startActivitySync(new Intent(context,LiteHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        List<View> tiles=(List<View>)field(activity,"tiles");View[] nav=(View[])field(activity,"navigation");check(tiles.size()==3,"CEC metadata duplicated physical inputs");List<TvInputs.Entry> entries=activity.source.read();check(entries.get(0).title.equals("MECOOL")&&entries.get(2).title.equals("HDMI 3"),"A disconnected port acquired a device identity");
        View name=(View)field(activity,"heroName"),art=(View)field(activity,"heroWell"),open=(View)field(activity,"heroOpen"),content=(View)field(activity,"content");check(name.getRight()<art.getLeft()&&art.getRight()<=content.getWidth(),"Featured device text and artwork overlap");check(open.getBottom()<386,"Primary action overlaps the input shelf");
        ui(tiles.get(0)::requestFocus);key(KeyEvent.KEYCODE_DPAD_LEFT);check(nav[0].hasFocus(),"Left edge did not reach the sidebar");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(tiles.get(0).hasFocus(),"Right did not return to the inputs");key(KeyEvent.KEYCODE_DPAD_RIGHT);check(tiles.get(1).hasFocus(),"Device selection did not move with the remote");
        if(captures)Thread.sleep(4200);capture("uiux-04-inputs.png");
        ui(nav[0]::requestFocus);key(KeyEvent.KEYCODE_DPAD_DOWN);check(nav[1].hasFocus()&&((Integer)field(activity,"section"))==0,"Focus changed the selected destination before activation");if(captures)Thread.sleep(200);capture("navigation-hdmi-expanded.png");key(KeyEvent.KEYCODE_BACK);check(!(Boolean)field(activity,"sidebarOpen")&&tiles.get(1).hasFocus(),"Back did not restore the selected device without rebuilding its cards");

        key(KeyEvent.KEYCODE_DPAD_CENTER);check(activity.launches==1,"Selected device did not request native passthrough");
        portControls(content,tiles);settingsManager(content,nav);
        result.putString("result","PASS reversible HDMI names, CEC destination after rename, hide-selected focus, canceled and saved all-hidden recovery, settings manager, Lite featured HDMI bounds, original device artwork, CEC grouping, disconnected identity, sidebar return, remote device selection and intercepted passthrough launch. No physical TV or input changed.");
    }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,old);VelaWorkspace.delete(context,profile);}if(language!=null)L10n.choose(context,language);}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
}
