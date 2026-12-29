package tv.vela.launcher;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Run on the JVM against the timestamp parser used by both editions and M3U guides. */
public final class XmlTvTimeTest {
    private static final XmlTvTime.Reader IMPORT = new XmlTvTime.Reader();

    private static void expect(String timestamp, String utc) {
        long expected = utc == null ? 0 : Instant.parse(utc).getEpochSecond();
        long actual = XmlTvTime.parse(timestamp);
        long imported = IMPORT.parse(timestamp);
        if (actual != expected || imported != expected) {
            throw new AssertionError(timestamp + " expected " + expected + " but was " + actual + "/" + imported);
        }
    }

    private static void numericOffsets() {
        DateTimeFormatter stamp = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT);
        LocalDateTime[] dates = {
            LocalDateTime.of(1969, 12, 31, 23, 59, 59),
            LocalDateTime.of(2000, 2, 29, 0, 0, 1),
            LocalDateTime.of(2026, 10, 25, 2, 30, 0),
            LocalDateTime.of(2100, 3, 1, 0, 0, 0)
        };
        for (LocalDateTime local : dates) {
            String text = local.format(stamp);
            for (int minutes = -18 * 60; minutes <= 18 * 60; minutes++) {
                ZoneOffset offset = ZoneOffset.ofTotalSeconds(minutes * 60);
                String zone = offset.getId();
                long expected = local.toEpochSecond(offset);
                if (XmlTvTime.parse(text + " " + zone) != expected || IMPORT.parse(text + " " + zone) != expected
                        || XmlTvTime.parse(text + zone.replace(":", "")) != expected)
                    throw new AssertionError("Offset mismatch for " + text + " " + zone);
            }
        }
    }

    public static void main(String[] args) {
        // Local times on two calendar dates can refer to the same UTC midnight.
        expect("20261128203000 -03:30", "2026-11-29T00:00:00Z");
        expect("202611290500 +05", "2026-11-29T00:00:00Z");
        expect("202611282030 -0330", "2026-11-29T00:00:00Z");
        expect("202611282300 -01", "2026-11-29T00:00:00Z");
        expect("202611290000", "2026-11-29T00:00:00Z");

        // XMLTV permits initial substrings of YYYYMMDDhhmmss.
        expect("2026112823 UTC", "2026-11-28T23:00:00Z");
        expect("20261129041 +05:45", "2026-11-28T22:25:00Z");
        expect("2026112823595 Z", "2026-11-28T23:59:50Z");
        expect("2026030101 +02", "2026-02-28T23:00:00Z");
        expect("2024022901 BST", "2024-02-29T00:00:00Z");
        expect("2023022901", null);
        expect("2023022902", null);
        expect("2024022902 BST", "2024-02-29T01:00:00Z");

        // Two broadcasts starting at the same local clock time across the DST fold.
        expect("202611010130 -04:00", "2026-11-01T05:30:00Z");
        expect("202611010130 -05:00", "2026-11-01T06:30:00Z");
        expect("  20261025023000  CEST ", "2026-10-25T00:30:00Z");
        expect("20261025023000 CET", "2026-10-25T01:30:00Z");
        expect("20270101000000 GMT", "2027-01-01T00:00:00Z");
        expect("20270101000000 -00:30", "2027-01-01T00:30:00Z");
        numericOffsets();

        for (String bad : new String[]{"2026022901", "2026112824", "20261128236",
                "2026112823596", "202611282330 +1", "202611282330 -03:7",
                "202611282330 +05:60", "202611282330 +18:01", "202611282330 +01:00:00",
                "202611282330 -99", "202611282330 +0A00", "202611282330 +03:0A",
                "202611282330 -12.45", "202611282330 UTCZ", "202611282330 BAD"}) {
            expect(bad, null);
        }
        System.out.println("PASS XMLTV clock precision, numeric offsets and UTC day boundaries");
    }
}
