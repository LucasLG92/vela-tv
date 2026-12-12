package tv.vela.launcher;
import android.content.Context;import android.graphics.*;import android.widget.FrameLayout;

/** A matte logo surface with an inset ring around the current tile. */
final class TvLogoTile extends FrameLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int pearl;
    private boolean focused;
    TvLogoTile(Context c){
        super(c);setWillNotDraw(false);
        pearl=VelaTheme.pearl(VelaReading.accent(c));
    }
    void focused(boolean value){if(focused!=value){focused=value;invalidate();}}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(focused?VelaTheme.RAISED:VelaTheme.CARD);
        c.drawRoundRect(7,7,w-7,h-7,21,21,paint);
        if(focused){
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);paint.setColor(pearl);
            c.drawRoundRect(2,2,w-2,h-2,26,26,paint);
        }
    }
}
