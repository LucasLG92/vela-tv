package tv.vela.launcher;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.util.*;

/** One passive canvas behind the expanded rail. No player, focus targets or bitmap copies. */
final class VelaRailScene extends View {
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds=new RectF();
    private final Shader shade=new LinearGradient(240,0,1800,0,
            new int[]{0xff090a0d,0xda090a0d,0x10090a0d},new float[]{0,.34f,1}, Shader.TileMode.CLAMP);
    private final Shader floor=new LinearGradient(0,420,0,1080,0,0xf6090a0d, Shader.TileMode.CLAMP);
    private final int accent;
    private final Shader glow;
    private final float scale;
    private String label="",title="",detail="",meta="";
    private String[] rows={};
    private Drawable icon;
    private boolean library;
    private final Bitmap[] frames=new Bitmap[5];
    private final String[] titles=new String[5];
    private final Path clip=new Path();
    private Bitmap logo;
    void logo(Bitmap b){logo=b;invalidate();}
    void frame(int i,Bitmap b){frames[i]=b;invalidate();}
    void collection(String name,List<PlexClient.Film> top){
        library=true;label=name;
        rows=new String[Math.min(top.size(),3)];
        for(int i=0;i<rows.length;i++){
            PlexClient.Film f=top.get(i);
            rows[i]=f.provider+"   ·   "+f.title;
        }
        invalidate();
    }
    private Bitmap art;
    private int count,position;
    private static final int X=VelaNavigation.LEFT+VelaNavigation.DRAWER+96;

    VelaRailScene(Context context){
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        accent=VelaTheme.cue(Appearance.accent(context));
        scale=VelaReading.scale(context);
        glow=new RadialGradient(1450,450,970,VelaTheme.tint(accent,51),0,Shader.TileMode.CLAMP);
    }

    static List<PlexClient.Film> latest(List<PlexClient.Film> films,int index){
        List<PlexClient.Film> result=new ArrayList<>(6);
        for(PlexClient.Film f:films){
            if(f.tvSource||f.nextEpisode||f.continuing||TextUtils.isEmpty(f.title))continue;
            boolean movie="movie".equals(f.type);
            if(!movie&&!"show".equals(f.type)&&!"series".equals(f.type)&&!"episode".equals(f.type))continue;
            if(index==1&&!movie||index==2&&movie)continue;
            int slot=0;
            while(slot<result.size()&&result.get(slot).addedAtMs>=f.addedAtMs)slot++;
            if(slot>=5)continue;
            int old=0;
            while(old<result.size()){
                PlexClient.Film other=result.get(old);
                if(other.title.equalsIgnoreCase(f.title)&&Objects.equals(other.provider,f.provider))break;
                old++;
            }
            if(old<slot)continue;
            if(old<result.size())result.remove(old);
            result.add(slot,f);
            if(result.size()>5)result.remove(5);
        }
        return result;
    }

    void feature(String name,List<PlexClient.Film> top,int slide,int total){
        PlexClient.Film film=top.get(slide);
        logo=art=null;
        for(int i=0;i<total;i++)titles[i]=top.get(i).title;
        label=name+"    /    "+Ui.tr("Adicionados recentemente","Recently added","Últimas subidas");
        title=film.title;
        String info=CinemaHomeView.previewMetadata(film);
        meta=TextUtils.isEmpty(film.provider)?info:film.provider+(info.isEmpty()?"":"   ·   "+info);
        detail=film.summary==null?"":film.summary.trim();
        position=slide;count=total;
        setVisibility(VISIBLE);invalidate();
    }
    void panel(String name,String text,Drawable symbol,boolean pinned){
        clear();
        label=pinned?L10n.text("All Apps"):name;
        title=pinned?name:"";
        if(!text.isEmpty())rows=text.split("\n",3);
        if(symbol!=null&&symbol.getConstantState()!=null)
            icon=symbol.getConstantState().newDrawable(getResources()).mutate();
        setVisibility(VISIBLE);invalidate();
    }
    void artwork(Bitmap value){art=value;invalidate();}
    void clear(){
        art=null;icon=null;position=count=0;library=false;logo=null;Arrays.fill(frames,null);Arrays.fill(titles,null);rows=new String[0];
        title=label=meta=detail="";
        setVisibility(GONE);
    }
    private void text(Canvas c,String s,float x,float y,float width,float size,int color,Typeface face){
        paint.setColor(color);paint.setTypeface(face);paint.setTextSize(size);
        c.drawText(TextUtils.ellipsize(s,paint,width,TextUtils.TruncateAt.END).toString(),x,y,paint);
    }
    private int lines(Canvas c,String s,float y,int width,float size,int limit,int color,Typeface face){
        if(s.isEmpty())return 0;
        paint.setColor(color);paint.setTypeface(face);paint.setTextSize(size);
        android.text.StaticLayout block=android.text.StaticLayout.Builder.obtain(s,0,s.length(),paint,width)
                .setIncludePad(false).setMaxLines(limit).setEllipsize(TextUtils.TruncateAt.END).build();
        c.save();c.translate(X,y);block.draw(c);c.restore();return block.getHeight();
    }
    private void layer(Canvas c,Shader shader){
        paint.setColor(Color.WHITE);paint.setShader(shader);c.drawRect(0,0,1920,1080,paint);paint.setShader(null);
    }
    private void strip(Canvas c){
        for(int i=0;i<count;i++){
            boolean current=i==position;
            int x=X+280*i,y=current?745:758;
            bounds.set(x,y,x+260,y+146);
            clip.reset();clip.addRoundRect(bounds,18,18,Path.Direction.CW);
            c.save();c.clipPath(clip);
            c.drawColor(0x302a2a30);
            Bitmap b=frames[i];
            if(b!=null&&!b.isRecycled()){
                float z=Math.max(260f/b.getWidth(),146f/b.getHeight());
                c.translate(x+130,y+73);c.scale(z,z);paint.setAlpha(current?255:154);
                c.drawBitmap(b,-b.getWidth()/2f,-b.getHeight()/2f,paint);
            }else text(c,"0"+(i+1),x+102,y+90,96,44,0x88ffffff,Ui.medium);
            c.restore();
            if(current){paint.setColor(accent);c.drawRoundRect(x,y+155,x+260,y+160,3,3,paint);}
            text(c,titles[i],x,952,260,22*scale,current?Color.WHITE:VelaTheme.SECONDARY,Ui.medium);
        }
    }
    @Override protected void onDraw(Canvas c){
        c.drawColor(VelaTheme.BACKGROUND);
        layer(c,glow);
        if(art!=null&&!art.isRecycled()){
            float ratio=Math.max(1580f/art.getWidth(),1080f/art.getHeight());
            float w=art.getWidth()*ratio,h=art.getHeight()*ratio;
            float left=1130-w/2,top=(1080-h)*.22f;
            bounds.set(left,top,left+w,top+h);
            c.drawBitmap(art,null,bounds,paint);
            layer(c,shade);layer(c,floor);
        }
        if(count>0&&!library){
            text(c,label.toUpperCase(Ui.locale()),X,236,1040,24*scale,accent,Ui.displaySemibold);
            int base=504;
            if(logo!=null&&logo.getWidth()>0){
                float fit=Math.min(685f/logo.getWidth(),174f/logo.getHeight());
                bounds.set(X,450-fit*logo.getHeight(),X+fit*logo.getWidth(),450);
                c.drawBitmap(logo,null,bounds,paint);
            }else{
                base=334+lines(c,title,282,960,82,2,Color.WHITE,Ui.displaySemibold);
            }
            text(c,meta,X,base,910,28*scale,Color.WHITE,Ui.medium);
            lines(c,detail,base+32,842,26*scale,scale>1.10f?2:3,VelaTheme.SECONDARY,Ui.medium);
            if(count>1)strip(c);
            return;
        }
        if(icon!=null){
            int w=Math.max(1,icon.getIntrinsicWidth()),h=Math.max(1,icon.getIntrinsicHeight());
            float ratio=Math.min(274f/w,206f/h);
            int dx=Math.round(w*ratio/2),dy=Math.round(h*ratio/2);
            icon.setBounds(1510-dx,510-dy,1510+dx,510+dy);icon.draw(c);
        }
        boolean pin=!library&&!title.isEmpty();
        text(c,pin?label.toUpperCase(Ui.locale()):label,X,pin?356:360,855,pin?25*scale:66,pin?accent:Color.WHITE,Ui.displaySemibold);
        if(pin)text(c,title,X,455,865,70,Color.WHITE,Ui.displaySemibold);
        int y=pin?550:440;
        for(int i=0;i<rows.length;i++){
            String row=rows[i];
            int start=X;
            int cut=row.indexOf("   ·   ");
            if(cut>0&&!pin){
                text(c,row.substring(0,cut),start,y,845,25*scale,accent,Ui.medium);
                text(c,row.substring(cut+7),start,y+48,845,33*scale,Color.WHITE,Ui.displaySemibold);
            }else text(c,row,start,y,860,30*scale,Color.WHITE,Ui.medium);
            if(!pin){paint.setColor(0x24ffffff);c.drawRect(start,y+76,start+812,y+79,paint);
            }
            y+=pin?60:132;
        }
    }
}
