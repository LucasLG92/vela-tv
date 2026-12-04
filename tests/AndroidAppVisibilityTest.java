package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** Exercise the real drawer and multi-choice dialog with a LEANBACK-only and a LAUNCHER-only APK. */
public final class AndroidAppVisibilityTest extends Instrumentation {
    private static final String TV = "tv.vela.fixture.replacement", TV_LABEL = "Vela fixture Original";
    private static final String MOBILE_LABEL = "Vela fixture Mobile", MISSING = "tv.vela.fixture.uninstalled";
    private Activity activity;
    private Context context;
    private Bundle args;
    private ListView list;
    private String mobile, phase;

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private void await(BooleanSupplier condition, String reason) {
        long end = SystemClock.uptimeMillis() + 10000;
        boolean[] found = {false};
        do {
            runOnMainSync(() -> found[0] = condition.getAsBoolean());
            if (found[0]) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(reason);
    }

    private static <T extends View> T find(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T match = find(group.getChildAt(i), type);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static TextView label(View root, String text) {
        ArrayList<View> matches = new ArrayList<>();
        root.findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        for (View view : matches) if (view instanceof TextView && view.isShown()
                && text.contentEquals(((TextView) view).getText())) return (TextView) view;
        return null;
    }

    @SuppressWarnings("unchecked")
    private View dialog() {
        List<View> roots;
        if (Build.VERSION.SDK_INT >= 29) roots = android.view.inspector.WindowInspector.getGlobalWindowViews();
        else {
            // Public WindowInspector was added in API 29. API 26 exposes the same roots internally.
            try {
                Class<?> manager = Class.forName("android.view.WindowManagerGlobal");
                Object instance = manager.getMethod("getInstance").invoke(null);
                java.lang.reflect.Field views = manager.getDeclaredField("mViews");
                views.setAccessible(true);
                roots = (List<View>) views.get(instance);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        for (View root : roots) if (root != root() && root.hasWindowFocus()) return root;
        return null;
    }

    private View root() { return activity.getWindow().getDecorView(); }
    private void key(int code) { sendKeyDownUpSync(code); waitForIdleSync(); }

    private void launchDrawer(boolean tv, boolean phone) {
        activity = startActivitySync(new Intent().setClassName(context, VelaEdition.home(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(() -> {
            VelaStartApps row = find(root(), VelaStartApps.class);
            return activity.hasWindowFocus() && row != null && row.getChildCount() == 1 + (tv ? 1 : 0) + (phone ? 1 : 0)
                    && (label(row, TV_LABEL) != null) == tv && (label(row, MOBILE_LABEL) != null) == phone;
        }, "HDMI shortcuts did not reflect the visible packages");
        runOnMainSync(() -> find(root(), VelaStartApps.class).getChildAt(0).requestFocus());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        grid(tv, phone);
    }

    private void grid(boolean tv, boolean phone) {
        int count = (tv ? 1 : 0) + (phone ? 1 : 0);
        await(() -> {
            View button = label(root(), L10n.text("Visible apps"));
            if (button == null) return false;
            View drawer = (View) button.getParent();
            return label(drawer, count + L10n.text(count == 1 ? " app" : " apps")) != null && tile(drawer, TV_LABEL) == tv && tile(drawer, MOBILE_LABEL) == phone;
        }, "Drawer count or visible fixture tiles differed, expected " + count);
    }

    private static boolean tile(View drawer, String title) {
        ArrayList<View> matches = new ArrayList<>();
        drawer.findViewsWithText(matches, title, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : matches) if (view.isShown() && (title.contentEquals(view.getContentDescription())
                || (title + ", " + L10n.text("Favorite")).contentEquals(view.getContentDescription()))) return true;
        return false;
    }

    private void capture(String name) throws Exception {
        // Window focus updates before the compositor finishes opening or dismissing the dialog.
        getUiAutomation().waitForIdle(650, 5000);
        Bitmap frame = getUiAutomation().takeScreenshot();
        check(frame != null, "Could not capture " + name);
        try (FileOutputStream stream = new FileOutputStream(new File(context.getExternalFilesDir(null), "app-visibility-" + name + ".png"))) {
            check(frame.compress(Bitmap.CompressFormat.PNG, 100, stream), "Could not encode " + name);
        } finally { frame.recycle(); }
    }

    private void closeHome() {
        if (activity != null) {
            runOnMainSync(activity::finish);
            waitForIdleSync();
            activity = null;
        }
    }

    private static int x(View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return location[0] + view.getWidth() / 2;
    }

    private void header(String text) {
        TextView target = label(root(), L10n.text(text));
        check(target != null, "Missing drawer header " + text);
        // Anchor at a neighbouring header, then use the real horizontal focus chain.
        if (activity.getCurrentFocus() != target) {
            runOnMainSync(() -> label(root(), L10n.text("Recently installed")).requestFocus());
            for (int i = 0; i < 5 && activity.getCurrentFocus() != target; i++) {
                View focus = activity.getCurrentFocus();
                check(focus != null, "No focus in the drawer");
                key(x(focus) < x(target) ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
            }
        }
        check(target.hasFocus(), "D-pad could not reach " + text);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    private void openEditor(boolean tv, boolean phone) {
        header("Visible apps");
        await(() -> dialog() != null && (list = find(dialog(), ListView.class)) != null
                && list.getChoiceMode() == ListView.CHOICE_MODE_MULTIPLE && list.getCount() > 0, "Visibility editor did not open");
        check(list.isItemChecked(index(TV_LABEL)) == tv && list.isItemChecked(index(MOBILE_LABEL)) == phone,
                "Incorrect visible-state checkmarks");
    }

    private int index(String name) {
        for (int i = 0; i < list.getCount(); i++) if (name.equals(list.getItemAtPosition(i).toString())) return i;
        throw new AssertionError("Package missing from the visibility editor: " + name);
    }

    private void toggle(String name) {
        int destination = index(name);
        boolean before = list.isItemChecked(destination);
        runOnMainSync(list::requestFocus);
        for (int i = 0; i <= list.getCount() && list.getSelectedItemPosition() != destination; i++)
            key(list.getSelectedItemPosition() < destination ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
        check(list.getSelectedItemPosition() == destination, "D-pad could not select " + name);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        check(before != list.isItemChecked(destination), "OK did not toggle " + name);
    }

    private void finishEditor(boolean save) {
        View button = dialog().findViewById(save ? android.R.id.button1 : android.R.id.button2);
        check(button instanceof TextView && L10n.text(save ? "Save" : "Cancel").equalsIgnoreCase(
                ((TextView) button).getText().toString()), "Missing dialog action");
        // Right is the drawer's direct path to Save. Cancel also remains reachable below the list.
        if (save) {
            key(KeyEvent.KEYCODE_DPAD_RIGHT);
            check(button.hasFocus(), "Right did not move from the selected row to Save");
        } else {
            for (int i = 0; i <= list.getCount() && list.hasFocus(); i++) key(KeyEvent.KEYCODE_DPAD_DOWN);
        }
        View focused = dialog().findFocus();
        check(focused != null, "No focused dialog action");
        if (focused != button) key(x(focused) < x(button) ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
        check(button.hasFocus(), "D-pad could not reach the " + (save ? "Save" : "Cancel") + " button");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(activity::hasWindowFocus, "Dialog did not close");
        list = null;
    }

    private void otherSurfaces(boolean tvVisible) throws Exception {
        VelaToolsData tools = new VelaToolsData(activity) {
            List<VelaShows.Airing> airings(VelaGuideSearch.Titles titles, CancellationSignal signal) { throw new AssertionError(); }
            List<VelaHub.Hit> channels(String query, int page, CancellationSignal signal) { throw new AssertionError(); }
            public VelaToolsData.Report diagnosis(CancellationSignal signal) { throw new AssertionError(); }
            public void repair() { throw new AssertionError(); }
            public void activate(VelaHub.Hit hit) { throw new AssertionError(); }
            public void closed(boolean changed) {}
        };
        Set<String> search = new HashSet<>();
        VelaVoice.Request query = new VelaVoice.Request("", "Vela fixture", VelaVoice.APP, false, 0, false);
        for (VelaHub.Hit hit : tools.voiceSearch(query, 0, new CancellationSignal())) search.add(hit.title);
        check(search.contains(TV_LABEL) == tvVisible && search.contains(MOBILE_LABEL), "Application search leaked or lost a package");
        check(TV.equals(VelaRecentActivity.available(context).optString("key")) == tvVisible, "Recent activity card leaked or lost the TV package");
        View drawer = (View) label(root(), L10n.text("Visible apps")).getParent();
        VelaRecentActivity.Card card = find(drawer, VelaRecentActivity.Card.class);
        check((card != null && card.isShown() && label(card, TV_LABEL) != null) == tvVisible, "Wrong recent activity card in the drawer");
        for (String chooser : new String[]{"Recent apps", "Recently installed"}) {
            header(chooser);
            await(() -> dialog() != null && label(dialog(), MOBILE_LABEL) != null, "Missing visible mobile fixture in " + chooser);
            check((label(dialog(), TV_LABEL) != null) == tvVisible, "Wrong TV package visibility in " + chooser);
            key(KeyEvent.KEYCODE_BACK);
            await(activity::hasWindowFocus, "Back did not close " + chooser);
        }
    }

    private void verifyBackup(String first, String other, Set<String> expected) throws Exception {
        JSONObject snapshot = VelaWorkspace.snapshot(context);
        VelaWorkspace.select(context, other);
        check(VelaLayout.hiddenApps(context).isEmpty(), "Visibility leaked to a fresh profile");
        VelaWorkspace.apply(context, VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(snapshot))), false);
        check(VelaLayout.hiddenApps(context).equals(expected), "Backup round trip lost hidden packages");
        JSONObject settings = snapshot.getJSONObject("settings").getJSONObject("vela-layout");
        JSONObject layout = new JSONObject(settings.getString("document"));
        settings.put("document", layout.put("hiddenApps", new JSONArray().put(TV).put(TV)).toString());
        try {
            VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(snapshot)));
            throw new AssertionError("Backup import accepted duplicate hidden packages");
        } catch (IOException expectedFailure) {
            // The identical backup with valid package entries passed above.
        }
        layout.remove("hiddenApps");
        settings.put("document", layout.toString());
        VelaWorkspace.apply(context, VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(snapshot))), false);
        check(VelaLayout.hiddenApps(context).isEmpty(), "An older backup failed to restore default visibility");
        VelaWorkspace.select(context, first);
        check(VelaLayout.hiddenApps(context).equals(expected), "Editing the restored copy changed the source profile");
    }

    @Override public void onStart() {
        context = getTargetContext();
        mobile = getContext().getPackageName();
        Bundle result = new Bundle();
        String original = VelaWorkspace.active(context), first = null, other = null;
        SharedPreferences edition = VelaEdition.prefs(context), setup = context.getSharedPreferences("personalization", 0);
        String oldMode = edition.getString("mode", null);
        Map<String, ?> oldSetup = setup.getAll();
        Ui.init(context);
        String oldLanguage = L10n.choice();
        try {
            phase = "prepare isolated profile and launchable fixtures";
            check(TestEmulator.running(this), "Owned emulator required");
            first = VelaWorkspace.create(context, "App visibility test");
            other = VelaWorkspace.create(context, "Visibility restore test");
            VelaWorkspace.select(context, first);
            if (VelaEdition.unified(context)) edition.edit().putString("mode",
                    "unified-lite".equals(args.getString("fixture")) ? "lite" : "full").commit();
            setup.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            L10n.choose(context, args.getString("language", "es"));
            Set<String> initial = new HashSet<>();
            for (String category : Arrays.asList(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER))
                for (ResolveInfo app : context.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                    String pkg = app.activityInfo.packageName;
                    if (!pkg.equals(context.getPackageName()) && pkg.contains(".")) initial.add(pkg);
                }
            check(initial.remove(TV) && initial.remove(mobile), "Install both fixture APKs before running");
            initial.add(MISSING);
            VelaLayout.save(context, VelaLayout.preset(VelaLayout.read(context), VelaLayout.DEVICES)
                    .put("appsOrder", new JSONArray().put(TV).put(mobile)));
            VelaLayout.setHiddenApps(context, initial);
            VelaRecentActivity.save(context, "app", mobile, MOBILE_LABEL, "");
            VelaRecentActivity.save(context, "app", TV, TV_LABEL, "");
            VelaWorkspace.prefs(context, "sidebar_apps").edit().putString("slots", new JSONArray().put(TV).toString()).commit();
            launchDrawer(true, true);
            phase = "cancel an edit with the remote";
            openEditor(true, true);
            toggle(TV_LABEL);
            finishEditor(false);
            grid(true, true);
            check(VelaLayout.hiddenApps(context).equals(initial), "Cancel wrote pending changes");
            phase = "filter TV-only package across launcher surfaces";
            otherSurfaces(true);
            openEditor(true, true);
            toggle(TV_LABEL);
            finishEditor(true);
            grid(false, true);
            otherSurfaces(false);
            check(new JSONArray(VelaWorkspace.prefs(context, "sidebar_apps").getString("slots", "[]")).getString(0).equals(TV)
                    && LiteCatalog.app(context, TV) != null, "Hiding the app lost a manual favorite or the unfiltered picker entry");
            Set<String> expected = new HashSet<>(initial);
            expected.add(TV);
            check(VelaLayout.hiddenApps(context).equals(expected), "Saving forgot an unavailable package or changed another package");
            closeHome();
            verifyBackup(first, other, expected);
            launchDrawer(false, true);
            phase = "hide last app and recover from the empty drawer";
            openEditor(false, true);
            capture("editor");
            toggle(MOBILE_LABEL);
            finishEditor(true);
            grid(false, false);
            await(() -> label(root(), L10n.text("Visible apps")).hasFocus(), "Empty drawer did not focus the visibility editor");
            closeHome();
            launchDrawer(false, false);
            await(() -> label(root(), L10n.text("Visible apps")).hasFocus(), "Reopened empty drawer did not focus the editor");
            await(() -> label(root(), L10n.text("OK · Open app     Hold OK · App info")) == null, "Empty drawer advertised an unavailable action");
            capture("empty");
            openEditor(false, false);
            toggle(TV_LABEL);
            toggle(MOBILE_LABEL);
            finishEditor(true);
            grid(true, true);
            otherSurfaces(true);
            check(VelaLayout.hiddenApps(context).equals(initial), "Restoring apps changed other hidden choices");
            result.putString("result", "PASS " + (VelaEdition.lite(context) ? "Lite" : "Full") + " D-pad Cancel/Save, both launcher categories, "
                    + "last app and empty-drawer recovery, HDMI, search, recent apps/card, recently installed, absent package, restart, profiles and backup");
        } catch (Throwable failure) {
            result.putString("error", phase + "\n" + android.util.Log.getStackTraceString(failure));
        } finally {
            try {
                closeHome();
                VelaWorkspace.select(context, original);
                if (other != null) VelaWorkspace.delete(context, other);
                if (first != null) VelaWorkspace.delete(context, first);
                edition.edit().putString("mode", oldMode).commit();
                SharedPreferences.Editor restore = setup.edit();
                for (String name : new String[]{"initialized", "complete"}) {
                    if (oldSetup.containsKey(name)) restore.putBoolean(name, (Boolean) oldSetup.get(name));
                    else restore.remove(name);
                }
                restore.commit();
                L10n.choose(context, oldLanguage);
            } catch (Exception failure) { result.putString("cleanup", failure.toString()); }
        }
        finish(result.containsKey("error") || result.containsKey("cleanup") ? 1 : -1, result);
    }
}
