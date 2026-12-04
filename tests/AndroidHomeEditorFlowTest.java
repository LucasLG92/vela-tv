package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Exercise the Home section move with a remote press held long enough for Android's ListView. */
public final class AndroidHomeEditorFlowTest extends Instrumentation {
    private Bundle args;
    private Activity activity;
    private Context context;
    private VelaHomeEditor editor;

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    private VelaHomeEditor findEditor(View view) {
        if (view instanceof VelaHomeEditor) return (VelaHomeEditor)view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                VelaHomeEditor found = findEditor(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void key(int code) { sendKeyDownUpSync(code); waitForIdleSync(); }

    private void holdOk() {
        long down = SystemClock.uptimeMillis();
        sendKeySync(new KeyEvent(down,down,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0,0,
                -1,0,0,InputDevice.SOURCE_DPAD));
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+200);
        sendKeySync(new KeyEvent(down,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0,0,
                -1,0,0,InputDevice.SOURCE_DPAD));
        waitForIdleSync();
    }

    private Object selected() { return editor.list.getSelectedItem(); }

    private void openEditor() {
        runOnMainSync(() -> {
            if (activity instanceof LiteHomeActivity) ((LiteHomeActivity)activity).toolsLayout();
            else ((HomeActivity)activity).toolsLayout();
        });
        long end = SystemClock.uptimeMillis()+12000;
        do {
            waitForIdleSync();
            runOnMainSync(() -> editor = findEditor(activity.getWindow().getDecorView()));
            if (editor != null && editor.list.hasFocus()) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis()<end);
        throw new AssertionError("Home editor did not open with focus on its list");
    }

    private void reorder() throws Exception {
        openEditor();
        if (editor.list.getSelectedItemPosition()<0) key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        int start = editor.list.getSelectedItemPosition();
        check(start==1,"Could not reach the second section");
        Object section = selected();
        String saved = VelaLayout.read(context).toString();
        runOnMainSync(() -> {
            ArrayList<View> buttons = new ArrayList<>();
            editor.findViewsWithText(buttons,L10n.text("Card size"),View.FIND_VIEWS_WITH_TEXT);
            for (View button:buttons) if (button.isShown() && button.requestFocus()) return;
            throw new AssertionError("Section card-size control missing");
        });
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        JSONObject sizes = editor.draft.optJSONObject("sizes");
        check(sizes!=null && sizes.has(section.toString()),"Remote did not stage a card-size change");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        check(editor.list.hasFocus() && section.equals(selected()),"Size change lost the section");
        String before = editor.draft.toString();
        holdOk();
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(editor.list.hasFocus() && section.equals(selected()) && editor.list.getSelectedItemPosition()==start+1
                && !before.equals(editor.draft.toString()), "Holding OK and pressing Down did not move the section");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(editor.list.getSelectedItemPosition()==start+1 && section.equals(selected()),"Bottom boundary lost the held section");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(editor.list.hasFocus() && section.equals(selected()),"Right left the held section");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        check(editor.list.hasFocus() && section.equals(selected()),"Sideways navigation left the held section");
        key(KeyEvent.KEYCODE_BACK);
        check(editor.list.hasFocus() && section.equals(selected()),
                "Undo should return to "+section+", focused "+selected());
        check(before.equals(editor.draft.toString()),"Undo changed the pre-move draft");
        check(saved.equals(VelaLayout.read(context).toString()),"Reordering wrote to the profile before Save");
        holdOk();
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_UP);
        check(editor.list.getSelectedItemPosition()==0 && section.equals(selected()),"Top boundary lost the held section");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(editor.list.hasFocus() && section.equals(selected()),"Placing the section lost its focus");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(!editor.list.hasFocus(),"Placed section could not be edited");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        check(editor.list.hasFocus() && section.equals(selected()),"Returning from details lost the moved section");
        check(saved.equals(VelaLayout.read(context).toString()),"Placing wrote the draft to disk");
        String expected = editor.draft.toString();
        for (int i=0; i<=editor.list.getCount() && !editor.save.hasFocus(); i++) key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(editor.save.hasFocus(),"Could not reach Save after placing a section");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(expected.equals(VelaLayout.read(context).toString()),"Save lost the placement");
    }

    @Override public void onStart() {
        context=getTargetContext();
        Bundle result=new Bundle();
        String previous=null, profile=null, oldMode=null, oldLanguage=null;
        SharedPreferences setup=context.getSharedPreferences("personalization",0), mode=VelaEdition.prefs(context);
        Map<String,?> originalSetup=setup.getAll();
        try {
            check(TestEmulator.running(this),"Owned emulator required");
            previous=VelaWorkspace.active(context);
            oldMode=mode.getString("mode",null);
            Ui.init(context);
            oldLanguage=L10n.choice();
            profile=VelaWorkspace.create(context,"Home move test");
            VelaWorkspace.select(context,profile);
            boolean lite="unified-lite".equals(args.getString("fixture"));
            mode.edit().putString("mode",lite?"lite":"full").commit();
            setup.edit().putBoolean("initialized",true).putBoolean("complete",true).commit();
            L10n.choose(context,args.getString("language","es"));
            // Cover absent and partial stored orders, including rows displayed only by the other edition.
            if (!lite) VelaLayout.save(context,new JSONObject().put("order",new JSONArray().put("inputs").put("recent")));
            activity=startActivitySync(new Intent().setClassName(context,VelaEdition.home(context))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            reorder();
            result.putString("result","PASS held OK, both move boundaries, sideways focus, exact undo with prior card-size edit, placement and explicit Save");
        } catch (Throwable failure) {
            result.putString("error",android.util.Log.getStackTraceString(failure));
        } finally {
            if (activity!=null) runOnMainSync(activity::finish);
            if (profile!=null) try {
                VelaWorkspace.select(context,previous);
                VelaWorkspace.delete(context,profile);
                mode.edit().putString("mode",oldMode).commit();
                SharedPreferences.Editor restore=setup.edit();
                for (String key:new String[]{"initialized","complete"}) {
                    if (originalSetup.containsKey(key)) restore.putBoolean(key,(Boolean)originalSetup.get(key));
                    else restore.remove(key);
                }
                restore.commit();
                L10n.choose(context,oldLanguage);
            } catch (Exception failure) { result.putString("cleanup",failure.toString()); }
        }
        finish(result.containsKey("error")||result.containsKey("cleanup")?1:-1,result);
    }
}
