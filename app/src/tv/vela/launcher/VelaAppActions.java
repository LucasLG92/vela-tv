package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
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

    private static void launch(Context context,Intent intent,Consumer<Intent> open){
        if(intent!=null)try{
            open.accept(intent);return;
        }catch(ActivityNotFoundException|SecurityException unavailable){}
        Toast.makeText(context,L10n.text("Could not open this option."),Toast.LENGTH_SHORT).show();
    }
}
