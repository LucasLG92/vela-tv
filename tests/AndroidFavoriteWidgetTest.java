package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Select and launch real LEANBACK-only and LAUNCHER-only packages using the Home widget. */
public final class AndroidFavoriteWidgetTest extends Instrumentation {
    private static final String TV_PACKAGE = "tv.vela.fixture.replacement";
    private static final String TV_LABEL = "Vela fixture Original", MOBILE_LABEL = "Vela fixture Mobile";
    private Bundle args;
    private Context context;
    private Activity activity;
    private String phase = "setup";

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private String shell(String command) throws Exception {
        try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(command))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            for (int n; (n = input.read(buffer)) != -1;) bytes.write(buffer, 0, n);
            return bytes.toString("UTF-8");
        }
    }

    private void await(BooleanSupplier condition, String reason) {
        long end = SystemClock.uptimeMillis() + 12000;
        boolean[] found = {false};
        do {
            runOnMainSync(() -> found[0] = condition.getAsBoolean());
            if (found[0]) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(reason);
    }

    private void key(int code) { sendKeyDownUpSync(code); waitForIdleSync(); }

    private Object field(Object owner, String name) {
        try {
            java.lang.reflect.Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private VelaHub hub() { return (VelaHub) field(activity, "hub"); }

    @SuppressWarnings("unchecked")
    private List<View> rows() { return (List<View>) field(hub(), "controls"); }

    private static String title(View row) {
        if (!(row instanceof TextView)) return "";
        return ((TextView) row).getText().toString().split("\\n", 2)[0].replaceFirst("^✓\\s*", "");
    }

    private int index(String label) {
        if (hub() != null) {
            List<View> rows = rows();
            for (int i = 0; i < rows.size(); i++) if (label.equals(title(rows.get(i)))) return i;
        }
        return -1;
    }

    private void choose(String label) {
        await(() -> index(label) >= 0, "Missing settings row: " + label);
        int[] positions = new int[2];
        runOnMainSync(() -> {
            positions[0] = rows().indexOf(activity.getCurrentFocus());
            positions[1] = index(label);
        });
        if (positions[0] < 0) throw new AssertionError("Focus is outside picker before selecting " + label);
        for (int i = 0; i < Math.abs(positions[1] - positions[0]); i++)
            key(positions[0] < positions[1] ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
        await(() -> label.equals(title(activity.getCurrentFocus())), "D-pad could not reach " + label);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    private String firstApp() { return ((TextView) rows().get(0)).getText().toString(); }

    private void turnPage(String direction) {
        String first = firstApp();
        choose(direction);
        await(() -> !first.equals(firstApp()), "D-pad did not change the app page");
    }

    private void chooseApp(String label, String excluded) {
        String previous = L10n.text("‹ Previous"), next = L10n.text("Next ›");
        await(() -> hub() != null && rows().size() > 1, "Application list did not load");
        while (index(previous) >= 0) turnPage(previous);
        if (index(next) >= 0) {
            String first = firstApp();
            turnPage(next);
            turnPage(previous);
            if (!first.equals(firstApp())) throw new AssertionError("Previous did not restore the first page");
        }
        while (index(label) < 0 && index(next) >= 0) {
            if (excluded != null && index(excluded) >= 0) throw new AssertionError("Removed app still listed");
            turnPage(next);
        }
        if (excluded != null && index(excluded) >= 0) throw new AssertionError("Removed app still listed");
        choose(label);
    }

    private void restoreBackup(JSONObject backup) throws Exception {
        JSONObject validated = VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(backup)));
        VelaWorkspace.apply(context, validated, false);
        VelaWidgets.State state = VelaWidgets.read(context);
        if (!state.has("shortcut") || !("app:" + TV_PACKAGE).equals(state.shortcut))
            throw new AssertionError("Backup did not restore the chosen app");
        JSONObject settings = backup.getJSONObject("settings").getJSONObject("vela-widgets");
        JSONObject document = new JSONObject(settings.getString("document"));
        settings.put("document", document.put("shortcut", "app:content://tv.vela.invalid/item").toString());
        try {
            VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(backup)));
            throw new AssertionError("Import accepted a URI as an app package");
        } catch (IOException expected) {
            // The same backup passed above with a package ID.
        }
    }

    private View card(String label) {
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : matches) if (view.isShown() && view.isFocusable() && view.getContentDescription() != null
                && view.getContentDescription().toString().startsWith(VelaWidgets.label("shortcut") + ", ")
                && view.getContentDescription().toString().contains(", " + label + ", ")) return view;
        return null;
    }

    private void pressCard(String label) {
        await(() -> card(label) != null && activity.hasWindowFocus(), "Home shortcut missing: " + label);
        runOnMainSync(() -> card(label).requestFocus());
        await(() -> card(label) != null && card(label).hasFocus(), "Home shortcut cannot take focus");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    private void launchHome() {
        activity = startActivitySync(new Intent().setClassName(context, VelaEdition.home(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(activity::hasWindowFocus, "Home did not gain window focus");
    }

    private void finishHome() {
        if (activity != null) { runOnMainSync(activity::finish); waitForIdleSync(); activity = null; }
    }

    private void closeSettings() {
        await(() -> hub() != null && hub().page() == VelaHub.WIDGETS, "Selection did not return to widgets");
        for (int i = 0; i < 3 && hub() != null; i++) key(KeyEvent.KEYCODE_BACK);
        await(() -> hub() == null, "Back did not return to Home");
    }

    private void assertExternal(String pkg) {
        long end = SystemClock.uptimeMillis() + 12000;
        do {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                try { if (pkg.contentEquals(String.valueOf(root.getPackageName()))) return; }
                finally { root.recycle(); }
            }
            SystemClock.sleep(80);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError("Expected foreground package " + pkg);
    }

    @Override public void onStart() {
        context = getTargetContext();
        Bundle result = new Bundle();
        String previous = VelaWorkspace.active(context), profile = null, other = null;
        Ui.init(context);
        String oldLanguage = L10n.choice();
        SharedPreferences edition = VelaEdition.prefs(context);
        String oldMode = edition.getString("mode", null);
        SharedPreferences setup = context.getSharedPreferences("personalization", 0);
        Map<String, ?> oldSetup = setup.getAll();
        try {
            if (!TestEmulator.running(this)) throw new AssertionError("Owned emulator required");
            String output = shell("pm install -r /data/local/tmp/vela-app-replacement/app-1.apk");
            if (!output.contains("Success")) throw new AssertionError(output);
            profile = VelaWorkspace.create(context, "Favorite widget test");
            VelaWorkspace.select(context, profile);
            if (VelaEdition.unified(context)) edition.edit().putString("mode",
                    "unified-lite".equals(args.getString("fixture")) ? "lite" : "full").commit();
            setup.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            L10n.choose(context, args.getString("language", "es"));
            String chooseApp = L10n.text("Choose application");
            launchHome();
            phase = "enable shortcut and choose LEANBACK application";
            runOnMainSync(() -> ((VelaHub.Owner) activity).tools(VelaHub.WIDGETS));
            await(() -> index(VelaWidgets.label("shortcut")) >= 0, "Cannot open widgets settings");
            runOnMainSync(() -> rows().get(0).requestFocus());
            choose(VelaWidgets.label("shortcut"));
            choose(L10n.text("Quick access action"));
            choose(chooseApp);
            chooseApp(TV_LABEL, null);
            closeSettings();
            phase = "open selected TV app";
            pressCard(TV_LABEL);
            assertExternal(TV_PACKAGE);
            shell("input keyevent BACK");
            await(activity::hasWindowFocus, "Back from fixture did not return to Home");
            phase = "persist selection across Home recreation and profiles";
            finishHome();
            JSONObject backup = VelaWorkspace.snapshot(context);
            other = VelaWorkspace.create(context, "Other favorite widget test");
            VelaWorkspace.select(context, other);
            if (VelaWidgets.read(context).has("shortcut")) throw new AssertionError("Shortcut leaked to another profile");
            restoreBackup(backup);
            VelaWorkspace.select(context, profile);
            launchHome();
            await(() -> card(TV_LABEL) != null, "Reopened Home lost the favorite");
            phase = "recover after uninstall and choose LAUNCHER-only app";
            output = shell("pm uninstall " + TV_PACKAGE);
            if (!output.contains("Success")) throw new AssertionError(output);
            pressCard(chooseApp);
            chooseApp(MOBILE_LABEL, TV_LABEL);
            closeSettings();
            pressCard(MOBILE_LABEL);
            assertExternal(getContext().getPackageName());
            result.putString("result", "PASS " + (VelaEdition.lite(context) ? "Lite" : "Full")
                    + " D-pad selection, LEANBACK foreground launch, profile isolation, backup restore, URI import rejection, Home recreation, "
                    + "uninstall recovery and LAUNCHER-only foreground launch");
        } catch (Throwable failure) {
            result.putString("error", phase + "\n" + android.util.Log.getStackTraceString(failure));
        } finally {
            try {
                finishHome();
                VelaWorkspace.select(context, previous);
                if (other != null) VelaWorkspace.delete(context, other);
                if (profile != null) VelaWorkspace.delete(context, profile);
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
