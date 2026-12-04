package tv.vela.fixture.antenna;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.tv.TvContentRating;
import android.media.tv.TvInputManager;
import android.media.tv.TvInputService;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Messenger;
import android.os.Message;
import android.os.RemoteException;
import android.view.Surface;

/** A software tuner rendering two labelled pictures into the actual TIF session surfaces. */
public class FixtureInput extends TvInputService {
    public static final class Single extends FixtureInput {}
    private static int active;

    @Override public Session onCreateSession(String inputId) {
        active++;
        return new Session(this) {
            private final Handler timer = new Handler(getMainLooper());
            private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
            private Surface surface;
            private String channel;
            private float volume = 1f, volumeAtTune;

            @Override public void onRelease() { timer.removeCallbacksAndMessages(null); active--; surface = null; }
            @Override public void onSetCaptionEnabled(boolean value) {}
            @Override public void onSetStreamVolume(float value) { volume = value; }
            @Override public boolean onSetSurface(Surface value) { surface = value; draw(); return true; }
            @Override public void onSurfaceChanged(int format, int width, int height) { draw(); }
            @Override public boolean onTune(Uri uri) {
                channel = uri.getLastPathSegment();
                volumeAtTune = volume;
                draw();
                return true;
            }
            private void draw() {
                if (surface == null || !surface.isValid() || channel == null) return;
                Canvas canvas = surface.lockCanvas(null);
                try {
                    boolean first = "101".equals(channel);
                    canvas.drawColor(first ? Color.rgb(27,65,112) : Color.rgb(29,92,65));
                    label.setColor(Color.WHITE);
                    label.setTextAlign(Paint.Align.CENTER);
                    label.setTextSize(Math.max(20, canvas.getWidth() / 20));
                    canvas.drawText(first ? "Antenna Alpha" : "Antenna Bravo", canvas.getWidth()/2f, canvas.getHeight()/2f, label);
                } finally { surface.unlockCanvasAndPost(canvas); }
                notifyVideoAvailable();
            }
            @Override public void onAppPrivateCommand(String action, Bundle data) {
                if (action.equals("tv.vela.fixture.stats")) {
                    Bundle result = new Bundle();
                    result.putString("channel", channel);
                    result.putFloat("volume", volume);
                    result.putFloat("initial", volumeAtTune);
                    result.putInt("active", active);
                    Messenger reply = data.getParcelable("reply");
                    Message message = Message.obtain();
                    message.setData(result);
                    try { reply.send(message); } catch (RemoteException testEnded) {}
                } else if (action.equals("tv.vela.fixture.block")) {
                    notifyContentBlocked(TvContentRating.createRating("fixture", "local", "blocked"));
                } else if (action.equals("tv.vela.fixture.recover")) {
                    notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING);
                    timer.postDelayed(this::notifyVideoAvailable, 350);
                } else if (action.equals("tv.vela.fixture.stall")) {
                    for (int i = 0; i < 10; i++) timer.postDelayed(() ->
                            notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING), i * 350L);
                }
            }
        };
    }
}
