package tv.vela.launcher;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.media.tv.TvView;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Handler;
import android.os.Looper;
import android.os.Messenger;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Exercises the release APK with a two-session software TIF service, including its Binder volume calls. */
public final class AntennaMultiviewTest extends Instrumentation {
    private Activity activity;
    private LiveTvPlayer full;
    private LiteAntennaPlayer lite;
    private String phase;
    private List<LiveTvData.Channel> catalog;
    private String captureToken;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        captureToken = args.getString("capture", "");
        start();
    }
    private static void check(boolean value, String detail) { if (!value) throw new AssertionError(detail); }
    private static Object field(Object host, String name) throws ReflectiveOperationException {
        Field member = host.getClass().getDeclaredField(name);
        member.setAccessible(true);
        return member.get(host);
    }
    private <T> T ui(Callable<T> action) throws Exception {
        FutureTask<T> call = new FutureTask<>(action);
        runOnMainSync(call);
        return call.get();
    }
    private void await(Callable<Boolean> action) throws Exception {
        long limit = SystemClock.uptimeMillis() + 12000;
        do { if (ui(action)) return; SystemClock.sleep(50); } while (SystemClock.uptimeMillis() < limit);
        throw new AssertionError("Timeout: " + phase);
    }
    private static LiveTvData.Channel channel(long id, String input, boolean radio, boolean locked) {
        String name = id == 101 ? "Antenna Alpha" : "Antenna Bravo";
        return new LiveTvData.Channel(id, input, Long.toString(id), name, radio, true, locked);
    }
    private static LiveTvData.Channel fullChannel(long id, String input) {
        return new LiveTvData.Channel("ant-" + id, id == 101 ? "Antenna Alpha" : "Antenna Bravo", "Antenna", "",
                Collections.emptyList(), "", "", input, Long.toString(id), Long.toString(id));
    }
    private View player() { return full == null ? lite : full; }
    private VelaMultiview mosaic() throws Exception { return (VelaMultiview) field(player(), "multiview"); }
    @SuppressWarnings("unchecked")
    private List<View> tiles() throws Exception { return (List<View>) field(mosaic(), "tiles"); }
    private VelaMultiview.Source stream(int i) throws Exception { return (VelaMultiview.Source) field(tiles().get(i), "stream"); }
    private TvView television(int i) throws Exception { return (TvView) stream(i).getChildAt(0); }
    private void key(int code) throws Exception {
        ui(() -> {
            for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                KeyEvent event = new KeyEvent(action, code);
                if (full != null) full.key(event); else lite.remote(event);
            }
            return null;
        });
        waitForIdleSync();
    }
    private void command(TvView view, String name) throws Exception {
        ui(() -> { view.sendAppPrivateCommand("tv.vela.fixture." + name, new Bundle()); return null; });
    }
    private Bundle stats(TvView view) throws Exception {
        ArrayBlockingQueue<Bundle> replies = new ArrayBlockingQueue<>(1);
        Bundle args = new Bundle();
        args.putParcelable("reply", new Messenger(new Handler(Looper.getMainLooper(), message -> {
            replies.offer(message.getData());
            return true;
        })));
        ui(() -> { view.sendAppPrivateCommand("tv.vela.fixture.stats", args); return null; });
        Bundle reply = replies.poll(3, TimeUnit.SECONDS);
        check(reply != null, "Missing tuner stats");
        return reply;
    }
    private void capture(String name) throws Exception {
        if (captureToken.isEmpty()) return;
        check(captureToken.matches("[a-f0-9]{32}"), "Invalid capture token");
        Bundle status = new Bundle();
        status.putString("capture", name);
        sendStatus(2, status);
        String marker = "/data/local/tmp/vela-tif-" + captureToken + "-" + name;
        long end = SystemClock.uptimeMillis() + 8000;
        while (SystemClock.uptimeMillis() < end) {
            try (ParcelFileDescriptor.AutoCloseInputStream input = new ParcelFileDescriptor.AutoCloseInputStream(
                    getUiAutomation().executeShellCommand("cat " + marker))) {
                if (input.read() == '1') return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Emulator console did not acknowledge capture");
    }
    private void openMenuAndPick() throws Exception {
        key(KeyEvent.KEYCODE_MENU);
        for (int i = 0; i < 3; i++) key(KeyEvent.KEYCODE_DPAD_RIGHT);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        ui(() -> {
            String label = L10n.text("Multiview");
            ArrayList<View> found = new ArrayList<>();
            player().findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
            for (View view : found) {
                if (view instanceof TextView && view.isShown() && view.isClickable()
                        && ((TextView) view).getText().toString().split("\n", 2)[0].equals(label)) {
                    view.performClick(); return null;
                }
            }
            throw new AssertionError("Missing multiview action");
        });
        await(() -> (Boolean) field(player(), "pickingMultiview"));
        if (full != null) {
            ListView list = ui(() -> (ListView) field(full, "quickList"));
            await(() -> list.isShown() && list.getCount() == 2);
            ui(() -> { list.performItemClick(list.getChildAt(0), 0, 0); return null; });
            check(ui(() -> mosaic() == null), "Duplicate accepted");
            ui(() -> { list.performItemClick(list.getChildAt(1), 1, 1); return null; });
        } else {
            View picker = ui(() -> (View) field(lite, "picker"));
            await(() -> picker.isShown() && picker.findViewWithTag(catalog.get(1).id) != null);
            check(ui(() -> picker.findViewWithTag(catalog.get(0).id) == null), "Lite offered a duplicate");
            ui(() -> { picker.findViewWithTag(catalog.get(1).id).performClick(); return null; });
        }
    }
    private void exercise(boolean fullMode) throws Exception {
        String edition = fullMode ? "Full" : "Lite";
        phase = edition + " single channel";
        if (fullMode) {
            String input = catalog.get(0).inputId;
            catalog = Arrays.asList(fullChannel(101, input), fullChannel(102, input));
            check(VelaMultiviewAntenna.capacity(activity, catalog.get(0)) == 2, "Full catalogue lost the TV provider ID");
        }
        ui(() -> {
            if (fullMode) {
                full = new LiveTvPlayer(activity, new LiveTvPlayer.Actions() {
                    public void back() {}
                    public void zap(int direction) {}
                    public void channels(int page) { full.channels(catalog, Collections.emptyMap(), "Antenna", 0, 2); }
                    public void choose(LiveTvData.Channel channel) { full.select(channel); }
                });
                activity.setContentView(full);
                full.channels(catalog, Collections.emptyMap(), "Antenna", 0, 2);
                full.select(catalog.get(0)); full.resume();
            } else {
                lite = new LiteAntennaPlayer(activity, new LiteAntennaData(activity), catalog.get(0), catalog, new LiteAntennaPlayer.Host() {
                    public void exit() {}
                    public void nativeTv(LiveTvData.Channel channel) {}
                });
                activity.setContentView(lite);
            }
            return null;
        });
        await(() -> fullMode ? full.rendered : (Boolean) field(lite, "ready"));
        phase = edition + " playback menu and native picker";
        openMenuAndPick();
        phase = edition + " two independent sessions";
        await(() -> mosaic() != null && mosaic().full() && stream(0) != null && stream(0).ready() && stream(1) != null && stream(1).ready());
        TvView alpha = ui(() -> television(0)), bravo = ui(() -> television(1));
        Bundle a = stats(alpha), b = stats(bravo);
        check(a.getInt("active") == 2 && b.getInt("active") == 2, "Expected two active sessions");
        check("101".equals(a.getString("channel")) && "102".equals(b.getString("channel")), "Wrong provider URI");
        check(a.getFloat("initial") == 0f && b.getFloat("initial") == 0f, "Initial tune was audible");
        check(a.getFloat("volume") == 1f && b.getFloat("volume") == 0f, "Wrong initial audio focus");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(stats(alpha).getFloat("volume") == 0f && stats(bravo).getFloat("volume") == 1f, "Volume did not follow D-pad");
        capture(edition);
        phase = edition + " temporary primary buffering";
        command(alpha, "recover");
        await(() -> !stream(0).ready());
        await(() -> stream(0).ready());
        phase = edition + " blocked secondary";
        command(bravo, "block");
        await(() -> (Boolean) field(tiles().get(1), "failed") && stream(0).ready());
        check(stats(alpha).getInt("active") == 1, "Blocked session was not released");
        phase = edition + " sustained primary loss";
        long start = SystemClock.uptimeMillis();
        command(alpha, "stall");
        await(() -> mosaic() == null && (fullMode ? full.rendered : (Boolean) field(lite, "ready")));
        check(SystemClock.uptimeMillis() - start < 3600, "Tuning updates extended the loss deadline");
        TvView restored = ui(() -> fullMode ? full.tuner : (TvView) field(lite, "television"));
        Bundle single = stats(restored);
        check("101".equals(single.getString("channel")) && single.getInt("active") == 1 && single.getFloat("volume") == 1f,
                "Did not restore one audible primary channel");
        ui(() -> { if (fullMode) { full.pause(); full = null; } else { lite.close(); lite = null; } return null; });
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        Context context = getTargetContext();
        String previous = null, profile = null;
        try {
            check(TestEmulator.running(this), "Owned emulator required");
            previous = VelaWorkspace.active(context);
            profile = VelaWorkspace.create(context, "TIF test");
            VelaWorkspace.select(context, profile);
            phase = "TIF metadata";
            TvInputManager manager = (TvInputManager) context.getSystemService(Context.TV_INPUT_SERVICE);
            String dual = null, single = null;
            for (TvInputInfo input : manager.getTvInputList()) {
                if (input.getServiceInfo().packageName.equals("tv.vela.fixture.antenna")) {
                    if (input.getServiceInfo().name.endsWith("$Single")) single = input.getId(); else dual = input.getId();
                }
            }
            check(dual != null && single != null, "Fixture services missing");
            LiveTvData.Channel alpha = channel(101, dual, false, false), bravo = channel(102, dual, false, false);
            LiveTvData.Channel other = channel(103, single, false, false);
            check(VelaMultiviewAntenna.capacity(context, alpha) == 2 && VelaMultiviewAntenna.capacity(context, other) == 1, "Tuner count");
            check(!VelaMultiviewAntenna.compatible(alpha, other) && !VelaMultiviewAntenna.compatible(alpha, channel(103, dual, true, false))
                    && !VelaMultiviewAntenna.compatible(alpha, channel(103, dual, false, true)), "Incompatible channels");
            catalog = Arrays.asList(alpha, bravo);
            activity = startActivitySync(new Intent(context, SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            exercise(false); exercise(true);
            result.putString("result", "PASS Full and Lite menus, pickers, TIF metadata, two session surfaces, actual per-session volume, blocked secondary, temporary and sustained primary loss, single-channel recovery");
        } catch (Throwable failure) { result.putString("error", phase + "\n" + android.util.Log.getStackTraceString(failure)); }
        finally {
            runOnMainSync(() -> { if (full != null) full.pause(); if (lite != null) lite.close(); if (activity != null) activity.finish(); });
            try { if (profile != null) { VelaWorkspace.select(context, previous); VelaWorkspace.delete(context, profile); } }
            catch (Exception failure) { result.putString("cleanup", failure.toString()); }
        }
        finish(result.containsKey("error") || result.containsKey("cleanup") ? 1 : -1, result);
    }
}
