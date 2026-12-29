package tv.vela.launcher;

import android.os.CancellationSignal;
import java.io.*;
import java.util.*;

/** Resolves omitted stops after the last start has been seen, even in an unordered feed. */
final class XmlTvIntervals implements Closeable {
    interface Sink {
        void add(String channel, long start, long end, String title, String description,
                 String image, String category, String eventId) throws Exception;
    }

    private static final class Station {
        final String channel;
        final int index;
        // Offsets from the first slot preserve seconds even for dates past 2038.
        // Only stations spanning more than 68 years may need full timestamps.
        long origin;
        int[] offsets = new int[4];
        long[] wide;
        int count;
        boolean sorted = true;

        Station(String channel, int index) { this.channel = channel; this.index = index; }

        long at(int i) {
            return wide == null ? origin + offsets[i] : wide[i];
        }

        void record(long start) {
            if (count == 0) origin = start;
            else {
                long previous = at(count - 1);
                // Multiple titles at the same time share the next boundary.
                if (start == previous) return;
                if (start < previous) sorted = false;
            }
            long delta = start - origin;
            if (wide == null && (int) delta == delta) {
                if (count == offsets.length) offsets = Arrays.copyOf(offsets, count * 2);
                offsets[count++] = (int) delta;
            } else {
                if (wide == null) {
                    wide = new long[Math.max(offsets.length, count * 2)];
                    for (int i = 0; i < count; i++) wide[i] = origin + offsets[i];
                    offsets = null;
                }
                if (count == wide.length) wide = Arrays.copyOf(wide, count * 2);
                wide[count++] = start;
            }
        }

        long next(long start) {
            if (!sorted) {
                if (wide == null) Arrays.sort(offsets, 0, count);
                else Arrays.sort(wide, 0, count);
                sorted = true;
            }
            int low = 0, high = count;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (at(middle) <= start) low = middle + 1;
                else high = middle;
            }
            return low == count ? 0 : at(low);
        }
    }

    private final Map<String, Station> stations = new HashMap<>();
    private final List<Station> byIndex = new ArrayList<>();
    private final File folder;
    private final int byteLimit;
    private final CancellationSignal signal;
    private File file;
    private DataOutputStream pending;
    private DataInputStream input;
    private int records;

    XmlTvIntervals(File folder, int byteLimit, CancellationSignal signal) {
        this.folder = folder;
        this.byteLimit = byteLimit;
        this.signal = signal;
    }

    // A start beyond the requested window can still supply the end of its last airing.
    void record(String channel, long start) {
        Station station = stations.get(channel);
        if (station == null) {
            station = new Station(channel, byIndex.size());
            byIndex.add(station);
            stations.put(channel, station);
        }
        station.record(start);
    }

    // Spill only titles with missing stops. Ordinary guides need no temporary file.
    void defer(String channel, long start, String title, String description, String image,
               String category, String eventId) throws IOException {
        if (pending == null) {
            file = File.createTempFile("xmltv-intervals-", ".part", folder);
            pending = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)));
            input = new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
            // Both descriptors stay usable on Android, including if the app is killed mid-import.
            file.delete();
        }
        pending.writeInt(stations.get(channel).index);
        pending.writeLong(start);
        pending.writeUTF(title);
        pending.writeUTF(description);
        pending.writeUTF(image);
        pending.writeUTF(category);
        pending.writeUTF(eventId);
        if (pending.size() > byteLimit) throw new IOException("XMLTV pending programme limit");
        records++;
    }

    void resolve(Sink sink) throws Exception {
        if (pending == null) return;
        pending.flush();
        for (int i = 0; i < records; i++) {
            if (Thread.currentThread().isInterrupted() || signal != null && signal.isCanceled())
                throw new InterruptedIOException("Cancelled XMLTV import");
            Station station = byIndex.get(input.readInt());
            long start = input.readLong(), end = station.next(start);
            String title = input.readUTF(), description = input.readUTF(), image = input.readUTF();
            String category = input.readUTF(), eventId = input.readUTF();
            if (end > start) sink.add(station.channel, start, end, title, description, image, category, eventId);
        }
    }

    @Override public void close() throws IOException {
        try { if (pending != null) pending.close(); }
        finally {
            try { if (input != null) input.close(); }
            finally { if (file != null && file.exists()) file.delete(); }
        }
    }
}
