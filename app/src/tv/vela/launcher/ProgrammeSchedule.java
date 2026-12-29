package tv.vela.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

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

    /** The caller clears the rows on a new channel page or time window. Programme
     * objects are immutable, so a new title, artwork or time always invalidates its row. */
    static void updateRows(List<List<Slot>> rows, List<LiveTvData.Channel> channels,
            Map<String,List<LiveTvData.Programme>> previous, Map<String,List<LiveTvData.Programme>> incoming,
            long start, long end) {
        for (int i = 0; i < channels.size(); i++) {
            String id = channels.get(i).id;
            List<LiveTvData.Programme> next = incoming.getOrDefault(id, Collections.emptyList());
            if (i == rows.size()) {
                rows.add(slots(next, start, end));
            } else if (!next.equals(previous.getOrDefault(id, Collections.emptyList()))) {
                rows.set(i, slots(next, start, end));
            }
        }
    }

    static List<Slot> slots(List<LiveTvData.Programme> programmes, long start, long end) {
        // Indexed XMLTV and tuner rows normally arrive in broadcast order.
        // Count gaps first, keeping the real edges of shows spanning the window.
        long at = start;
        int count = 0;
        for (int i = 0; i < programmes.size(); i++) {
            LiveTvData.Programme p = programmes.get(i);
            if (p.end <= start || p.start >= end || p.end <= p.start || (i > 0 && p.start < at))
                return resolveOverlaps(programmes, start, end);
            count += p.start > at ? 2 : 1;
            at = p.end;
        }
        List<Slot> result = new ArrayList<>(count + (at < end ? 1 : 0));
        at = start;
        for (int i = 0; i < programmes.size(); i++) {
            LiveTvData.Programme p = programmes.get(i);
            if (p.start > at) result.add(new Slot(at, p.start, null));
            result.add(new Slot(p.start, p.end, p));
            at = p.end;
        }
        if (at < end) result.add(new Slot(at, end, null));
        return result;
    }

    private static List<Slot> resolveOverlaps(List<LiveTvData.Programme> programmes, long start, long end) {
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
