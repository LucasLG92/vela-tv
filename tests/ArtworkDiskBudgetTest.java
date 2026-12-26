package tv.vela.launcher;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;

/** Host-side checks with no real paths, disk writes or timing assumptions. */
public final class ArtworkDiskBudgetTest {
    private static int reads;
    private static final class Sample extends File {
        final long time, bytes;
        boolean removed;
        Sample(long time, long bytes) {
            super("fixture");
            this.time = time;
            this.bytes = bytes;
        }
        @Override public long lastModified() { reads++; return time; }
        @Override public long length() { reads++; return bytes; }
        @Override public boolean delete() { removed = true; return true; }
    }

    private static void reference(Sample[] files, int count, long budget) {
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        long sum = 0;
        for (int i = 0; i < files.length; i++) {
            sum += files[i].length();
            if (i >= count || sum > budget) files[i].delete();
        }
    }

    public static void main(String[] args) {
        Random random = new Random(41);
        for (int run = 0; run < 500; run++) {
            int length = run == 0 ? 65 : random.nextInt(130);
            int count = run % 2 == 0 ? 64 : 48;
            long budget = run == 0 ? 4194304 : random.nextInt(24000000);
            Sample[] items = new Sample[length];
            for (int i = 0; i < length; i++)
                items[i] = new Sample(random.nextInt(50), run == 0 ? 8192 : random.nextInt(524288));
            reads = 0;
            reference(items.clone(), count, budget);
            int original = reads;
            boolean[] expected = new boolean[length];
            for (int i = 0; i < length; i++) {
                expected[i] = items[i].removed;
                items[i].removed = false;
            }
            reads = 0;
            ArtworkDiskBudget.trim(items, count, budget);
            for (int i = 0; i < length; i++)
                if (expected[i] != items[i].removed) throw new AssertionError("Wrong eviction at " + run);
            if (run == 0) {
                if (reads > 2 * length + 1) throw new AssertionError("Too many file queries");
                System.out.println("65 logo files, metadata calls " + original + " -> " + reads);
            }
        }
        System.out.println("PASS 500 cache count, age, equal timestamp and byte limit cases");
    }
}
