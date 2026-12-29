package tv.vela.launcher;

import java.util.*;
import tv.vela.launcher.LiveTvData.Programme;
import tv.vela.launcher.ProgrammeSchedule.Slot;

/** Local JVM regression for guide windows and partial provider updates. */
public final class ProgrammeScheduleTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    private static void verify(List<Programme> programmes) {
        List<Slot> slots = ProgrammeSchedule.slots(programmes, 100, 200);
        check(!slots.isEmpty(), "Missing empty-guide placeholder");
        int i = 0;
        for (long time = 100; time < 200; time++) {
            while (slots.get(i).end <= time) i++;
            Slot slot = slots.get(i);
            check(slot.start <= time && slot.programme == ProgrammeSchedule.current(programmes, time),
                    "Wrong broadcast or gap at " + time);
        }
    }
    private static void partialUpdate() {
        List<LiveTvData.Channel> channels = new ArrayList<>();
        Map<String,List<Programme>> initial = new HashMap<>(), update = new HashMap<>();
        List<List<Slot>> rows = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String id = "channel-" + i;
            channels.add(new LiveTvData.Channel(id, id, "", "", Collections.emptyList()));
            List<Programme> records = Arrays.asList(new Programme(80, 120, "Morning"),
                    new Programme(130, 170, "Match"), new Programme(170, 230, "News"));
            initial.put(id, records);
            update.put(id, new ArrayList<>(records));
        }
        ProgrammeSchedule.updateRows(rows, channels, Collections.emptyMap(), initial, 100, 200);
        List<List<Slot>> before = new ArrayList<>(rows);
        check(rows.get(0).get(0).start == 80 && rows.get(0).get(3).end == 230,
                "Navigating across the window must preserve real programme boundaries");
        Programme corrected = new Programme(130, 170, "Match", "Updated description");
        update.get("channel-2").set(1, corrected);
        update.remove("channel-4");
        ProgrammeSchedule.updateRows(rows, channels, initial, update, 100, 200);
        for (int i = 0; i < 6; i++) {
            if (i == 2) check(rows.get(i).get(2).programme == corrected, "Stale programme detail");
            else if (i == 4) check(rows.get(i).size() == 1 && rows.get(i).get(0).programme == null,
                    "Removed listing still visible");
            else check(rows.get(i) == before.get(i), "Unchanged row was rebuilt");
        }
    }
    public static void main(String[] args) {
        partialUpdate();
        Random random = new Random(281);
        for (int i = 0; i < 1000; i++) {
            List<Programme> list = new ArrayList<>();
            int next = 80 + random.nextInt(50), count = random.nextInt(33);
            for (int j = 0; j < count && next < 200; j++) {
                int end = next + 1 + random.nextInt(30);
                if (end > 100) list.add(new Programme(next, end, "Show " + j));
                next = end + random.nextInt(4);
            }
            verify(list);
            list.add(new Programme(130, 170, "Long overlap"));
            list.add(new Programme(130, 150, "Short overlap"));
            Collections.shuffle(list, random);
            verify(list);
        }
        System.out.println("PASS 2000 ordered and overlapping windows, partial guide updates and gaps");
    }
}
