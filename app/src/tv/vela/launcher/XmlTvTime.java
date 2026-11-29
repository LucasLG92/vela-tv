package tv.vela.launcher;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Programme start and stop times. XMLTV assumes UTC when the offset is omitted. */
final class XmlTvTime {
    private XmlTvTime() {}

    static long parse(String value) {
        if (value == null || value.length() > 40) return 0;
        String text = value.trim();
        int digits = 0;
        while (digits < text.length() && text.charAt(digits) >= '0' && text.charAt(digits) <= '9') digits++;
        if (digits < 10 || digits > 14) return 0;

        try {
            LocalDateTime time = LocalDateTime.of(number(text, 0, 4), number(text, 4, 2),
                    number(text, 6, 2), number(text, 8, 2),
                    clockPair(text, 10, digits), clockPair(text, 12, digits));
            String zone = text.substring(digits).trim();
            return time.toEpochSecond(offset(zone));
        } catch (DateTimeException invalid) {
            return 0;
        }
    }

    private static ZoneOffset offset(String zone) {
        switch (zone) {
            case "": case "Z": case "GMT": case "UTC": return ZoneOffset.UTC;
            case "BST": case "CET": return ZoneOffset.ofHours(1);
            case "CEST": return ZoneOffset.ofHours(2);
            default:
                int length = zone.length();
                if ((length != 3 && length != 5 && length != 6) || (zone.charAt(0) != '+' && zone.charAt(0) != '-'))
                    throw new DateTimeException("Invalid XMLTV offset");
                return ZoneOffset.of(zone);
        }
    }

    // Fill omitted trailing clock digits with zero, down to the hour.
    private static int clockPair(String text, int from, int digits) {
        if (from >= digits) return 0;
        if (from + 1 == digits) return (text.charAt(from) - '0') * 10;
        return number(text, from, 2);
    }

    private static int number(String text, int from, int length) {
        int value = 0;
        for (int i = from; i < from + length; i++) value = value * 10 + (text.charAt(i) - '0');
        return value;
    }
}
