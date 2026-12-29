package tv.vela.launcher;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.Reader;
import java.util.Arrays;
import java.util.Locale;

/** One bounded pair of buffers and one set of metadata fields per playlist. */
final class M3uReader {
    private static final int MAX_LINE = 16384;
    private final Reader input;
    private final char[] block = new char[8192];
    private char[] line = new char[256];
    private int pos, count;

    M3uReader(Reader input) { this.input = input; }

    String next() throws IOException {
        int length = 0;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        while (true) {
            if (pos == count) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                int n = input.read(block, 0, block.length);
                if (n < 0) {
                    if (length == 0) return null;
                    break;
                }
                pos = 0;
                count = n;
                if (count == 0) continue;
            }
            char ch = block[pos++];
            if (ch == '\n') break;
            if (ch == '\r') continue;
            if (length == line.length) {
                if (length == MAX_LINE) throw new IOException("Playlist line limit");
                line = Arrays.copyOf(line, length * 2);
            }
            line[length++] = ch;
        }
        int start = 0;
        while (start < length && line[start] <= ' ') start++;
        while (length > start && line[length - 1] <= ' ') length--;
        return new String(line, start, length - start);
    }

    // Only keep attributes that Vela understands. The first occurrence wins, even if empty.
    String id, name, group, logo, replay, mode, days, epg, altEpg;

    String attributes(String text) {
        id = name = group = logo = replay = mode = days = epg = altEpg = null;
        final int length = text.length();
        int i = 0;
        while (i < length) {
            char c = text.charAt(i);
            if (c == ',') return text.substring(i + 1).trim();
            if (!keyChar(c)) { i++; continue; }
            int key = i++;
            while (i < length && keyChar(text.charAt(i))) i++;
            int end = i;
            while (i < length && text.charAt(i) <= ' ') i++;
            if (i == length || text.charAt(i) != '=') continue;
            i++;
            while (i < length && text.charAt(i) <= ' ') i++;
            if (i == length) break;
            int start = i;
            char quote = text.charAt(i);
            if (quote == '"' || quote == '\'') {
                start++;
                i = text.indexOf(quote, start);
                if (i < 0) return "";
            } else {
                // Some providers omit the quotes on single-token IDs, groups and catch-up fields.
                while (i < length && text.charAt(i) > ' ' && text.charAt(i) != ',') i++;
            }
            switch (text.substring(key, end).toLowerCase(Locale.ROOT)) {
                case "tvg-id": if (id == null) id = text.substring(start, i); break;
                case "tvg-name": if (name == null) name = text.substring(start, i); break;
                case "tvg-logo": if (logo == null) logo = text.substring(start, i); break;
                case "group-title": if (group == null) group = text.substring(start, i); break;
                case "catchup-source": if (replay == null) replay = text.substring(start, i); break;
                case "catchup": if (mode == null) mode = text.substring(start, i); break;
                case "catchup-days": if (days == null) days = text.substring(start, i); break;
                case "x-tvg-url": if (epg == null) epg = text.substring(start, i); break;
                case "url-tvg": if (altEpg == null) altEpg = text.substring(start, i); break;
            }
            if (quote == '"' || quote == '\'') i++;
        }
        return "";
    }

    static String value(String s) { return s == null ? "" : s; }

    private static boolean keyChar(char c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z'
                || c >= '0' && c <= '9' || c == '_' || c == '-';
    }
}
