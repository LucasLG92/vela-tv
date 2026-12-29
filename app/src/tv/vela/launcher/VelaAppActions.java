package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.Collator;
import java.text.DateFormat;
import java.util.Date;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.function.Consumer;

/** Actions shared by the Full and Lite app libraries. */
final class VelaAppActions {
    private VelaAppActions() {}

    /** Draw both app drawers with the same mask, keeping legacy icons in proportion. */
    static Bitmap renderIcon(Drawable original,int size){
        Bitmap bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(bitmap);
            Path mask=new Path();
            mask.addRoundRect(new RectF(0,0,size,size),size*.224f,size*.224f,Path.Direction.CW);
            canvas.clipPath(mask);
            if(original instanceof AdaptiveIconDrawable){
                AdaptiveIconDrawable icon=(AdaptiveIconDrawable)original;
                int inset=size/4;
                for(Drawable layer:new Drawable[]{icon.getBackground(),icon.getForeground()}){
                    if(layer==null)continue;
                    layer.setBounds(-inset,-inset,size+inset,size+inset);
                    layer.draw(canvas);
                }
            }else{
                int width=Math.max(1,original.getIntrinsicWidth()),height=Math.max(1,original.getIntrinsicHeight());
                float scale=size/(float)Math.max(width,height);
                int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
                original.setBounds((size-w)/2,(size-h)/2,(size+w)/2,(size+h)/2);
                original.draw(canvas);
            }
            return bitmap;
        }catch(RuntimeException invalid){
            bitmap.recycle();
            return null;
        }
    }

    /** Remember the intended slot when a short last row/page clamps the selection. */
    static final class GridCursor {
        static final int COLUMNS=6;
        private int clipped=-1,desired=-1;

        void clear(){clipped=desired=-1;}
        int pageDirection(int key){
            if(key==KeyEvent.KEYCODE_PAGE_DOWN||key==KeyEvent.KEYCODE_CHANNEL_UP)return 1;
            if(key==KeyEvent.KEYCODE_PAGE_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN)return -1;
            return 0;
        }
        int move(int position,int total,int rows,int direction){
            int span=rows*COLUMNS;
            int start=(position/span+direction)*span;
            if(start<0||start>=total)return position;
            int slot=(position==clipped?desired:position)%span;
            int target=Math.min(start+slot,total-1);
            if(target==start+slot)clear();
            else {clipped=target;desired=slot;}
            return target;
        }
    }

    /** One toolbar behind the existing controls. They keep their focus and accessibility order. */
    static void toolbarSurface(FrameLayout parent){
        View strip=new View(parent.getContext());
        android.graphics.drawable.GradientDrawable surface=VelaTheme.shape(0x10F7F8F5,38);
        surface.setStroke(1,VelaTheme.LINE);
        strip.setBackground(surface);
        FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(1166,76);
        bounds.leftMargin=82;bounds.topMargin=8;
        parent.addView(strip,bounds);
        View divider=new View(parent.getContext());
        divider.setBackgroundColor(0x35FFFFFF);
        FrameLayout.LayoutParams line=new FrameLayout.LayoutParams(2,30);
        line.leftMargin=208;line.topMargin=31;
        parent.addView(divider,line);
    }

    static void toolbarAction(TextView button,VelaTheme.Mark mark){
        VelaTheme.toolbar(button,mark);
        button.setPadding(18,0,18,0);
    }

    static void formatCaption(TextView label){
        label.setGravity(android.view.Gravity.CENTER);
        label.setSingleLine(true);
        label.setHorizontallyScrolling(false);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(16,0,16,0);
    }

    // A filled caption stays visible even when the icon itself is entirely white.
    static void focusApp(FrameLayout icon,TextView label,boolean focused,android.graphics.drawable.Drawable shade){
        int accent=focused?VelaReading.accent(icon.getContext()):0;
        VelaFocus.card(icon,focused);
        icon.setForeground(focused?VelaTheme.appFocus(accent):shade);
        label.setTypeface(focused?Ui.displaySemibold:Ui.medium);
        label.setBackground(focused?VelaTheme.pill(true,accent):null);
        label.setTextColor(focused?VelaTheme.INK:VelaTheme.SECONDARY);
    }

    static CharSequence appHint(){
        String hint=L10n.text("OK · Open app     Hold OK · App info");
        android.text.SpannableString text=new android.text.SpannableString(hint);
        for(int i=hint.indexOf("OK");i>=0;i=hint.indexOf("OK",i+2)){
            text.setSpan(new android.text.style.ForegroundColorSpan(VelaTheme.WHITE),i,i+2,0);
            text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),i,i+2,0);
        }
        return text;
    }

    static String countLabel(int count){
        return count+(count==1?L10n.text(" app"):L10n.text(" apps"));
    }

    static void details(Context context,String pkg,Consumer<Intent> open){
        Intent intent=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",pkg,null));
        launch(context,intent,open);
    }

    static void visibility(Activity owner,View anchor,Map<String,String> catalogue,Runnable changed){
        if(VelaSessions.blocked(owner)){
            if(owner instanceof VelaHub.Owner)((VelaHub.Owner)owner).tools(4);
            return;
        }
        if(catalogue==null){
            Toast.makeText(owner,L10n.text("Loading apps…"),Toast.LENGTH_SHORT).show();
            return;
        }
        String profile=VelaWorkspace.active(owner);
        Set<String> initial=VelaLayout.hiddenApps(owner);
        Map<String,String> titles=new HashMap<>(catalogue);
        // Keep choices from backups and disconnected devices editable before an app is reinstalled.
        for(String pkg:initial)if(!titles.containsKey(pkg))titles.put(pkg,pkg);
        List<String> packages=new ArrayList<>(titles.keySet());
        Collator order=Collator.getInstance(L10n.locale());
        packages.sort((a,b)->{
            int byTitle=order.compare(titles.get(a),titles.get(b));
            return byTitle!=0?byTitle:a.compareTo(b);
        });
        Map<String,Integer> counts=new HashMap<>();
        for(String name:titles.values())counts.put(name,counts.getOrDefault(name,0)+1);
        String[] labels=new String[packages.size()];
        boolean[] checked=new boolean[packages.size()];
        for(int i=0;i<packages.size();i++){
            String pkg=packages.get(i),name=titles.get(pkg);
            labels[i]=counts.get(name)>1?name+" · "+pkg:name;
            checked[i]=!initial.contains(pkg);
        }
        AlertDialog.Builder builder=new AlertDialog.Builder(owner).setTitle(L10n.text("Visible apps"))
                .setNegativeButton(L10n.text("Cancel"),null);
        if(packages.isEmpty())builder.setMessage(L10n.text("No apps available."));
        else builder.setMultiChoiceItems(labels,checked,(d,i,value)->checked[i]=value)
                .setPositiveButton(L10n.text("Save"),null);
        AlertDialog dialog=builder.create();
        View.OnAttachStateChangeListener lifetime=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){}
            public void onViewDetachedFromWindow(View v){dialog.dismiss();}
        };
        dialog.setOnDismissListener(d->anchor.removeOnAttachStateChangeListener(lifetime));
        anchor.addOnAttachStateChangeListener(lifetime);
        dialog.show();
        if(packages.isEmpty())return;
        Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ListView list=dialog.getListView();
        // Android's dialog adapter applies checkmarks lazily when it binds each row.
        // Initialise the selection model too, including apps below the visible window.
        for(int i=0;i<checked.length;i++)if(checked[i])list.setItemChecked(i,true);
        list.setOnKeyListener((v,key,event)->{
            if(key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN)save.requestFocus();
            return true;
        });
        save.setOnClickListener(v->{
            synchronized(VelaWorkspace.class){
                if(!profile.equals(VelaWorkspace.active(owner))||VelaSessions.blocked(owner)){dialog.dismiss();return;}
                Set<String> next=VelaLayout.hiddenApps(owner);
                for(int i=0;i<packages.size();i++){
                    String pkg=packages.get(i);
                    boolean wasVisible=!initial.contains(pkg);
                    if(checked[i]==wasVisible)continue;
                    if(checked[i])next.remove(pkg);else next.add(pkg);
                }
                try{VelaLayout.setHiddenApps(owner,next);}
                catch(Exception failure){
                    Toast.makeText(owner,L10n.text(next.size()>256?"Up to 256 apps can be hidden.":"Could not save the change."),Toast.LENGTH_LONG).show();
                    return;
                }
            }
            dialog.dismiss();changed.run();
        });
    }

    static void recent(Activity owner,Consumer<Intent> open,Runnable cleared){
        String profile=VelaWorkspace.active(owner);
        List<String> history=VelaRecentActivity.apps(owner);
        List<String> packages=new ArrayList<>(),labels=new ArrayList<>();
        PackageManager pm=owner.getPackageManager();
        for(String pkg:history){
            if(VelaRecentActivity.appIntent(owner,pkg)==null)continue;
            try{
                CharSequence name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0));
                packages.add(pkg);labels.add(name==null?pkg:name.toString());
            }catch(PackageManager.NameNotFoundException removed){}
        }
        CharSequence[] rows=new CharSequence[labels.size()];
        for(int i=0;i<rows.length;i++){
            String label=labels.get(i);
            rows[i]=labels.indexOf(label)==labels.lastIndexOf(label)?label:label+" · "+packages.get(i);
        }
        AlertDialog.Builder chooser=new AlertDialog.Builder(owner)
                .setTitle(L10n.text("Recent apps")).setNegativeButton(L10n.text("Close"),null);
        if(rows.length==0)chooser.setMessage(L10n.text(history.isEmpty()
                ?"Apps you open from Vela appear here.":"Your recent apps are no longer available on this TV."));
        else chooser.setItems(rows,(dialog,which)->{
            if(profile.equals(VelaWorkspace.active(owner)))
                launch(owner,VelaRecentActivity.appIntent(owner,packages.get(which)),open);
        });
        if(!history.isEmpty())chooser.setNeutralButton(L10n.text("Clear recent apps"),(dialog,which)->{
            if(profile.equals(VelaWorkspace.active(owner))){
                VelaRecentActivity.clearApps(owner);
                cleared.run();
            }
        });
        AlertDialog dialog=chooser.show();
        Button close=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if(rows.length==0){
            close.setFocusedByDefault(true);
            close.post(()->{if(dialog.isShowing())close.requestFocus();});
        }else{
            ListView list=dialog.getListView();
            list.setNextFocusDownId(close.getId());
            close.setNextFocusUpId(list.getId());
        }
    }

    static final class Installed {
        final LiteCatalog.App app;
        final long firstInstallTime;
        Installed(LiteCatalog.App app,long firstInstallTime){
            this.app=app;this.firstInstallTime=firstInstallTime;
        }
    }

    static List<Installed> newest(Context context,List<LiteCatalog.App> catalogue){
        List<Installed> matches=new ArrayList<>();
        PackageManager pm=context.getPackageManager();
        Set<String> hidden=VelaLayout.hiddenApps(context);
        for(LiteCatalog.App app:catalogue){
            if(hidden.contains(app.key))continue;
            if(Thread.currentThread().isInterrupted())return Collections.emptyList();
            try{
                PackageInfo info=pm.getPackageInfo(app.component.getPackageName(),0);
                if(info.applicationInfo==null||info.firstInstallTime<=0)continue;
                int system=ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
                if((info.applicationInfo.flags&system)==0)matches.add(new Installed(app,info.firstInstallTime));
            }catch(PackageManager.NameNotFoundException|SecurityException unavailable){
                // A package can disappear while the launcher is open.
            }
        }
        Collator names=Collator.getInstance(L10n.locale());
        matches.sort((a,b)->{
            int time=Long.compare(b.firstInstallTime,a.firstInstallTime);
            if(time!=0)return time;
            int title=names.compare(a.app.title,b.app.title);
            return title!=0?title:a.app.key.compareTo(b.app.key);
        });
        return new ArrayList<>(matches.subList(0,Math.min(12,matches.size())));
    }

    static void installed(Activity owner,View anchor,Consumer<Intent> open){
        String profile=VelaWorkspace.active(owner);
        LinearLayout body=new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView hint=new TextView(owner);
        hint.setText(L10n.text("OK · Open app     Hold OK · App info"));
        hint.setVisibility(View.GONE);
        body.addView(hint);
        FrameLayout results=new FrameLayout(owner);
        body.addView(results,new LinearLayout.LayoutParams(-1,-2));
        TextView message=new TextView(owner);
        int inset=Math.round(24*owner.getResources().getDisplayMetrics().density);
        message.setPadding(inset,inset,inset,inset);
        hint.setPadding(inset,inset/2,inset,inset/2);
        message.setText(L10n.text("Loading apps…"));
        ListView list=new ListView(owner);
        results.addView(list,new FrameLayout.LayoutParams(-1,-2));
        results.addView(message,new FrameLayout.LayoutParams(-1,-2));
        list.setEmptyView(message);
        AlertDialog dialog=new AlertDialog.Builder(owner).setTitle(L10n.text("Recently installed"))
                .setView(body).setNegativeButton(L10n.text("Close"),null).create();
        Context context=owner.getApplicationContext();
        Thread loader=new Thread(()->{
            List<Installed> rows;
            try{rows=newest(context,LiteCatalog.apps(context));}
            catch(RuntimeException unavailable){
                owner.runOnUiThread(()->{if(dialog.isShowing())message.setText(L10n.text("Could not load apps."));});
                return;
            }
            if(Thread.currentThread().isInterrupted())return;
            owner.runOnUiThread(()->{
                if(!dialog.isShowing()||!profile.equals(VelaWorkspace.active(owner)))return;
                message.setText(L10n.text("Apps you install on this TV appear here."));
                if(rows.isEmpty())return;
                hint.setVisibility(View.VISIBLE);
                DateFormat date=DateFormat.getDateInstance(DateFormat.MEDIUM,L10n.locale());
                List<String> names=new ArrayList<>();
                for(Installed row:rows)names.add(row.app.title);
                list.setAdapter(new ArrayAdapter<Installed>(owner,android.R.layout.simple_list_item_2,android.R.id.text1,rows){
                    @Override public View getView(int position,View reused,ViewGroup parent){
                        View row=reused==null?owner.getLayoutInflater().inflate(android.R.layout.simple_list_item_2,parent,false):reused;
                        Installed item=getItem(position);
                        String name=item.app.title;
                        if(names.indexOf(name)!=names.lastIndexOf(name))name+=" · "+item.app.key;
                        ((TextView)row.findViewById(android.R.id.text1)).setText(name);
                        ((TextView)row.findViewById(android.R.id.text2)).setText(date.format(new Date(item.firstInstallTime)));
                        return row;
                    }
                });
                list.setOnItemClickListener((parent,view,position,id)->{
                    dialog.dismiss();
                    if(profile.equals(VelaWorkspace.active(owner)))
                        launch(owner,VelaRecentActivity.appIntent(owner,rows.get(position).app.key),open);
                });
                list.setOnItemLongClickListener((parent,view,position,id)->{
                    dialog.dismiss();
                    if(profile.equals(VelaWorkspace.active(owner)))details(owner,rows.get(position).app.key,open);
                    return true;
                });
                list.requestFocus();
            });
        },"vela-recent-installs");
        View.OnAttachStateChangeListener lifetime=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){}
            public void onViewDetachedFromWindow(View view){dialog.dismiss();}
        };
        dialog.setOnDismissListener(ignored->{loader.interrupt();anchor.removeOnAttachStateChangeListener(lifetime);});
        anchor.addOnAttachStateChangeListener(lifetime);
        dialog.show();
        loader.start();
    }

    private static void launch(Context context,Intent intent,Consumer<Intent> open){
        if(intent!=null)try{
            open.accept(intent);return;
        }catch(ActivityNotFoundException|SecurityException unavailable){}
        Toast.makeText(context,L10n.text("Could not open this option."),Toast.LENGTH_SHORT).show();
    }
}
