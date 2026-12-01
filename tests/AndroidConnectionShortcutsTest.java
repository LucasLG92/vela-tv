package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.json.JSONObject;

/** Exercises both Home entry points with the public Bluetooth and Wi-Fi handlers on Android. */
public final class AndroidConnectionShortcutsTest extends Instrumentation {
    private static final int BUTTON = KeyEvent.KEYCODE_PROG_RED;
    private Bundle args;
    private Context context;
    private Activity home;
    private String phase = "setup";
    private final List<Intent> launches = new ArrayList<>();
    private final ActivityMonitor monitor = new ActivityMonitor() {
        @Override public ActivityResult onStartActivity(Intent intent) {
            if (intent.getAction() == null || !(intent.getAction().startsWith("android.settings.")
                    || intent.getAction().startsWith("com.android.tv.settings.")
                    || intent.getAction().equals("com.google.android.intent.action.CONNECT_INPUT"))) return null;
            launches.add(new Intent(intent));
            return new ActivityResult(Activity.RESULT_CANCELED, null);
        }
    };

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    private void await(Supplier<Boolean> test, String message) {
        long end = SystemClock.uptimeMillis() + 10000;
        boolean[] ready = new boolean[1];
        do {
            runOnMainSync(() -> ready[0] = test.get());
            if (ready[0]) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(message);
    }

    private VelaHub hub() {
        try {
            java.lang.reflect.Field f = home.getClass().getDeclaredField("hub");
            f.setAccessible(true);
            return (VelaHub) f.get(home);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void openHome() {
        home = startActivitySync(new Intent().setClassName(context, VelaEdition.home(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(home::hasWindowFocus, "Home is not in the foreground");
    }

    private void finishHome() {
        if (home != null) { runOnMainSync(home::finish); waitForIdleSync(); home = null; }
    }

    private View find(String label, boolean card) {
        ArrayList<View> found = new ArrayList<>();
        View root = card ? home.getWindow().getDecorView() : hub();
        if (root == null) return null;
        root.findViewsWithText(found, label, card ? View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION : View.FIND_VIEWS_WITH_TEXT);
        for (View v : found) {
            if (!v.isShown() || !v.isFocusable()) continue;
            if (card && String.valueOf(v.getContentDescription()).startsWith("Quick access, " + label + ", ")) return v;
            if (!card && v instanceof TextView && label.equals(((TextView) v).getText().toString()
                    .split("\\n", 2)[0].replaceFirst("^✓\\s*", ""))) return v;
        }
        return null;
    }

    private void press(String label, boolean card) {
        await(() -> find(label, card) != null && find(label, card).requestFocus(), "Cannot focus " + label);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
        waitForIdleSync();
    }

    private void remoteButton() {
        runOnMainSync(() -> {
            long down = SystemClock.uptimeMillis();
            home.dispatchKeyEvent(new KeyEvent(down, down, KeyEvent.ACTION_DOWN, BUTTON, 0));
            home.dispatchKeyEvent(new KeyEvent(down, down + 5, KeyEvent.ACTION_UP, BUTTON, 0));
        });
        waitForIdleSync();
    }

    private void configure(String label) {
        runOnMainSync(() -> ((VelaHub.Owner) home).tools(VelaHub.WIDGETS));
        press("Quick access", false);
        press("Quick access action", false);
        press(label, false);
        runOnMainSync(() -> hub().close());
        runOnMainSync(() -> ((VelaHub.Owner) home).tools(VelaHub.REMOTE));
        press("Add a button", false);
        remoteButton();
        press("Short press", false);
        press(label, false);
        runOnMainSync(() -> hub().close());
        waitForIdleSync();
    }

    private void assertStored(String id) {
        VelaWidgets.State state = VelaWidgets.read(context);
        check(state.has("shortcut") && id.equals(state.shortcut), "Lost widget selection: " + id);
        VelaRemote.Binding binding = VelaRemote.find(VelaRemote.read(context), BUTTON, 0, 0);
        check(binding != null && id.equals(binding.action), "Lost remote assignment: " + id);
    }

    private void exercise(String label, String action, boolean blocked) {
        for (boolean card : new boolean[]{true, false}) {
            launches.clear();
            if (card) press(label, true); else remoteButton();
            if (blocked) {
                await(() -> hub() != null && hub().page() == 4, "Protected settings did not open for " + label);
                check(launches.isEmpty(), "Restricted shortcut opened system Settings");
                runOnMainSync(() -> hub().close());
                waitForIdleSync();
            } else {
                check(launches.size() == 1, "Expected one launch for " + label + ", got " + launches);
                Intent intent = launches.get(0);
                check(action.equals(intent.getAction()), "Wrong destination: " + intent);
                List<ResolveInfo> handlers = context.getPackageManager().queryIntentActivities(new Intent(action),
                        PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
                boolean systemHandler = false;
                for (ResolveInfo handler : handlers) {
                    if (new ComponentName(handler.activityInfo.packageName, handler.activityInfo.name).equals(intent.getComponent()))
                        systemHandler = true;
                }
                check(systemHandler, "Expected an installed system handler for " + action + ", got " + intent);
            }
        }
    }

    private void restore(JSONObject backup) throws Exception {
        VelaWorkspace.apply(context, VelaWorkspace.read(new ByteArrayInputStream(VelaWorkspace.serialized(backup))), false);
    }

    @Override public void onStart() {
        context = getTargetContext();
        Ui.init(context);
        Bundle result = new Bundle();
        String previous = VelaWorkspace.active(context), language = L10n.choice();
        SharedPreferences mode = VelaEdition.prefs(context), setup = context.getSharedPreferences("personalization", 0);
        String oldMode = mode.getString("mode", null);
        Map<String, ?> oldSetup = setup.getAll();
        List<String> profiles = new ArrayList<>();
        String[] ids = {"bluetooth", "wifi"}, labels = {"Bluetooth accessories", "Wi-Fi settings"};
        String[] actions = {Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_WIFI_SETTINGS};
        JSONObject[] backups = new JSONObject[2];
        boolean ownPin = false;
        try {
            check(TestEmulator.running(this), "Owned emulator required");
            check(!VelaSessions.configured(context), "Fixture needs an emulator without an existing Vela PIN");
            mode.edit().putString("mode", args.getString("fixture").equals("unified-lite") ? "lite" : "full").commit();
            setup.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            L10n.choose(context, "en");
            RefinementHttp.install(url -> null);
            addMonitor(monitor);
            for (int i = 0; i < ids.length; i++) {
                phase = "configure and launch " + labels[i];
                String profile = VelaWorkspace.create(context, "Connection test " + ids[i]);
                profiles.add(profile);
                VelaWorkspace.select(context, profile);
                check(!VelaWidgets.read(context).has("shortcut") && VelaRemote.read(context).isEmpty(), "Settings leaked between profiles");
                openHome();
                configure(labels[i]);
                assertStored(ids[i]);
                exercise(labels[i], actions[i], false);
                finishHome();
                phase = "backup and restore " + labels[i];
                backups[i] = VelaWorkspace.snapshot(context);
                VelaWidgets.prefs(context).edit().clear().commit();
                VelaRemote.prefs(context).edit().clear().commit();
                restore(backups[i]);
                assertStored(ids[i]);
            }
            phase = "locked profile";
            VelaWorkspace.select(context, profiles.get(0));
            assertStored(ids[0]);
            VelaSessions.setPin(context, "7542");
            ownPin = true;
            VelaSessions.lock();
            openHome();
            exercise(labels[0], actions[0], true);
            finishHome();
            phase = "guest profile";
            check(VelaSessions.unlock(context, "7542"), "Could not enter guest");
            VelaSessions.enterGuest(context);
            profiles.add(VelaWorkspace.active(context));
            restore(backups[1]);
            assertStored(ids[1]);
            check(VelaSessions.guest(context), "Guest session is not active");
            openHome();
            exercise(labels[1], actions[1], true);
            result.putString("result", "PASS " + args.getString("fixture") + " Bluetooth and Wi-Fi via widget and learned remote key, "
                    + "profile isolation, backup restore, locked and guest Settings protection");
        } catch (Throwable failure) {
            result.putString("error", phase + "\n" + android.util.Log.getStackTraceString(failure));
        } finally {
            try {
                removeMonitor(monitor);
                finishHome();
                if (ownPin) VelaSessions.removePin(context);
                VelaWorkspace.select(context, previous);
                for (String id : profiles) VelaWorkspace.delete(context, id);
                mode.edit().putString("mode", oldMode).commit();
                SharedPreferences.Editor edit = setup.edit();
                for (String key : new String[]{"initialized", "complete"}) {
                    if (oldSetup.containsKey(key)) edit.putBoolean(key, (Boolean) oldSetup.get(key));
                    else edit.remove(key);
                }
                edit.commit();
                L10n.choose(context, language);
            } catch (Exception failure) { result.putString("cleanup", failure.toString()); }
        }
        finish(result.containsKey("error") || result.containsKey("cleanup") ? 1 : -1, result);
    }
}
