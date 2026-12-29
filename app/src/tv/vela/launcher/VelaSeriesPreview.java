package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** One non-interactive caption, created only after the viewer stops on Series. */
final class VelaSeriesPreview extends View {
    static final int HEIGHT=864;
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final TextPaint titlePaint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF logoBounds=new RectF();
    private final String[] names=new String[2],numbers=new String[2];
    private String heading,detail,time,more;
    private float scale,progress,barWidth,numberLeft;
    private int accent,count;
    private StaticLayout title;
    private Bitmap logo;

    VelaSeriesPreview(Context context){
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // The personalised feed is already ordered by last play, with disabled sources
    // and hidden entries removed. Prefer a part-watched episode over an unstarted one.
    static List<PlexClient.Film> episodes(List<PlexClient.Film> feed){
        List<PlexClient.Film> result=new ArrayList<>(3);
        for(int pass=0;pass<2;pass++){
            for(PlexClient.Film item:feed){
                if(!item.continuing||item.nextEpisode!=(pass==1)||item.title==null||item.title.isEmpty()
                        ||!("episode".equals(item.type)||item.tvSource&&!item.episodeLabel.isEmpty()))continue;
                boolean duplicate=false;
                for(PlexClient.Film old:result){
                    if(old.title.equalsIgnoreCase(item.title)||!old.seriesKey.isEmpty()
                            &&old.seriesKey.equals(item.seriesKey)&&Objects.equals(old.packageName,item.packageName)){
                        duplicate=true;
                        break;
                    }
                }
                if(!duplicate)result.add(item);
                if(result.size()==3)return result;
            }
        }
        return result;
    }

    private void font(Typeface face,float size,int colour){
        paint.setTypeface(face);
        paint.setTextSize(size*scale);
        paint.setColor(colour);
    }
    private String fit(String value,float width){
        if(TextUtils.isEmpty(value))return "";
        return TextUtils.ellipsize(value,paint,width,TextUtils.TruncateAt.END).toString();
    }

    String bind(List<PlexClient.Film> queue){
        PlexClient.Film first=queue.get(0);
        scale=VelaReading.scale(getContext());
        accent=VelaTheme.cue(Appearance.accent(getContext()));
        heading=L10n.text("Up next for you").toUpperCase(Ui.locale());
        more=L10n.text("Also in progress");
        titlePaint.setColor(VelaTheme.WHITE);
        titlePaint.setTypeface(Ui.displaySemibold);
        titlePaint.setLetterSpacing(-.028f);
        titlePaint.setTextSize(84);
        title=StaticLayout.Builder.obtain(first.title,0,first.title.length(),titlePaint,784)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build();
        font(Ui.medium,29,VelaTheme.WHITE);
        String info=CinemaHomeView.episodeCoordinates(first.episodeLabel);
        if(!TextUtils.isEmpty(first.detailTitle)&&!first.title.equals(first.detailTitle))
            info+=(info.isEmpty()?"":"   ·   ")+first.detailTitle;
        detail=fit(info,756);
        font(Ui.medium,25,VelaTheme.WHITE);
        time=first.remainingMs()>0||first.nextEpisode?ContinueWatching.remaining(first):"";
        progress=!first.nextEpisode&&first.progress>0?Math.min(1,first.progress):0;
        barWidth=Math.min(380,748-paint.measureText(time));
        StringBuilder description=new StringBuilder(first.title);
        if(!info.isEmpty())description.append(", ").append(info);
        if(!time.isEmpty())description.append(", ").append(time);
        count=queue.size()-1;
        numberLeft=330;
        if(count>0)description.append(". ").append(more);
        for(int i=0;i<count;i++){
            PlexClient.Film next=queue.get(i+1);
            font(Ui.medium,25,VelaTheme.WHITE);
            numbers[i]=fit(CinemaHomeView.episodeCoordinates(next.episodeLabel),204);
            font(Ui.displaySemibold,31,VelaTheme.WHITE);
            names[i]=fit(next.title,480);
            numberLeft=Math.max(numberLeft,paint.measureText(names[i])+36);
            description.append(", ").append(next.title).append(' ').append(numbers[i]);
        }
        invalidate();
        return description.toString();
    }

    void logo(Bitmap value){
        logo=value;
        float factor=Math.min(630f/value.getWidth(),384f/value.getHeight());
        float height=value.getHeight()*factor;
        logoBounds.set(0,294-height/2,value.getWidth()*factor,294+height/2);
        invalidate();
    }

    void clear(){
        setVisibility(GONE);
        logo=null;
        title=null;
        detail=time=null;
        for(int i=0;i<count;i++)names[i]=numbers[i]=null;
        count=0;
    }

    @Override protected void onDraw(Canvas canvas){
        if(title==null)return;
        float center=count==0?96:0;
        canvas.save();
        canvas.translate(4,center);
        font(Ui.displaySemibold,23,VelaTheme.WHITE);
        paint.setLetterSpacing(.28f);
        canvas.drawText(heading,0,58,paint);
        paint.setLetterSpacing(0);
        if(logo!=null){
            canvas.drawBitmap(logo,null,logoBounds,paint);
        }else{
            canvas.save();
            canvas.translate(0,294-title.getHeight()/2f);
            title.draw(canvas);
            canvas.restore();
        }
        font(Ui.medium,29,VelaTheme.WHITE);
        canvas.drawText(detail,0,548,paint);
        if(progress>0){
            paint.setColor(0x43F1F4F1);
            canvas.drawRoundRect(0,584,barWidth,591,4,4,paint);
            paint.setColor(accent);
            canvas.drawRoundRect(0,584,barWidth*progress,591,4,4,paint);
        }
        font(Ui.medium,25,VelaTheme.WHITE);
        canvas.drawText(time,progress>0?barWidth+26:0,597,paint);
        if(count>0){
            font(Ui.displaySemibold,30,VelaTheme.SECONDARY);
            canvas.drawText(more,0,715,paint);
            for(int i=0;i<count;i++){
                int baseline=775+i*54;
                font(Ui.displaySemibold,31,VelaTheme.WHITE);
                canvas.drawText(names[i],0,baseline,paint);
                font(Ui.medium,25,VelaTheme.WHITE);
                canvas.drawText(numbers[i],numberLeft,baseline,paint);
            }
        }
        canvas.restore();
    }
}
