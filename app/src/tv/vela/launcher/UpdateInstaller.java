package tv.vela.launcher;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

/** Shares only the verified APK with Android's installer until it returns. */
final class UpdateInstaller {
    static final int REQUEST = 902;
    private static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;

    private static Uri uri(String authority) {
        return Uri.parse("content://" + authority + "/update.apk");
    }

    static Intent intent(String authority) {
        Uri apk = uri(authority);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(apk, "application/vnd.android.package-archive")
                .addFlags(READ)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true);
        intent.setClipData(ClipData.newRawUri("Vela update", apk));
        return intent;
    }

    static void launch(Activity owner, Intent intent) {
        ActivityInfo installer = intent.resolveActivityInfo(owner.getPackageManager(),
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
        // Some TV installers finish their entry activity before the next one reads the APK.
        // Give the resolved system package read access across that transition.
        boolean direct = installer != null && !"android".equals(installer.packageName)
                && (installer.applicationInfo.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        if (direct) {
            intent.setComponent(new ComponentName(installer.packageName, installer.name));
            owner.grantUriPermission(installer.packageName, intent.getData(), READ);
        }
        try {
            owner.startActivityForResult(intent, REQUEST);
        } catch (RuntimeException failure) {
            if (direct) owner.revokeUriPermission(installer.packageName, intent.getData(), READ);
            throw failure;
        }
    }

    static void release(Context context, String authority) {
        context.revokeUriPermission(uri(authority), READ);
    }
}
