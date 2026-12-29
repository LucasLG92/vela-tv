package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Reach, leave and deliberately clear app history using the remote in both editions. */
public final class AndroidAppMenusTest extends Instrumentation {
    private static final String REMOVED = "tv.vela.fixture.removed.from.tv";
    private Bundle args;
    private Activity activity;
    private Context context;

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private void await(BooleanSupplier done, String reason) {
        long end = SystemClock.uptimeMillis() + 9000;
        boolean[] ready = {false};
        do {
            runOnMainSync(() -> ready[0] = done.getAsBoolean());
            if (ready[0]) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(reason + " (" + artwork + ")");
    }

    private void key(int code) { sendKeyDownUpSync(code); waitForIdleSync(); }

    private View root() { return activity.getWindow().getDecorView(); }

    private TextView header(String title) {
        String text = L10n.text(title);
        ArrayList<View> matches = new ArrayList<>();
        root().findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        for (View v : matches) if (v.isShown() && v instanceof TextView
                && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        return null;
    }

    private <T extends View> T find(View v, Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            T child = find(((ViewGroup) v).getChildAt(i), type);
            if (child != null) return child;
        }
        return null;
    }

    private void home() {
        activity = startActivitySync(new Intent().setClassName(context, VelaEdition.home(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(() -> activity.hasWindowFocus() && find(root(), VelaStartApps.class) != null, "Home apps shortcut missing");
        runOnMainSync(() -> find(root(), VelaStartApps.class).getChildAt(0).requestFocus());
    }

    private void drawer() {
        home();
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(() -> header("Recently installed") != null, "Apps drawer missing");
        if (!VelaEdition.lite(context)) {
            await(() -> {
                InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
                return grid != null && grid.getChildCount() > 0 && grid.hasFocus();
            }, "Opening Apps normally did not focus the loaded grid");
            runOnMainSync(activity::finish);
            waitForIdleSync();
            home();
            // Hold the UI turn so the worker can only deliver the catalogue after focus has moved.
            boolean[] movedWhileLoading = {false};
            runOnMainSync(() -> {
                find(root(), VelaStartApps.class).getChildAt(0).performClick();
                InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
                movedWhileLoading[0] = grid != null && grid.appNames() == null && header("Recent apps").requestFocus();
            });
            if (!movedWhileLoading[0]) throw new AssertionError("Could not focus Recent apps before catalogue delivery");
            await(() -> find(root(), InstalledAppsGrid.class).getChildCount() > 0, "Full app grid did not finish loading");
            onHeader();
        }
        appArtwork();
        gridNavigation();
        appArtwork();
        runOnMainSync(() -> header("Recently installed").requestFocus());
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        onHeader();
    }

    private Object liteField(String name) {
        try {
            java.lang.reflect.Field field = activity.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(activity);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private int selectedApp() {
        InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
        if (grid != null) return grid.hasFocus() ? grid.getSelectedItemPosition() : -1;
        int slot = ((List<?>) liteField("tiles")).indexOf(activity.getCurrentFocus());
        return slot < 0 ? -1 : (Integer) liteField("appPage") * 12 + slot;
    }

    private android.graphics.Bitmap icon(View tile) {
        android.widget.ImageView image = find(tile, android.widget.ImageView.class);
        if (image == null || !(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)) return null;
        return ((android.graphics.drawable.BitmapDrawable) image.getDrawable()).getBitmap();
    }

    private void appArtwork() {
        boolean lite = VelaEdition.lite(context);
        await(() -> {
            InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
            if (lite) {
                List<?> images = (List<?>) liteField("appImages");
                if (images.isEmpty()) return false;
                for (Object image : images) if (icon((View) image) == null) return false;
            } else {
                if (grid == null || grid.getChildCount() == 0) return false;
                for (int i = 0; i < grid.getChildCount(); i++) if (icon(grid.getChildAt(i)) == null) {
                    artwork = "missing tile " + i + " of " + grid.getChildCount() + " at " + grid.getFirstVisiblePosition();
                    return false;
                }
            }
            return true;
        }, "Visible app icons did not settle");
        if (lite) return;
        boolean[] valid = {false};
        runOnMainSync(() -> {
            InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
            int bytes = 0, missing = 0, count = grid.getChildCount();
            // The grid can rebind a tile after a layout change even when its app is identical.
            grid.trim();
            for (int i = 0; i < count; i++) {
                View tile = grid.getChildAt(i);
                android.graphics.Bitmap picture = icon(tile);
                bytes += picture.getAllocationByteCount();
                grid.getAdapter().getView(grid.getFirstVisiblePosition() + i, tile, grid);
                if (icon(tile) != picture) missing++;
            }
            artwork = count + " visible icons, " + bytes + " bytes, " + missing + " lost on rebind";
            int width = grid.getResources().getDisplayMetrics().widthPixels;
            valid[0] = missing == 0 && (width > 1280 || bytes <= count * 128 * 128 * 4);
        });
        if (!valid[0]) throw new AssertionError(artwork);
    }

    private String artwork = "Lite";

    private void gridNavigation() {
        VelaAppActions.GridCursor cursor = new VelaAppActions.GridCursor();
        if (cursor.move(5, 8, 1, 1) != 7 || cursor.move(7, 8, 1, -1) != 5)
            throw new AssertionError("Short row lost preferred column");
        boolean lite = VelaEdition.lite(context);
        int rows = lite ? 2 : 3, span = rows * 6;
        if (cursor.move(11, span + 1, rows, 1) != span || cursor.move(span, span + 1, rows, 1) != span
                || cursor.move(span, span + 1, rows, -1) != 11)
            throw new AssertionError("Short page lost preferred slot");

        int[] count = {0};
        runOnMainSync(() -> {
            InstalledAppsGrid grid = find(root(), InstalledAppsGrid.class);
            count[0] = lite ? ((List<?>) liteField("apps")).size() : grid.getCount();
            int slot = Math.min(5, count[0] - 1);
            if (slot < 0) return;
            if (lite) ((View) ((List<?>) liteField("tiles")).get(slot)).requestFocus();
            else { grid.requestFocus(); grid.setSelection(slot); }
        });
        int slot = Math.min(5, count[0] - 1);
        if (slot < 0) throw new AssertionError("Empty emulator drawer");
        await(() -> selectedApp() == slot, "Could not select first-row app");
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(() -> selectedApp() == -1, "Up did not reach toolbar");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(() -> selectedApp() == slot, "Toolbar lost previous app selection");
        if (count[0] > span) {
            key(KeyEvent.KEYCODE_CHANNEL_UP);
            await(() -> selectedApp() == Math.min(span + slot, count[0] - 1), "CH+ lost app slot");
            key(KeyEvent.KEYCODE_PAGE_UP);
            await(() -> selectedApp() == slot, "Page up lost app slot");
        }
    }

    private void hiddenAppsRail() throws Exception {
        runOnMainSync(activity::finish);
        waitForIdleSync();
        VelaLayout.save(context, VelaLayout.read(context)
                .put("order", new org.json.JSONArray().put("tv").put("apps").put("inputs"))
                .put("hidden", new org.json.JSONArray().put("apps")));
        home();
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(() -> header("Recently installed") != null && selectedApp() == 0,
                "Home shortcut did not open hidden Apps");
        View[] nav = (View[]) liteField("navigation");
        View inputs = nav[0], tv = nav[1], apps = nav[2], settings = nav[3];
        View profile = (View) liteField("profileAction");
        await(() -> !apps.isShown(), "Apps should be hidden on the rail");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(tv::hasFocus, "Left from hidden Apps did not reach the first visible section");
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(profile::hasFocus, "Up from the first visible section missed Profiles");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(tv::hasFocus, "Profiles did not respect the custom order");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(inputs::hasFocus, "The rail did not skip hidden Apps");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(settings::hasFocus, "Settings unreachable after hiding Apps");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(() -> selectedApp() == 0, "Right did not restore the app highlighted before opening the rail");
        key(KeyEvent.KEYCODE_BACK);
        await(tv::hasFocus, "Back from hidden Apps left focus in the drawer");
        await(() -> tv.getNextFocusDownId() == inputs.getId() && settings.getNextFocusUpId() == inputs.getId(),
                "Android focus links did not match the visible rail");
    }

    private void onHeader() {
        await(() -> activity.hasWindowFocus() && header("Recent apps") != null
                && header("Recent apps").hasFocus(), "Focus did not return to Recent apps");
    }

    private void open() {
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(() -> !activity.hasWindowFocus(), "Recent apps dialog did not open");
    }

    // The accessible window tree also covers native dialogs on Android 8 (API 26).
    private void dialogState(String expected, boolean focus) {
        String text = L10n.text(expected);
        long end = SystemClock.uptimeMillis() + 6000;
        do {
            AccessibilityNodeInfo window = getUiAutomation().getRootInActiveWindow();
            if (window != null) {
                if (focus) {
                    AccessibilityNodeInfo active = window.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if (active != null && text.contentEquals(active.getText() == null ? "" : active.getText())) return;
                } else for (AccessibilityNodeInfo node : window.findAccessibilityNodeInfosByText(text))
                    if (text.contentEquals(node.getText() == null ? "" : node.getText())) return;
            }
            SystemClock.sleep(65);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError("Expected " + (focus ? "focus on " : "message ") + text);
    }

    private void expectHistory(List<String> history) {
        if (!VelaRecentActivity.apps(context).equals(history)) throw new AssertionError("Closing changed app history");
    }

    private void lastRowToClose(int installed) {
        open();
        for (int i = 0; i < installed; i++) key(KeyEvent.KEYCODE_DPAD_DOWN);
        dialogState("Close", true);
    }

    private void recentMenus() {
        VelaRecentActivity.save(context, "app", REMOVED, "Removed fixture", "");
        List<String> stale = VelaRecentActivity.apps(context);
        drawer();
        open();
        dialogState("Your recent apps are no longer available on this TV.", false);
        dialogState("Close", true);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        onHeader();
        expectHistory(stale);

        int installed = 0;
        for (SidebarApps.Choice app : SidebarApps.choices(context)) {
            if (VelaRecentActivity.appIntent(context, app.pkg) == null) continue;
            VelaRecentActivity.save(context, "app", app.pkg, app.label, "");
            if (++installed == 3) break;
        }
        if (installed == 0) throw new AssertionError("A launchable emulator app is required");
        List<String> history = VelaRecentActivity.apps(context);
        lastRowToClose(installed);
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        dialogState("Close", true);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        onHeader();
        expectHistory(history);

        lastRowToClose(installed);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        dialogState("Clear recent apps", true);
        key(KeyEvent.KEYCODE_BACK);
        onHeader();
        expectHistory(history);

        lastRowToClose(installed);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        dialogState("Clear recent apps", true);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        onHeader();
        if (!VelaRecentActivity.apps(context).isEmpty()) throw new AssertionError("Explicit clear left app history");
        open();
        dialogState("Apps you open from Vela appear here.", false);
        dialogState("Close", true);
        key(KeyEvent.KEYCODE_BACK);
        onHeader();
    }

    @Override public void onStart() {
        context = getTargetContext();
        Bundle result = new Bundle();
        try {
            if (!TestEmulator.running(this)) throw new IOException("Owned emulator required");
        } catch (IOException failure) {
            result.putString("error", failure.toString()); finish(1, result); return;
        }
        String original = VelaWorkspace.active(context), profile = null;
        SharedPreferences mode = VelaEdition.prefs(context), setup = context.getSharedPreferences("personalization", 0);
        String oldMode = mode.getString("mode", null);
        Map<String, ?> oldSetup = setup.getAll();
        Ui.init(context);
        String oldLanguage = L10n.choice();
        try {
            profile = VelaWorkspace.create(context, "App menus test");
            VelaWorkspace.select(context, profile);
            mode.edit().putString("mode", "unified-lite".equals(args.getString("fixture")) ? "lite" : "full").commit();
            setup.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            L10n.choose(context, args.getString("language", "es"));
            VelaLayout.save(context, VelaLayout.preset(VelaLayout.read(context), VelaLayout.DEVICES));
            recentMenus();
            if (VelaEdition.lite(context)) hiddenAppsRail();
            result.putString("result", "PASS remote navigation in recent apps, grid focus, short pages, unavailable history, Close, Back and deliberate clear. " + artwork);
        } catch (Throwable failure) {
            result.putString("error", android.util.Log.getStackTraceString(failure));
        } finally {
            if (activity != null) runOnMainSync(activity::finish);
            try {
                VelaWorkspace.select(context, original);
                if (profile != null) VelaWorkspace.delete(context, profile);
            } catch (IOException failure) { result.putString("cleanup", failure.toString()); }
            mode.edit().putString("mode", oldMode).commit();
            SharedPreferences.Editor restore = setup.edit();
            for (String key : new String[]{"initialized", "complete"}) {
                if (oldSetup.containsKey(key)) restore.putBoolean(key, (Boolean) oldSetup.get(key));
                else restore.remove(key);
            }
            restore.commit();
            L10n.choose(context, oldLanguage);
        }
        finish(result.containsKey("error") || result.containsKey("cleanup") ? 1 : -1, result);
    }
}
