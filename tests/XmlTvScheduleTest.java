package tv.vela.launcher;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.CancellationSignal;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPOutputStream;

public final class XmlTvScheduleTest extends Instrumentation {
    private static final long MIDNIGHT = Instant.parse("2026-11-29T00:00:00Z").getEpochSecond();
    private static final LiveTvData.Channel STATION =
            new LiveTvData.Channel(17, "test", "17", "Clock TV", false, true, false);
    private static final List<LiveTvData.Channel> CHANNELS = Collections.singletonList(STATION);

    private static String programme(String title, String start, String stop, String extra) {
        return "<programme channel='clock' start='" + start + "' stop='" + stop + "'" + extra
                + "><title>" + title + "</title></programme>";
    }

    private static byte[] document(String records) {
        String xml = "<tv><channel id='clock'><display-name>Clock TV</display-name></channel>"
                + records + "</tv>";
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    private static void checkTimes(Context context, boolean lite) throws Exception {
        String records = programme("Later", "202611290300", "202611290400", "")
                + programme("Morning", "2026112906 +05:30", "202611290730 +0545", "")
                + programme("Evening", "202611282020 -03:30", "202611290530 +05", "")
                + programme("Finished", "2026112823", "202611290000", "");
        List<LiveTvData.Programme> rows;
        if (lite) {
            LiteXmlTvGuide guide = new LiteXmlTvGuide(context);
            CancellationSignal signal = new CancellationSignal();
            guide.importGuide(new ByteArrayInputStream(document(records)), CHANNELS, MIDNIGHT, signal);
            rows = guide.read(CHANNELS, MIDNIGHT, MIDNIGHT + 10800, signal).get(STATION.id);
        } else {
            XmlTvGuide guide = new XmlTvGuide(context);
            guide.importGuide(new ByteArrayInputStream(document(records)), LiveTvData.hash(guide.url()), MIDNIGHT);
            rows = guide.window(CHANNELS, MIDNIGHT).get(STATION.id);
        }
        check(rows != null && rows.size() == 2, "Expected Evening and Morning at the day boundary");
        LiveTvData.Programme current = rows.get(0), next = rows.get(1);
        check(current.title.equals("Evening") && current.start == MIDNIGHT - 600
                && current.end == MIDNIGHT + 1800, "Wrong current slot");
        check(next.title.equals("Morning") && next.start == current.end
                && next.end == MIDNIGHT + 6300, "Wrong next slot");
    }

    private static void checkClump(Context context) throws Exception {
        StringBuilder records = new StringBuilder(programme("After the clump",
                "202611290100", "202611290200", ""));
        for (int i = 0; i < 8; i++) {
            records.append(programme("Item " + i, "202611282330", "202611290100",
                    " clumpidx='" + i + "/8'"));
        }
        XmlTvGuide guide = new XmlTvGuide(context);
        guide.importGuide(new ByteArrayInputStream(document(records.toString())), LiveTvData.hash(guide.url()), MIDNIGHT);
        LiveTvData.Guide slots = guide.read(CHANNELS, MIDNIGHT).get(STATION.id);
        check(slots != null && slots.now != null && slots.now.title.startsWith("Item "),
                "Missing current clump");
        check(slots.next != null && slots.next.title.equals("After the clump"),
                "The eight items in the current slot hid the next programme");
        slots = guide.read(CHANNELS, MIDNIGHT + 3600).get(STATION.id);
        check(slots.now.title.equals("After the clump") && slots.next == null, "Expired clump returned");
    }

    private static void checkOverlaps(Context context) throws Exception {
        byte[] schedule = document(programme("Magazine", "202611290120", "202611290200", "")
                + programme("Update", "202611282350", "202611290030", "")
                + programme("Magazine", "202611282310", "202611290120", ""));
        XmlTvGuide full = new XmlTvGuide(context);
        full.importGuide(new ByteArrayInputStream(schedule), LiveTvData.hash(full.url()), MIDNIGHT);
        LiteXmlTvGuide lite = new LiteXmlTvGuide(context);
        CancellationSignal signal = new CancellationSignal();
        lite.importGuide(new ByteArrayInputStream(schedule), CHANNELS, MIDNIGHT, signal);
        for (List<LiveTvData.Programme> rows : Arrays.asList(
                full.window(CHANNELS, MIDNIGHT).get(STATION.id),
                lite.read(CHANNELS, MIDNIGHT, MIDNIGHT + 10800, signal).get(STATION.id))) {
            check(rows.size() == 3 && rows.get(0).start == MIDNIGHT - 3000
                    && rows.get(1).start == MIDNIGHT - 600 && rows.get(2).start == MIDNIGHT + 4800,
                    "Lost chronological order or a repeated title");
        }
        LiveTvData.Guide slots = full.read(CHANNELS, MIDNIGHT - 601).get(STATION.id);
        check(slots.current(MIDNIGHT).title.equals("Update")
                && slots.current(MIDNIGHT + 1800).title.equals("Magazine"),
                "The player did not follow the interruption in its existing guide");
        slots = full.read(CHANNELS, MIDNIGHT).get(STATION.id);
        check(slots.now.title.equals("Update") && slots.next.start == MIDNIGHT + 4800,
                "Wrong now or next during overlap");
        slots = full.read(CHANNELS, MIDNIGHT + 1800).get(STATION.id);
        check(slots.now.start == MIDNIGHT - 3000 && slots.next.start == MIDNIGHT + 4800,
                "Missing original or repeat when update ends");
        slots = full.read(CHANNELS, MIDNIGHT + 4800).get(STATION.id);
        check(slots.now.start == MIDNIGHT + 4800 && slots.next == null, "Wrong repeat at exact start");
    }

    private static void checkMissingStops(Context context) throws Exception {
        String midnight = "202611290000", one = "202611290100", two = "202611290200";
        String records = "<programme channel='clock' start='" + two + "'><title>Last</title></programme>"
                + "<programme channel='clock' start='" + one + "'><title>Next</title></programme>"
                + "<programme channel='other' start='202611290010'><title>Other channel</title></programme>"
                + programme("Invalid stop", "202611290015", "bad", "")
                + programme("Explicit overlap", "202611282330", "202611290130", "")
                + "<programme channel='clock' start='" + midnight + "'><title>News</title><desc>Edition</desc></programme>"
                + "<programme channel='clock' start='" + midnight + "'><title>Weather</title></programme>";
        byte[] schedule = document(records);
        CancellationSignal signal = new CancellationSignal();
        XmlTvGuide full = new XmlTvGuide(context);
        full.importGuide(new ByteArrayInputStream(schedule), LiveTvData.hash(full.url()), MIDNIGHT);
        LiteXmlTvGuide lite = new LiteXmlTvGuide(context);
        lite.importGuide(new ByteArrayInputStream(schedule), CHANNELS, MIDNIGHT, signal);
        for (List<LiveTvData.Programme> rows : Arrays.asList(
                full.window(CHANNELS, MIDNIGHT).get(STATION.id),
                lite.read(CHANNELS, MIDNIGHT, MIDNIGHT + 10800, signal).get(STATION.id))) {
            check(rows != null && rows.size() == 4, "Wrong inferred row count");
            for (LiveTvData.Programme row : rows) {
                if (row.title.equals("Explicit overlap")) check(row.end == MIDNIGHT + 5400, "Explicit end changed");
                else if (row.title.equals("Next")) check(row.end == MIDNIGHT + 7200, "Missing next inferred end");
                else {
                    check(row.start == MIDNIGHT && row.end == MIDNIGHT + 3600, "Wrong clump end");
                    check(row.title.equals("Weather") || row.title.equals("News") && row.description.equals("Edition"),
                            "Missing inferred metadata");
                }
            }
        }
        String xml = new String(schedule, StandardCharsets.UTF_8);
        LiveTvData.Guide guide = M3uClient.xmlGuide(new StringReader(xml), Collections.singleton("clock"), MIDNIGHT).get("clock");
        check(guide.now.start == MIDNIGHT && guide.now.end == MIDNIGHT + 3600
                && guide.next.start == guide.now.end && guide.next.end == MIDNIGHT + 7200,
                "M3U chose the wrong inferred interval");
        guide = M3uClient.xmlGuide(new StringReader(xml), Collections.singleton("clock"), MIDNIGHT + 3600).get("clock");
        check(guide.now.title.equals("Next") && guide.next == null, "Unbounded last M3U airing");
    }

    private static void checkIntervalRange(Context context) throws Exception {
        long base = Instant.parse("2100-01-01T00:00:00Z").getEpochSecond();
        long past = base + Integer.MIN_VALUE, future = base + Integer.MAX_VALUE;
        try (XmlTvIntervals intervals = new XmlTvIntervals(context.getCacheDir(), 4096, null)) {
            for (String id : Arrays.asList("compact", "old", "future")) {
                for (long start : new long[]{base, base, base + 7, past, future, base + 3})
                    intervals.record(id, start);
                if (id.equals("old")) intervals.record(id, past - 1);
                if (id.equals("future")) intervals.record(id, future + 1);
                for (long start : new long[]{base, past, future})
                    intervals.defer(id, start, "Slot", "", "", "", "");
            }
            int[] found = {0};
            intervals.resolve((id, start, end, title, description, image, category, eventId) -> {
                if (start == future) check(id.equals("future") && end == future + 1, "Far future end");
                else check(end == (start == base ? base + 3 : base), "Incorrect interval after 2038");
                found[0]++;
            });
            check(found[0] == 7, "Lost an inferred interval or invented a final stop");
        }
    }

    private static void checkCorrectionWindow(Context context, boolean lite) throws Exception {
        String records = programme("Reference", "202611290000", "202611290100", "")
                + programme("Delayed broadcast", "202611281000", "202611281100", "")
                + programme("Last evening", "202612011100", "202612011200", "");
        CancellationSignal signal = new CancellationSignal();
        XmlTvGuide fullGuide = lite ? null : new XmlTvGuide(context);
        LiteXmlTvGuide liteGuide = lite ? new LiteXmlTvGuide(context) : null;
        try {
            for (int offset : new int[]{840, -720}) {
                VelaGuideFix.set(context, STATION.name, "clock", offset);
                long from = offset > 0 ? MIDNIGHT : MIDNIGHT + 47 * 3600;
                List<LiveTvData.Programme> slots;
                if (lite) {
                    liteGuide.importGuide(new ByteArrayInputStream(document(records)), CHANNELS, MIDNIGHT, signal);
                    slots = liteGuide.read(CHANNELS, from, from + 3600, signal).get(STATION.id);
                } else {
                    fullGuide.importGuide(new ByteArrayInputStream(document(records)),
                            LiveTvData.hash(fullGuide.url()), MIDNIGHT);
                    slots = fullGuide.window(CHANNELS, from).get(STATION.id);
                }
                String title = offset > 0 ? "Delayed broadcast" : "Last evening";
                check(slots != null && slots.size() == 1 && slots.get(0).title.equals(title)
                        && slots.get(0).start == from && slots.get(0).end == from + 3600,
                        "Missing corrected programme at " + offset + " minutes: " + title);
            }
        } finally {
            VelaGuideFix.reset(context, STATION.name);
        }
    }

    private static void checkStaleRollback(Context context) throws Exception {
        XmlTvGuide full = new XmlTvGuide(context);
        String source = LiveTvData.hash(full.url());
        LiteXmlTvGuide lite = new LiteXmlTvGuide(context);
        CancellationSignal signal = new CancellationSignal();
        byte[] current = document(programme("Airing", "202611282350", "202611290100", ""));
        // A valid XML file that ends exactly now is entirely in the catch-up interval.
        byte[] stale = document(programme("Ended", "202611282330", "202611290000", ""));
        full.importGuide(new ByteArrayInputStream(current), source, MIDNIGHT);
        lite.importGuide(new ByteArrayInputStream(current), CHANNELS, MIDNIGHT, signal);
        try {
            full.importGuide(new ByteArrayInputStream(stale), source, MIDNIGHT);
            throw new AssertionError("Full accepted an archive-only schedule");
        } catch (IOException expected) {}
        try {
            lite.importGuide(new ByteArrayInputStream(stale), CHANNELS, MIDNIGHT, signal);
            throw new AssertionError("Lite accepted an archive-only schedule");
        } catch (IOException expected) {}
        check(full.read(CHANNELS, MIDNIGHT).get(STATION.id).now.title.equals("Airing"),
                "Full lost the working guide");
        check(lite.read(CHANNELS, MIDNIGHT, MIDNIGHT + 3600, signal).get(STATION.id).get(0).title.equals("Airing"),
                "Lite lost the working guide");

        // The same raw slot is still on air after applying a manual channel offset.
        try {
            VelaGuideFix.set(context, STATION.name, "clock", 15);
            full.importGuide(new ByteArrayInputStream(stale), source, MIDNIGHT);
            lite.importGuide(new ByteArrayInputStream(stale), CHANNELS, MIDNIGHT, signal);
            check(full.read(CHANNELS, MIDNIGHT).get(STATION.id).now.end == MIDNIGHT + 900,
                    "Full rejected corrected schedule");
            check(lite.read(CHANNELS, MIDNIGHT, MIDNIGHT + 3600, signal).get(STATION.id).get(0).end == MIDNIGHT + 900,
                    "Lite rejected corrected schedule");
        } finally {
            VelaGuideFix.reset(context, STATION.name);
        }
    }

    private static void checkCorrectionReads(Context base) throws Exception {
        int[] reads = {0};
        Context context = new ContextWrapper(base) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                if (name.endsWith("vela-epg-fixes")) reads[0]++;
                return super.getSharedPreferences(name, mode);
            }
        };
        XmlTvGuide full = new XmlTvGuide(context);
        LiteXmlTvGuide lite = new LiteXmlTvGuide(context);
        CancellationSignal signal = new CancellationSignal();
        byte[] xml = document(programme("Local edition", "202611282330", "202611290100", ""));
        List<LiveTvData.Channel> channels = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < 6; i++) {
                String name = "Service " + i;
                channels.add(new LiveTvData.Channel(30 + i, "test", "" + i, name, false, true, false));
                VelaGuideFix.set(context, name, "clock", i);
            }
            full.importGuide(new ByteArrayInputStream(xml), LiveTvData.hash(full.url()), MIDNIGHT);
            reads[0] = 0;
            lite.importGuide(new ByteArrayInputStream(xml), channels, MIDNIGHT, signal);
            check(reads[0] == 1, "Lite parsed profile settings repeatedly while matching the lineup");
            reads[0] = 0;
            check(full.read(channels, MIDNIGHT).size() == channels.size() && reads[0] == 1,
                    "Full now/next should read corrections once for all channels");
            String last = channels.get(5).id;
            reads[0] = 0;
            check(full.window(channels, MIDNIGHT).get(last).get(0).end == MIDNIGHT + 3900 && reads[0] == 1,
                    "Full guide should apply distinct offsets in one read");
            reads[0] = 0;
            check(lite.read(channels, MIDNIGHT, MIDNIGHT + 3600, signal).get(last).get(0).end == MIDNIGHT + 3900
                    && reads[0] == 1, "Lite guide should apply distinct offsets in one read");
            VelaGuideFix.set(context, channels.get(5).name, "clock", 20);
            check(full.read(channels, MIDNIGHT).get(last).now.end == MIDNIGHT + 4800,
                    "A correction from the previous page leaked into the next read");
        } finally {
            for (LiveTvData.Channel channel : channels) VelaGuideFix.reset(context, channel.name);
        }
    }

    private static void checkExpiry(Context context) throws Exception {
        long now = Instant.now().getEpochSecond();
        DateTimeFormatter stamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.ROOT).withZone(ZoneOffset.UTC);
        String from = stamp.format(Instant.ofEpochSecond(now - 60)), to = stamp.format(Instant.ofEpochSecond(now + 3600));
        byte[] cached = document(programme("Cached", from, to, ""));
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(compressed)) {
            zip.write(document(programme("Updated", from, to, "")));
        }
        int[] requests = {0};
        RefinementHttp.install(url -> {
            check(url.toString().equals(LiteXmlTvGuide.URL), "Unexpected request");
            requests[0]++;
            return compressed.toByteArray();
        }, Collections.singleton("raw.githubusercontent.com"));
        context.getSharedPreferences("xmltv", 0).edit().clear().commit();
        context.getSharedPreferences("lite_xmltv", 0).edit().clear().commit();
        XmlTvGuide full = new XmlTvGuide(context);
        LiteXmlTvGuide lite = new LiteXmlTvGuide(context);
        CancellationSignal signal = new CancellationSignal();
        full.importGuide(new ByteArrayInputStream(cached), LiveTvData.hash(full.url()), now);
        lite.importGuide(new ByteArrayInputStream(cached), CHANNELS, now, signal);
        for (int minutes : new int[]{239, 241}) {
            for (String file : new String[]{"tv-guide/xmltv.db", "antenna-epg/programmes.db"}) {
                try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                        new File(context.getCacheDir(), file).getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
                    db.execSQL("UPDATE meta SET updated=? WHERE id=1",
                            new Object[]{System.currentTimeMillis() - minutes * 60_000L});
                }
            }
            boolean expired = minutes > 240;
            String title = expired ? "Updated" : "Cached";
            check(full.guide(CHANNELS).get(STATION.id).now.title.equals(title), "Wrong Full cached title");
            check(lite.refresh(CHANNELS, signal) == expired, "Wrong Lite cache age");
            check(lite.read(CHANNELS, now, now + 3600, signal).get(STATION.id).get(0).title.equals(title),
                    "Wrong Lite cached title");
            check(requests[0] == (expired ? 2 : 0), "Unexpected refresh count at " + minutes + " minutes");
        }
        try {
            VelaGuideFix.set(context, STATION.name, "", -720);
            full.guide(CHANNELS);
            check(lite.refresh(CHANNELS, signal) && requests[0] == 4,
                    "An otherwise fresh cache suppressed the new time correction");
            full.guide(CHANNELS);
            check(!lite.refresh(CHANNELS, signal) && requests[0] == 4,
                    "An unchanged correction caused another network request");
        } finally {
            VelaGuideFix.reset(context, STATION.name);
        }
    }

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Context base = getTargetContext();
        Context context = new ContextWrapper(base) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getCacheDir() { return new File(base.getCacheDir(), "xmltv-schedule-test"); }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences("xmltv-schedule-test-" + name, mode);
            }
        };
        for (boolean lite : new boolean[]{false, true}) {
            String key = lite ? "Lite timestamps" : "Full timestamps";
            try { checkTimes(context, lite); result.putString(key, "PASS"); }
            catch (Throwable e) { result.putString(key, e.toString()); }
        }
        for (boolean lite : new boolean[]{false, true}) {
            String key = lite ? "Lite corrected coverage" : "Full corrected coverage";
            try { checkCorrectionWindow(context, lite); result.putString(key, "PASS"); }
            catch (Throwable e) { result.putString(key, e.toString()); }
        }
        try { checkMissingStops(context); result.putString("Missing stops", "PASS"); }
        catch (Throwable e) { result.putString("Missing stops", e.toString()); }
        try { checkIntervalRange(context); result.putString("Interval precision", "PASS"); }
        catch (Throwable e) { result.putString("Interval precision", e.toString()); }
        try { checkClump(context); result.putString("Full clump", "PASS"); }
        catch (Throwable e) { result.putString("Full clump", e.toString()); }
        try { checkOverlaps(context); result.putString("Overlaps and repeats", "PASS"); }
        catch (Throwable e) { result.putString("Overlaps and repeats", e.toString()); }
        try { checkStaleRollback(context); result.putString("Expired XMLTV rollback", "PASS"); }
        catch (Throwable e) { result.putString("Expired XMLTV rollback", e.toString()); }
        try { checkCorrectionReads(context); result.putString("One correction read per batch", "PASS"); }
        catch (Throwable e) { result.putString("One correction read per batch", e.toString()); }
        try { checkExpiry(context); result.putString("Cache expiry", "PASS"); }
        catch (Throwable e) { result.putString("Cache expiry", e.toString()); }
        boolean success = true;
        for (String key : result.keySet()) success &= "PASS".equals(result.getString(key));
        finish(success ? -1 : 1, result);
    }
}
