package tv.vela.launcher;

import android.app.Service;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.IBinder;

/** Runs under the test APK's own UID. Both sessions share an app but have distinct tokens. */
public final class NowPlayingFixture extends Service {
    static final String FIRST = "QA evening concert", SECOND = "QA morning radio";
    private MediaSession first, second;

    @Override public void onCreate() {
        super.onCreate();
        first = publish(FIRST);
        second = publish(SECOND);
    }

    private MediaSession publish(String title) {
        MediaSession session = new MediaSession(this, title);
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "QA ensemble")
                .build());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { setPlaying(session, true); }
            @Override public void onPause() { setPlaying(session, false); }
        });
        setPlaying(session, true);
        session.setActive(true);
        return session;
    }

    private static void setPlaying(MediaSession session, boolean playing) {
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        1000L, playing ? 1f : 0f)
                .build());
    }

    @Override public IBinder onBind(Intent intent) { return new Binder(); }

    @Override public void onDestroy() {
        first.release();
        second.release();
        super.onDestroy();
    }
}
