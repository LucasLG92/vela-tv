package tv.vela.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Resolve a channel's overlapping listings into the intervals shown in the TV guide. */
final class ProgrammeSchedule {
    private ProgrammeSchedule() {}

    static LiveTvData.Programme current(List<LiveTvData.Programme> programmes, long time) {
        LiveTvData.Programme current = null;
        for (LiveTvData.Programme item : programmes) {
            if (item.current(time) && (current == null || item.start > current.start
                    || (item.start == current.start && item.end < current.end))) current = item;
        }
        return current;
    }

    static final class Slot {
        final long start;
        long end;
        final LiveTvData.Programme programme;

        Slot(long start, long end, LiveTvData.Programme programme) {
            this.start = start;
            this.end = end;
            this.programme = programme;
        }
    }

    static List<Slot> slots(List<LiveTvData.Programme> programmes, long start, long end) {
        long[] boundaries = new long[2 + 2 * programmes.size()];
        boundaries[0] = start;
        boundaries[1] = end;
        int count = 2;
        for (LiveTvData.Programme p : programmes) {
            if (p.end > start && p.start < end && p.end > p.start) {
                boundaries[count++] = p.start;
                boundaries[count++] = p.end;
            }
        }
        Arrays.sort(boundaries, 0, count);
        List<Slot> slots = new ArrayList<>();
        Slot last = null;
        for (int i = 1; i < count; i++) {
            long from = boundaries[i - 1], to = boundaries[i];
            if (from == to) continue;
            LiveTvData.Programme item = current(programmes, from);
            if (last != null && last.programme == item) {
                last.end = to;
            } else {
                last = new Slot(from, to, item);
                slots.add(last);
            }
        }
        return slots;
    }
}
