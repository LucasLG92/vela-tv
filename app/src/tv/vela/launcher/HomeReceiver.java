package tv.vela.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receive alongside the reminder receiver. ModeJob still runs in its isolated process. */
public class HomeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if(!VelaEdition.mode(context).equals("full"))return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            // Android can replay BOOT_COMPLETED after a force-stop. A fresh
            // installation has no launcher takeover or recovery state to check.
            if (HomeMode.hasSavedState(context)) HomeMode.bootCheck(context);
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            // VelaReminderReceiver cleans up both editions on this broadcast.
            if (HomeMode.hasSavedState(context)) HomeMode.verify(context);
        }
    }
}
