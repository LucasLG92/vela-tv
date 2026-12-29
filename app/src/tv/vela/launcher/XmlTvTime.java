package tv.vela.launcher;

import java.time.DateTimeException;
import java.time.LocalDate;

/** Programme start and stop times. XMLTV assumes UTC when the offset is omitted. */
final class XmlTvTime {
    private XmlTvTime() {}

    /** A single import usually visits many slots on the same local calendar day. */
    static final class Reader {
        private int date = -1;
        private long midnight;

        long parse(String value) { return XmlTvTime.parse(value, this); }
    }

    static long parse(String value) {
        return parse(value, null);
    }

    private static long parse(String value, Reader reader) {
        if (value == null || value.length() > 40) return 0;
        String text = value.trim();
        int digits = 0;
        while (digits < text.length() && text.charAt(digits) >= '0' && text.charAt(digits) <= '9') digits++;
        if (digits < 10 || digits > 14) return 0;

        try {
            int hour = number(text, 8, 2);
            int minute = clockPair(text, 10, digits), second = clockPair(text, 12, digits);
            if (hour > 23 || minute > 59 || second > 59) return 0;
            int offset = offsetSeconds(text, digits);
            if (offset == Integer.MIN_VALUE) return 0;
            // Cache only validated dates. Offsets can change within a day at a DST boundary.
            int date = number(text, 0, 8);
            long midnight;
            if (reader != null && date == reader.date) {
                midnight = reader.midnight;
            } else {
                midnight = LocalDate.of(date / 10000, date / 100 % 100, date % 100).toEpochDay() * 86400L;
                if (reader != null) {
                    reader.date = date;
                    reader.midnight = midnight;
                }
            }
            return midnight + hour * 3600 + minute * 60 + second - offset;
        } catch (DateTimeException invalid) {
            return 0;
        }
    }

    private static int offsetSeconds(String text, int start) {
        while (start < text.length() && text.charAt(start) <= ' ') start++;
        int length = text.length() - start;
        if (length == 0) return 0;
        char sign = text.charAt(start);
        if (sign != '+' && sign != '-') {
            if (length == 1 && sign == 'Z') return 0;
            if (length == 3 && (text.endsWith("GMT") || text.endsWith("UTC"))) return 0;
            if (length == 3 && (text.endsWith("BST") || text.endsWith("CET"))) return 3600;
            if (length == 4 && text.endsWith("CEST")) return 7200;
            return Integer.MIN_VALUE;
        }
        // XMLTV feeds use ±HH, ±HHMM and ±HH:MM. Match the ZoneOffset range.
        if (length != 3 && length != 5 && !(length == 6 && text.charAt(start + 3) == ':'))
            return Integer.MIN_VALUE;
        int hours = offsetPair(text, start + 1);
        int minutes = length == 3 ? 0 : offsetPair(text, text.length() - 2);
        if (hours < 0 || hours > 18 || minutes < 0 || minutes > 59 || (hours == 18 && minutes != 0))
            return Integer.MIN_VALUE;
        return (sign == '-' ? -1 : 1) * (hours * 3600 + minutes * 60);
    }

    private static int offsetPair(String text, int start) {
        int first = text.charAt(start) - '0', second = text.charAt(start + 1) - '0';
        return first < 0 || first > 9 || second < 0 || second > 9 ? -1 : first * 10 + second;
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
