package tv.vela.launcher;

import android.content.Context;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A playback preference for Xtream Multiview. The account supplies the available URLs. */
enum VelaMultiviewFormat {
    AUTO(""),
    HLS("hls"),
    MPEG_TS("ts");

    private static final String KEY = "multiview-format";
    private final String extension;

    VelaMultiviewFormat(String extension) {
        this.extension = extension;
    }

    static VelaMultiviewFormat preference(Context context) {
        String stored = VelaPlaybackPanel.prefs(context).getString(KEY, "");
        for (VelaMultiviewFormat format : values()) {
            if (format.extension.equals(stored)) return format;
        }
        return AUTO;
    }

    String label() {
        if (this == HLS) return "HLS";
        if (this == MPEG_TS) return "MPEG-TS";
        return L10n.text("Automatic");
    }

    void selectNext(Context context) {
        VelaMultiviewFormat[] formats = values();
        VelaPlaybackPanel.prefs(context).edit().putString(KEY, formats[(ordinal()+1)%formats.length].extension).apply();
    }

    boolean useSignal(LiveTvData.Channel channel, TvSignalFallback.Signal signal) {
        return signal != null && LiveTvData.httpUrl(signal.url)
                && (channel.xtreamId.isEmpty() || this == AUTO || extension.equals(VelaPlaybackPolicy.format(signal.url)));
    }

    List<String> order(Context context, LiveTvData.Channel selected, LiveTvData.Channel variant, List<String> urls) {
        List<String> ordered = VelaPlaybackPolicy.order(context, selected, variant, urls);
        if (this == AUTO || variant.xtreamId.isEmpty() || ordered.size() < 2) return ordered;
        List<String> prioritized = new ArrayList<>(ordered);
        prioritized.sort(Comparator.comparing(url -> !extension.equals(VelaPlaybackPolicy.format(url))));
        return prioritized;
    }
}
