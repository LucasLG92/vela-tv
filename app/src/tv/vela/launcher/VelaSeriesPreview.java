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
    private final CinemaHomeView.SidebarHeading heading=new CinemaHomeView.SidebarHeading();
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final TextPaint titlePaint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF logoBounds=new RectF();
    private final String[] names=new String[2],numbers=new String[2];
    private String detail,time,more;
    private float scale,progress,barWidth,numberLeft;
    private int accent,count,secondary;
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
        secondary=VelaReading.prefs(getContext()).getBoolean("contrast",false)?VelaTheme.WHITE:VelaTheme.SECONDARY;
        heading.bind(L10n.text("Up next for you"),first.provider,scale);
        more=L10n.text("Also in progress");
        titlePaint.setColor(VelaTheme.WHITE);
        titlePaint.setTypeface(Ui.displaySemibold);
        titlePaint.setLetterSpacing(-.028f);
        titlePaint.setTextSize(76);
        title=StaticLayout.Builder.obtain(first.title,0,first.title.length(),titlePaint,784)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).build();
        font(Ui.displaySemibold,36,VelaTheme.WHITE);
        String info=CinemaHomeView.episodeCoordinates(first.episodeLabel);
        if(!TextUtils.isEmpty(first.detailTitle)&&!first.title.equals(first.detailTitle))
            info+=(info.isEmpty()?"":"   ·   ")+first.detailTitle;
        detail=fit(info,804);
        font(Ui.medium,26,VelaTheme.WHITE);
        time=first.remainingMs()>0||first.nextEpisode?ContinueWatching.remaining(first):"";
        progress=!first.nextEpisode&&first.progress>0?Math.min(1,first.progress):0;
        barWidth=Math.max(110,Math.min(380,748-paint.measureText(time)));
        StringBuilder description=new StringBuilder(first.title);
        if(!TextUtils.isEmpty(first.provider))description.append(", ").append(first.provider);
        if(!info.isEmpty())description.append(", ").append(info);
        if(!time.isEmpty())description.append(", ").append(time);
        count=queue.size()-1;
        numberLeft=330;
        if(count>0)description.append(". ").append(more);
        for(int i=0;i<count;i++){
            PlexClient.Film next=queue.get(i+1);
            font(Ui.medium,24,secondary);
            numbers[i]=fit(CinemaHomeView.episodeCoordinates(next.episodeLabel),204);
            font(Ui.medium,28,VelaTheme.WHITE);
            names[i]=fit(next.title,480);
            numberLeft=Math.max(numberLeft,paint.measureText(names[i])+36);
            description.append(", ").append(next.title).append(' ').append(numbers[i]);
        }
        invalidate();
        return description.toString();
    }

    void logo(Bitmap value){
        logo=value;
        // Match Home's title height. Keep a wide logo in proportion without
        // requesting a second, larger decode for a temporary preview.
        float factor=Math.min(620f/value.getWidth(),286f/value.getHeight());
        float height=value.getHeight()*factor;
        float top=112+(286-height)*.42f;
        logoBounds.set(0,top,value.getWidth()*factor,top+height);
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
        heading.draw(canvas);
        canvas.save();
        canvas.translate(4,count==0?70:0);
        float bottom;
        if(logo!=null){
            paint.setColor(VelaTheme.WHITE);
            canvas.drawBitmap(logo,null,logoBounds,paint);
            bottom=logoBounds.bottom;
        }else{
            float top=112+(286-title.getHeight())*.42f;
            canvas.save();
            canvas.translate(0,top);
            title.draw(canvas);
            canvas.restore();
            bottom=top+title.getHeight();
        }
        float episode=bottom+72;
        font(Ui.displaySemibold,36,VelaTheme.WHITE);
        canvas.drawText(detail,0,episode,paint);
        float timing=episode+(detail.isEmpty()?0:66);
        if(progress>0){
            paint.setColor(0x43F1F4F1);
            canvas.drawRoundRect(0,timing-13,barWidth,timing-6,4,4,paint);
            paint.setColor(accent);
            canvas.drawRoundRect(0,timing-13,barWidth*progress,timing-6,4,4,paint);
        }
        font(Ui.medium,26,VelaTheme.WHITE);
        canvas.drawText(time,progress>0?barWidth+26:0,timing,paint);
        if(count>0){
            float pending=Math.max(540,timing+(progress>0||!time.isEmpty()?112:56));
            font(Ui.displaySemibold,25,secondary);
            canvas.drawText(more,0,pending,paint);
            for(int i=0;i<count;i++){
                float baseline=pending+58+i*56;
                font(Ui.medium,28,VelaTheme.WHITE);
                canvas.drawText(names[i],0,baseline,paint);
                font(Ui.medium,24,secondary);
                canvas.drawText(numbers[i],numberLeft,baseline,paint);
            }
        }
        canvas.restore();
    }
}
