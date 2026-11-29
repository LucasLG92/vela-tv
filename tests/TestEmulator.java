package tv.vela.launcher;

import android.app.Instrumentation;
import android.os.ParcelFileDescriptor;
import java.io.IOException;
import java.io.InputStream;

/** Checks the running device before a fixture changes launcher settings. */
final class TestEmulator {
    static boolean running(Instrumentation test) throws IOException {
        ParcelFileDescriptor result=test.getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");
        try(InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(result)){
            return input.read()=='1';
        }
    }
}
