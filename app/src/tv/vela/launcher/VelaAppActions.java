package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.Collator;
import java.text.DateFormat;
import java.util.Date;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Actions shared by the Full and Lite app libraries. */
final class VelaAppActions {
    private VelaAppActions() {}

    static void details(Context context,String pkg,Consumer<Intent> open){
        Intent intent=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",pkg,null));
        launch(context,intent,open);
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
        if(rows.length==0)chooser.setMessage(L10n.text("Apps you open from Vela appear here."));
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
        chooser.show();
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
        for(LiteCatalog.App app:catalogue){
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
