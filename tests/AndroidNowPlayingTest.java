package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Exercises both sides of Android's media-session transport on an explicitly selected emulator. */
public final class AndroidNowPlayingTest extends Instrumentation {
    private static final String FIRST = NowPlayingFixture.FIRST, SECOND = NowPlayingFixture.SECOND;
    private final ServiceConnection connection = new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder binder) { connected = true; }
        public void onServiceDisconnected(ComponentName name) { connected = false; }
    };
    private volatile boolean connected;
    private boolean bound;
    private Bundle args;
    private Context context;
    private ComponentName listener;
    private Activity home;
    private String phase = "setup";

    @Override public void onCreate(Bundle args) { super.onCreate(args); this.args = args; start(); }

    private void await(BooleanSupplier condition, String reason) {
        long end = SystemClock.uptimeMillis() + 10000;
        do {
            if (condition.getAsBoolean()) return;
            SystemClock.sleep(80);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(reason);
    }

    private String shell(String command) throws Exception {
        try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(command))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            for (int n; (n = input.read(buffer)) != -1;) bytes.write(buffer, 0, n);
            return bytes.toString("UTF-8");
        }
    }

    private View card() {
        ArrayList<View> matches = new ArrayList<>();
        String label = VelaWidgets.label("playing");
        home.getWindow().getDecorView().findViewsWithText(matches, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : matches) if (view.isShown() && view.isFocusable()
                && String.valueOf(view.getContentDescription()).startsWith(label)) return view;
        return null;
    }

    private String cardText() {
        String[] result = {""};
        runOnMainSync(() -> {
            View view = card();
            if (view != null) result[0] = String.valueOf(view.getContentDescription());
        });
        return result[0];
    }

    private void openCard() {
        await(() -> !cardText().isEmpty(), "Missing focusable Now playing widget");
        runOnMainSync(() -> {
            if (!card().requestFocus()) throw new AssertionError("Widget could not gain focus");
        });
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
        waitForIdleSync();
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo root, String text, boolean exact) {
        if (root == null) return null;
        String label = String.valueOf(root.getText());
        if (root.isVisibleToUser() && (exact ? text.equalsIgnoreCase(label) : label.contains(text))) return root;
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo result = find(root.getChild(i), text, exact);
            if (result != null) return result;
        }
        return null;
    }

    private AccessibilityNodeInfo waitNode(String text, boolean exact) {
        AccessibilityNodeInfo[] node = new AccessibilityNodeInfo[1];
        await(() -> {
            node[0] = find(getUiAutomation().getRootInActiveWindow(), text, exact);
            return node[0] != null;
        }, "Missing dialog control: " + text);
        return node[0];
    }

    private void activate(String text, boolean exact) {
        AccessibilityNodeInfo target = waitNode(text, exact);
        while (target != null && !target.isFocusable()) target = target.getParent();
        if (target == null || (!target.isFocused() && !target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)))
            throw new AssertionError("Cannot focus " + text);
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
        waitForIdleSync();
    }

    private int state(String title) {
        for (MediaController controller : context.getSystemService(MediaSessionManager.class).getActiveSessions(listener)) {
            MediaMetadata metadata = controller.getMetadata();
            if (getContext().getPackageName().equals(controller.getPackageName())
                    && metadata != null && title.equals(metadata.getString(MediaMetadata.METADATA_KEY_TITLE))) {
                PlaybackState state = controller.getPlaybackState();
                if (state != null) return state.getState();
            }
        }
        return -1;
    }

    private void launchHome() {
        home = startActivitySync(new Intent().setClassName(context, VelaEdition.home(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await(home::hasWindowFocus, "Home did not gain focus");
    }

    private void finishHome() {
        if (home != null) { runOnMainSync(home::finish); waitForIdleSync(); home = null; }
    }

    private void capturePanel(String track) throws Exception {
        waitNode(track, false);
        waitNode("Pause", true);
        getUiAutomation().waitForIdle(300, 5000);
        Bitmap frame = getUiAutomation().takeScreenshot();
        if (frame == null) throw new AssertionError("Android did not capture the panel");
        try (FileOutputStream stream = new FileOutputStream(new File(context.getExternalFilesDir(null), "now-playing-panel.png"))) {
            if (!frame.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new AssertionError("Could not encode screenshot");
        } finally { frame.recycle(); }
    }

    private void scenario() throws Exception {
        if (VelaWidgets.read(context).has("playing") || !VelaWidgets.toggle(context, "playing"))
            throw new AssertionError("Now playing must be optional and available in widget settings");
        bound = context.bindService(new Intent().setClassName(getContext().getPackageName(),
                NowPlayingFixture.class.getName()), connection, Context.BIND_AUTO_CREATE);
        await(() -> connected, "Cannot bind external test player");

        phase = "without access";
        launchHome();
        openCard();
        waitNode("Open settings", true);
        if (cardText().contains(FIRST) || cardText().contains(SECOND)) throw new AssertionError("Metadata visible before access");
        sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        finishHome();

        phase = "grant and discover";
        shell("cmd notification allow_listener " + listener.flattenToString());
        await(() -> {
            try { return state(FIRST) == PlaybackState.STATE_PLAYING && state(SECOND) == PlaybackState.STATE_PLAYING; }
            catch (SecurityException waitingForGrant) { return false; }
        }, "Listener did not discover both external playing sessions");
        launchHome();
        await(() -> cardText().contains(FIRST) || cardText().contains(SECOND), "Home omitted both track titles");
        String initial = cardText().contains(FIRST) ? FIRST : SECOND;
        String selected = initial.equals(FIRST) ? SECOND : FIRST;

        phase = "choose second session, pause and resume";
        openCard();
        activate("Choose app", true);
        AccessibilityNodeInfo row = waitNode(selected, false);
        while (row != null && !row.isClickable()) row = row.getParent();
        if (row == null || !row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw new AssertionError("Session selector did not accept " + selected);
        if ("true".equals(args.getString("capturePanel"))) capturePanel(selected);
        activate("Pause", true);
        await(() -> state(selected) == PlaybackState.STATE_PAUSED && state(initial) == PlaybackState.STATE_PLAYING,
                "Pause did not reach only the selected remote session");
        activate("Resume playback", true);
        await(() -> state(selected) == PlaybackState.STATE_PLAYING && state(initial) == PlaybackState.STATE_PLAYING,
                "Remote session did not resume");
        activate("Close", true);

        phase = "revoke and restore permission with Home visible";
        await(home::hasWindowFocus, "Home did not regain focus after closing the panel");
        shell("cmd notification disallow_listener " + listener.flattenToString());
        await(() -> {
            String text = cardText();
            return home.hasWindowFocus() && text.contains("Notification access required")
                    && !text.contains(FIRST) && !text.contains(SECOND);
        }, "Visible Home retained session metadata after Android revoked access");
        shell("cmd notification allow_listener " + listener.flattenToString());
        await(() -> {
            String text = cardText();
            return home.hasWindowFocus() && (text.contains(FIRST) || text.contains(SECOND));
        }, "Visible Home failed to rediscover playback after access was restored");

        phase = "release while Home is paused";
        String output = shell("am start -W -n " + getContext().getPackageName() + "/android.app.Activity");
        if (!output.contains("Status: ok")) throw new AssertionError(output);
        await(() -> !home.hasWindowFocus(), "External fixture did not cover Home");
        context.unbindService(connection);
        bound = false;
        await(() -> state(FIRST) == -1 && state(SECOND) == -1, "The fixture failed to release its sessions");
        shell("input keyevent BACK");
        await(home::hasWindowFocus, "Home did not resume");
        await(() -> {
            String text = cardText();
            return !text.isEmpty() && !text.contains(FIRST) && !text.contains(SECOND);
        }, "Resumed Home retained released media");
    }

    @Override public void onStart() {
        context = getTargetContext();
        listener = new ComponentName(context.getPackageName(), "tv.vela.launcher.VelaMediaAccess");
        Bundle result = new Bundle();
        if (!"unified-full".equals(args.getString("fixture")) && !"unified-lite".equals(args.getString("fixture"))) {
            result.putString("error", "Specify --fixture unified-full or unified-lite");
            finish(1, result); return;
        }
        Ui.init(context);
        String previous = VelaWorkspace.active(context), profile = null, language = L10n.choice();
        SharedPreferences edition = VelaEdition.prefs(context), setup = context.getSharedPreferences("personalization", 0);
        String mode = edition.getString("mode", null);
        Map<String, ?> oldSetup = setup.getAll();
        try {
            if (!TestEmulator.running(this)) throw new AssertionError("Owned emulator required");
            profile = VelaWorkspace.create(context, "Now playing QA");
            VelaWorkspace.select(context, profile);
            edition.edit().putString("mode", "unified-lite".equals(args.getString("fixture")) ? "lite" : "full").commit();
            setup.edit().putBoolean("initialized", true).putBoolean("complete", true).commit();
            L10n.choose(context, "en");
            scenario();
            result.putString("result", "PASS " + VelaEdition.mode(context)
                    + " optional widget, denied access, two external session tokens, selected pause/resume, live revocation and regrant, Home lifecycle");
        } catch (Throwable failure) {
            result.putString("error", phase + "\n" + android.util.Log.getStackTraceString(failure));
        } finally {
            try {
                finishHome();
                if (bound) context.unbindService(connection);
                VelaWorkspace.select(context, previous);
                if (profile != null) VelaWorkspace.delete(context, profile);
                edition.edit().putString("mode", mode).commit();
                SharedPreferences.Editor restore = setup.edit();
                for (String key : new String[]{"initialized", "complete"}) {
                    if (oldSetup.containsKey(key)) restore.putBoolean(key, (Boolean) oldSetup.get(key));
                    else restore.remove(key);
                }
                restore.commit();
                L10n.choose(context, language);
            } catch (Throwable failure) { result.putString("cleanup", failure.toString()); }
        }
        finish(result.containsKey("error") || result.containsKey("cleanup") ? 1 : -1, result);
    }
}
