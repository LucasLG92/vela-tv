package tv.vela.launcher;

import java.io.File;
import java.util.Arrays;

/** Keep the newest prefix within both limits. Called on artwork workers only. */
final class ArtworkDiskBudget {
    private ArtworkDiskBudget() {}

    static void trim(File[] files, int maxCount, long maxBytes) {
        if (files == null || files.length == 0) return;
        long bytes = 0;
        for (File file : files) bytes += file.length();
        if (files.length <= maxCount && bytes <= maxBytes) return;

        // A new logo usually puts us exactly one over the limit. No sort or
        // per-file objects are needed to evict a single oldest entry.
        if (files.length <= maxCount + 1) {
            File oldest = files[0];
            long timestamp = oldest.lastModified();
            for (int i = 1; i < files.length; i++) {
                long time = files[i].lastModified();
                if (time <= timestamp) {
                    oldest = files[i];
                    timestamp = time;
                }
            }
            if (bytes - oldest.length() <= maxBytes) {
                oldest.delete();
                return;
            }
        }

        // A batch or a byte overrun needs a full ordering. Never stat files
        // from the comparator, where one path could be queried many times.
        Entry[] ordered = new Entry[files.length];
        for (int i = 0; i < files.length; i++) ordered[i] = new Entry(files[i]);
        Arrays.sort(ordered, (a, b) -> Long.compare(b.modified, a.modified));
        for (int i = ordered.length - 1; i >= 0 && (i >= maxCount || bytes > maxBytes); i--) {
            File file = ordered[i].file;
            bytes -= file.length();
            file.delete();
        }
    }

    private static final class Entry {
        final File file;
        final long modified;
        Entry(File file) {
            this.file = file;
            modified = file.lastModified();
        }
    }
}
