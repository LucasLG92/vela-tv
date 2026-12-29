package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.util.Arrays;
import java.util.List;

/** Reuses three visible Home images. No loaders, timers or additional focus targets. */
final class VelaMoviePreview extends View {
    static final int HEIGHT=580;
    private static final int WIDTH=288,PITCH=352;
    private final Bitmap[] covers=new Bitmap[3];
    private final StaticLayout[] labels=new StaticLayout[3];
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF area=new RectF(0,0,WIDTH,WIDTH*1.5f);
    private final Path corners=new Path();

    VelaMoviePreview(Context context){
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setColor(VelaTheme.WHITE);
        paint.setTypeface(Ui.displaySemibold);
        corners.addRoundRect(area,18,18,Path.Direction.CW);
    }

    void bind(List<PlexClient.Film> top,Bitmap first,Bitmap second,Bitmap third){
        covers[0]=first;covers[1]=second;covers[2]=third;
        paint.setTextSize(27*VelaReading.scale(getContext()));
        for(int i=0;i<3;i++){
            String name=top.get(i).title;
            labels[i]=StaticLayout.Builder.obtain(name,0,name.length(),paint,WIDTH)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
        }
        setVisibility(VISIBLE);
        invalidate();
    }

    void clear(){
        setVisibility(GONE);
        Arrays.fill(covers,null);
        Arrays.fill(labels,null);
    }

    @Override protected void onDraw(Canvas canvas){
        for(int i=0;i<3&&covers[i]!=null;i++){
            canvas.save();
            canvas.translate(i*PITCH+4,22);
            canvas.save();
            canvas.clipPath(corners);
            canvas.drawBitmap(covers[i],null,area,paint);
            canvas.restore();
            canvas.translate(0,area.height()+18);
            labels[i].draw(canvas);
            canvas.restore();
        }
    }
}
