package tv.vela.fixture.pin;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import java.util.Collections;

/** Offline explorer with distinct landing and deep-linked folder screens. */
public final class Explorer extends Activity {
    private static final String OPEN = "tv.vela.fixture.pin.OPEN";
    public static final class Accepted extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            context.getSharedPreferences("accepted", MODE_PRIVATE).edit()
                    .putBoolean(intent.getStringExtra("folder"), true).commit();
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Intent request = getIntent();
        ShortcutManager manager = getSystemService(ShortcutManager.class);
        String folder = request.getStringExtra("folder");
        String operation = request.getStringExtra("operation");
        if (OPEN.equals(request.getAction())) {
            message("Opened " + request.getDataString() + " with ticket " + request.getStringExtra("ticket"));
        } else if (operation == null) {
            message("Explorer root");
        } else if ("inspect".equals(operation)) {
            boolean pinned = false;
            for (ShortcutInfo item : manager.getPinnedShortcuts()) {
                if (item.getId().equals(folder)) pinned = true;
            }
            boolean accepted = getSharedPreferences("accepted", MODE_PRIVATE).getBoolean(folder, false);
            message("Pinned=" + pinned + " callback=" + accepted);
        } else {
            Button button = new Button(this);
            button.setText("Publish folder");
            setContentView(button);
            button.setOnClickListener(v -> {
                Intent open = new Intent(this, Explorer.class).setAction(OPEN)
                        .setData(Uri.parse("smb://files.invalid/share/" + folder))
                        .putExtra("ticket", "ticket-" + folder);
                ShortcutInfo info = new ShortcutInfo.Builder(this, folder)
                        .setShortLabel("Shelf " + folder + ("rename".equals(operation) ? " renamed" : ""))
                        .setIntent(open).build();
                if ("rename".equals(operation)) {
                    message("Updated=" + manager.updateShortcuts(Collections.singletonList(info)));
                } else if (manager.isRequestPinShortcutSupported()) {
                    Intent callback = new Intent(this, Accepted.class).putExtra("folder", folder);
                    PendingIntent result = PendingIntent.getBroadcast(this, folder.hashCode(), callback,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    boolean sent = manager.requestPinShortcut(info, result.getIntentSender());
                    message("Requested=" + sent);
                } else {
                    message("Default launcher does not accept pin requests");
                }
            });
        }
    }

    private void message(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        setContentView(text);
    }
}
