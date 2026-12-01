package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import androidx.media3.common.text.Cue;
import java.util.Collections;
import java.util.List;

/** Draw image cues in the video plane, including when the picture is letterboxed or cropped. */
final class VelaBitmapCaptions extends View {
    private final View video;
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds=new RectF();
    private List<Cue> cues=Collections.emptyList();

    VelaBitmapCaptions(Context context,View video){
        super(context);
        this.video=video;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        video.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->invalidate());
    }
    void show(List<Cue> current){
        cues=current;
        setVisibility(cues.isEmpty()?GONE:VISIBLE);
        invalidate();
    }
    @Override protected void onDraw(Canvas canvas){
        int width=video.getWidth(),height=video.getHeight();
        if(width==0||height==0)return;
        int save=canvas.save();
        canvas.translate(video.getLeft(),video.getTop());
        canvas.clipRect(0,0,width,height);
        for(Cue cue:cues){
            Bitmap bitmap=cue.bitmap;
            if(bitmap==null)continue;
            float w=cue.size==Cue.DIMEN_UNSET?bitmap.getWidth():width*cue.size;
            float h=cue.bitmapHeight==Cue.DIMEN_UNSET?w*bitmap.getHeight()/bitmap.getWidth():height*cue.bitmapHeight;
            float x=cue.position==Cue.DIMEN_UNSET?(width-w)/2:width*cue.position-anchorOffset(cue.positionAnchor,w);
            float y=cue.line==Cue.DIMEN_UNSET?height-h:height*cue.line-anchorOffset(cue.lineAnchor,h);
            bounds.set(x,y,x+w,y+h);
            canvas.drawBitmap(bitmap,null,bounds,paint);
        }
        canvas.restoreToCount(save);
    }
    private static float anchorOffset(int anchor,float length){
        if(anchor==Cue.ANCHOR_TYPE_END)return length;
        return anchor==Cue.ANCHOR_TYPE_MIDDLE?length/2:0;
    }
}
