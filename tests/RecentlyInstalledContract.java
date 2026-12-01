package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.PatternMatcher;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ListView;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Shared contract for the installed-apps dialog in both native launchers. */
final class RecentlyInstalledContract {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void await(BooleanSupplier condition, String message) {
        long end = SystemClock.uptimeMillis() + 10000;
        do {
            if (condition.getAsBoolean()) return;
            SystemClock.sleep(60);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(message);
    }

    private static List<VelaAppActions.Installed> checkCatalogue(Activity owner) throws Exception {
        List<LiteCatalog.App> catalogue = LiteCatalog.apps(owner);
        Map<String, Long> installTimes = new HashMap<>();
        for (LiteCatalog.App app : catalogue) {
            String pkg = app.component.getPackageName();
            PackageInfo info = owner.getPackageManager().getPackageInfo(pkg, 0);
            if (info.applicationInfo != null && info.firstInstallTime > 0 && (info.applicationInfo.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0)
                installTimes.put(pkg, info.firstInstallTime);
        }
        List<VelaAppActions.Installed> rows = VelaAppActions.newest(owner, catalogue);
        check(rows.size() == Math.min(12, installTimes.size()), "Wrong installed app count");
        List<Long> newestTimes = new ArrayList<>(installTimes.values());
        Collections.sort(newestTimes, Collections.reverseOrder());
        Set<String> seen = new HashSet<>();
        Collections.reverse(catalogue);
        List<VelaAppActions.Installed> reversed = VelaAppActions.newest(owner, catalogue);
        for (int i = 0; i < rows.size(); i++) {
            VelaAppActions.Installed row = rows.get(i);
            String pkg = row.app.component.getPackageName();
            check(seen.add(pkg) && installTimes.containsKey(pkg), "Unexpected installed app " + pkg);
            check(row.firstInstallTime == installTimes.get(pkg) && row.firstInstallTime == newestTimes.get(i),
                    "Wrong first-install timestamp or order for " + pkg);
            check(row.app.component.equals(reversed.get(i).app.component), "Unstable install order for " + pkg);
        }
        check(VelaAppActions.newest(owner, Collections.emptyList()).isEmpty(), "Empty catalogue returned apps");
        return rows;
    }

    private static AccessibilityNodeInfo list(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if ("android.widget.ListView".contentEquals(node.getClassName())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = list(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void texts(AccessibilityNodeInfo node, List<String> result) {
        if (node == null) return;
        if (node.getText() != null && node.getText().length() > 0) result.add(node.getText().toString());
        for (int i = 0; i < node.getChildCount(); i++) texts(node.getChild(i), result);
    }

    private static String label(List<VelaAppActions.Installed> rows, int index) {
        LiteCatalog.App app = rows.get(index).app;
        for (int i = 0; i < rows.size(); i++)
            if (i != index && app.title.equals(rows.get(i).app.title)) return app.title + " · " + app.component.getPackageName();
        return app.title;
    }

    // WindowInspector is public from API 29. Older devices expose the adapter count through accessibility.
    private static final class NativeWindow {
        static ListView find(View view) {
            if (view instanceof ListView) return (ListView)view;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup)view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    ListView found = find(group.getChildAt(i));
                    if (found != null) return found;
                }
            }
            return null;
        }
        static void checkRows(Instrumentation test, List<VelaAppActions.Installed> rows) {
            List<String> labels = new ArrayList<>();
            test.runOnMainSync(() -> {
                for (View root : WindowInspector.getGlobalWindowViews()) {
                    if (!root.hasWindowFocus()) continue;
                    ListView list = find(root);
                    if (list == null || list.getAdapter() == null) continue;
                    for (int i = 0; i < list.getCount(); i++) {
                        View row = list.getAdapter().getView(i, null, list);
                        TextView title = row.findViewById(android.R.id.text1);
                        labels.add(title == null ? "" : title.getText().toString());
                    }
                    break;
                }
            });
            List<String> expected = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) expected.add(label(rows, i));
            check(expected.equals(labels), "Wrong installed app rows: expected " + expected + ", observed " + labels);
        }
    }

    private static void key(Instrumentation test, int code) {
        test.sendKeyDownUpSync(code);
        test.waitForIdleSync();
    }

    private static void selectRow(Instrumentation test, int index) {
        key(test, KeyEvent.KEYCODE_DPAD_CENTER);
        await(() -> {
            AccessibilityNodeInfo rows = list(test.getUiAutomation().getRootInActiveWindow());
            return rows != null && rows.getChildCount() > index;
        }, "Install chooser did not reopen");
        if (index > 0) key(test, KeyEvent.KEYCODE_DPAD_DOWN);
    }

    private static void holdOk(Instrumentation test) {
        long start = SystemClock.uptimeMillis();
        int code = KeyEvent.KEYCODE_DPAD_CENTER;
        test.sendKeySync(new KeyEvent(start, start, KeyEvent.ACTION_DOWN, code, 0));
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 200);
        test.sendKeySync(new KeyEvent(start, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0));
        test.waitForIdleSync();
    }

    interface GridCheck { void verify() throws Exception; }

    static void verify(Instrumentation test, Activity owner, View recent, GridCheck grid) throws Exception {
        List<VelaAppActions.Installed> rows = checkCatalogue(owner);
        Map<String, ?> history = new HashMap<>(VelaRecentActivity.prefs(owner).getAll());
        Map<String, ?> layout = new HashMap<>(VelaLayout.prefs(owner).getAll());
        test.runOnMainSync(recent::requestFocus);
        key(test, KeyEvent.KEYCODE_DPAD_RIGHT);
        View header = owner.getCurrentFocus();
        String title = L10n.text("Recently installed");
        check(header instanceof TextView && title.contentEquals(((TextView)header).getText()),
                "Right from Recent apps did not reach Recently installed");
        key(test, KeyEvent.KEYCODE_DPAD_CENTER);
        await(() -> !owner.hasWindowFocus(), "Recently installed dialog did not open");
        if (rows.isEmpty()) {
            String empty = L10n.text("Apps you install on this TV appear here.");
            await(() -> {
                AccessibilityNodeInfo root = test.getUiAutomation().getRootInActiveWindow();
                return root != null && !root.findAccessibilityNodeInfosByText(empty).isEmpty();
            }, "Missing empty installed-apps message");
        } else {
            await(() -> {
                AccessibilityNodeInfo list = list(test.getUiAutomation().getRootInActiveWindow());
                return list != null && list.getChildCount() >= Math.min(2, rows.size());
            }, "Installed-app rows did not appear");
            AccessibilityNodeInfo list = list(test.getUiAutomation().getRootInActiveWindow());
            if (android.os.Build.VERSION.SDK_INT >= 29) NativeWindow.checkRows(test, rows);
            else {
                AccessibilityNodeInfo.CollectionInfo info = list.getCollectionInfo();
                check(info != null && info.getRowCount() == rows.size(),
                        "Wrong install count: expected " + rows.size() + ", observed " + (info == null ? "unknown" : info.getRowCount()));
            }
            DateFormat date = DateFormat.getDateInstance(DateFormat.MEDIUM, L10n.locale());
            for (int i = 0; i < list.getChildCount(); i++) {
                List<String> lines = new ArrayList<>();
                texts(list.getChild(i), lines);
                check(lines.size() >= 2 && label(rows, i).equals(lines.get(0))
                                && date.format(new Date(rows.get(i).firstInstallTime)).equals(lines.get(1)),
                        "Incorrect installed-app label, order or missing date at " + i + ": " + lines);
            }
        }
        key(test, KeyEvent.KEYCODE_BACK);
        await(() -> owner.hasWindowFocus() && header.hasFocus(), "Back did not return to the install header");
        check(history.equals(VelaRecentActivity.prefs(owner).getAll()), "Opening installed apps recorded activity");
        check(layout.equals(VelaLayout.prefs(owner).getAll()), "Opening installed apps changed the app layout");
        key(test, KeyEvent.KEYCODE_DPAD_DOWN);
        grid.verify();
        if (rows.isEmpty()) return;
        test.runOnMainSync(header::requestFocus);

        // Select a visible row, including the second namesake when the two fixture apps head the list.
        int index = Math.min(1, rows.size() - 1);
        String pkg = rows.get(index).app.component.getPackageName();
        Intent target = VelaRecentActivity.appIntent(owner, pkg);
        check(target != null && target.getComponent() != null, "Missing launch target for " + pkg);
        List<ComponentName> launched = new ArrayList<>();
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                launched.add(intent.getComponent());
                return new Instrumentation.ActivityResult(Activity.RESULT_OK, null);
            }
        };
        IntentFilter info = new IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        info.addDataScheme("package");
        info.addDataSchemeSpecificPart(pkg, PatternMatcher.PATTERN_LITERAL);
        Instrumentation.ActivityMonitor details = test.addMonitor(info, null, true);
        test.addMonitor(monitor);
        try {
            selectRow(test, index);
            holdOk(test);
            check(details.getHits() == 1 && launched.isEmpty(), "Holding OK did not open only app info for " + pkg);
            if (!owner.hasWindowFocus()) key(test, KeyEvent.KEYCODE_BACK);
            await(() -> owner.hasWindowFocus() && header.hasFocus(), "App info did not return to its install header");
            check(history.equals(VelaRecentActivity.prefs(owner).getAll()), "App info changed recent activity");

            selectRow(test, index);
            key(test, KeyEvent.KEYCODE_DPAD_CENTER);
            await(owner::hasWindowFocus, "Selecting an install did not close the chooser");
            test.waitForIdleSync();
            check(launched.equals(Collections.singletonList(target.getComponent())), "Wrong app launched: " + launched);
            List<String> opened = VelaRecentActivity.apps(owner);
            check(!opened.isEmpty() && pkg.equals(opened.get(0)), "Opening installed app bypassed recent activity");
        } finally {
            test.removeMonitor(monitor);
            test.removeMonitor(details);
        }
    }
}
