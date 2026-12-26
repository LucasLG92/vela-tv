package tv.vela.launcher;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.DefaultHttpDataSource;
import java.util.Map;

/** Builds the HTTP transport used for direct IPTV playback in Media3. */
final class VelaIptvHttp {
    private VelaIptvHttp() {}

    static MediaItem.Builder item(String url){
        MediaItem.Builder item=new MediaItem.Builder().setUri(url);
        if("hls".equals(VelaPlaybackPolicy.format(url)))item.setMimeType(MimeTypes.APPLICATION_M3U8);
        return item;
    }

    static DefaultHttpDataSource.Factory factory(Map<String,String> headers) {
        Map<String,String> request=VelaStreamHeaders.transport(headers);
        return new DefaultHttpDataSource.Factory()
                // Media and its playlists can move between an HTTP provider and an HTTPS CDN.
                .setAllowCrossProtocolRedirects(true)
                .setUserAgent(request.get("User-Agent"))
                .setDefaultRequestProperties(request)
                .setConnectTimeoutMs(5000)
                .setReadTimeoutMs(6000);
    }
}
