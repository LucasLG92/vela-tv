package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;

public final class AndroidAppReplacementTest extends Instrumentation {
    private static final String PKG = "tv.vela.fixture.replacement";
    private static final String OLD = "Vela fixture Original", NEW = "Vela fixture Updated";
    private Activity activity;

    private String shell(String command) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(command))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            for (int n; (n = in.read(buf)) != -1;) bytes.write(buf, 0, n);
            return bytes.toString("UTF-8");
        }
    }
    private void install(int version) throws Exception {
        String output = shell("pm install -r /data/local/tmp/vela-app-replacement/app-" + version + ".apk");
        if (!output.contains("Success")) throw new AssertionError(output);
    }
    private void await(BooleanSupplier ready, String error) {
        long until = SystemClock.uptimeMillis() + 5500;
        do {
            boolean[] ok = {false}; runOnMainSync(() -> ok[0] = ready.getAsBoolean());
            if (ok[0]) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError(error);
    }
    private static <T extends View> T find(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        }
        return null;
    }
    private View root() { return activity.getWindow().getDecorView(); }
    private TextView shortcut(String title) {
        VelaStartApps row = find(root(), VelaStartApps.class);
        if (row != null) for (int i = 0; i < row.getChildCount(); i++) {
            TextView button = (TextView) row.getChildAt(i);
            if (title.contentEquals(button.getText())) return button;
        }
        return null;
    }
    private boolean inGrid(String title) {
        if (activity instanceof LiteHomeActivity) {
            java.util.ArrayList<View> matches = new java.util.ArrayList<>();
            root().findViewsWithText(matches, title, View.FIND_VIEWS_WITH_TEXT);
            for (View match : matches) if (match instanceof TextView && title.contentEquals(((TextView)match).getText())
                    && match.isShown()) return true;
            return false;
        }
        InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
        if (grid != null) for (int i = 0; i < grid.getCount(); i++)
            if (title.equals(((SidebarApps.Choice) grid.getItemAtPosition(i)).label)) return true;
        return false;
    }
    private View favorite(String title) {
        java.util.ArrayList<View> matching = new java.util.ArrayList<>();
        root().findViewsWithText(matching, title, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : matching) if (title.contentEquals(view.getContentDescription()) && view.isShown()) return view;
        return null;
    }
    private void checkMode(Context c, boolean lite, boolean grid) throws Exception {
        shell("pm uninstall " + PKG);
        install(1);
        VelaEdition.prefs(c).edit().putString("mode", lite ? "lite" : "full").commit();
        activity = startActivitySync(new Intent(c, lite ? LiteHomeActivity.class : HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(() -> shortcut(OLD) != null, "Initial HDMI shortcut missing");
        if (grid) {
            runOnMainSync(() -> find(root(), VelaStartApps.class).getChildAt(0).performClick());
            await(() -> inGrid(OLD), "Initial installed app missing");
        }
        if (!grid || !lite) {
            runOnMainSync(() -> (grid ? favorite(OLD) : shortcut(OLD)).requestFocus());
            await(() -> (grid ? favorite(OLD) : shortcut(OLD)).hasFocus(), "Initial shortcut lost focus");
        }
        install(2);
        if (grid) {
            await(() -> inGrid(NEW) && !inGrid(OLD), "Apps still shows the old app label");
            if (!lite) await(() -> favorite(NEW) != null && favorite(NEW).hasFocus() && favorite(OLD) == null, "Sidebar favorite still shows the old label");
        } else {
            await(() -> shortcut(NEW) != null && shortcut(NEW).hasFocus() && shortcut(OLD) == null, "HDMI shortcut lost its focus or still shows the old alias");
            String[] launched = {""};
            ActivityMonitor monitor = new ActivityMonitor() {
                @Override public ActivityResult onStartActivity(Intent intent) {
                    if (intent.getComponent() != null && PKG.equals(intent.getComponent().getPackageName())) {
                        launched[0] = intent.getComponent().getClassName();
                        return new ActivityResult(Activity.RESULT_OK, null);
                    }
                    return null;
                }
            };
            addMonitor(monitor);
            try { runOnMainSync(() -> shortcut(NEW).performClick()); }
            finally { removeMonitor(monitor); }
            if (!(PKG + ".Updated").equals(launched[0])) throw new AssertionError("Wrong component " + launched[0]);
        }
        if (!shell("pm uninstall " + PKG).contains("Success")) throw new AssertionError("Uninstall failed");
        await(() -> grid ? !inGrid(NEW) && (lite || favorite(NEW) == null) : shortcut(NEW) == null, "Uninstalled app remains visible");
        install(2);
        await(() -> grid ? inGrid(NEW) && (lite || favorite(NEW) != null) : shortcut(NEW) != null, "Reinstalled app missing");
        if (!Arrays.asList(SidebarApps.slots(c)).contains(PKG)) throw new AssertionError("Stored favorite was lost");
    }

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        Context c = getTargetContext();
        String originalProfile = VelaWorkspace.active(c), profile = null;
        SharedPreferences edition = VelaEdition.prefs(c), prefs = Personalization.prefs(c);
        String oldMode = edition.getString("mode", null);
        boolean hadInitialized = prefs.contains("initialized"), hadComplete = prefs.contains("complete");
        boolean initialized = prefs.getBoolean("initialized", false), complete = prefs.getBoolean("complete", false);
        try {
            if (!TestEmulator.running(this)) throw new AssertionError("Owned emulator required");
            profile = VelaWorkspace.create(c, "App change test");
            VelaWorkspace.select(c, profile);
            prefs.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            VelaLayout.save(c, VelaLayout.preset(VelaLayout.read(c), VelaLayout.DEVICES)
                    .put("appsOrder", new JSONArray().put(PKG)));
            SidebarApps.prefs(c).edit().putString("slots", new JSONArray().put(PKG).toString()).commit();
            for (String surface : Arrays.asList("Full HDMI", "Lite HDMI", "Full apps and favorite", "Lite apps")) {
                try { checkMode(c, surface.startsWith("Lite"), surface.contains("apps")); result.putString(surface, "PASS"); }
                catch (Throwable e) { result.putString(surface, e.toString()); }
                finally { if (activity != null) runOnMainSync(activity::finish); waitForIdleSync(); activity = null; }
            }
        } catch (Throwable e) { result.putString("error", e.toString()); }
        finally {
            try { VelaWorkspace.select(c, originalProfile); if (profile != null) VelaWorkspace.delete(c, profile); }
            catch (Exception e) { result.putString("cleanup", e.toString()); }
            edition.edit().putString("mode", oldMode).commit();
            SharedPreferences.Editor restore = prefs.edit();
            if (hadInitialized) restore.putBoolean("initialized", initialized); else restore.remove("initialized");
            if (hadComplete) restore.putBoolean("complete", complete); else restore.remove("complete");
            restore.commit();
        }
        boolean success = result.size() == 4;
        for (String key : result.keySet()) success &= "PASS".equals(result.getString(key));
        finish(success ? -1 : 1, result);
    }
}
