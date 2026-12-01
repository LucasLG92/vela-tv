package tv.vela.launcher;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ProviderInfo;
import android.provider.Settings;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Opens the TV's own connection controls from Settings, the Home widget or a remote binding. */
final class VelaConnectionSettings {
    static final String BLUETOOTH="bluetooth", WIFI="wifi";
    static final List<String> TARGETS=Collections.unmodifiableList(Arrays.asList(BLUETOOTH,WIFI));
    private static final String TV_SETTINGS="com.android.tv.settings";
    private static final String ACCESSORIES_PROVIDER=TV_SETTINGS+".accessories.sliceprovider";
    private VelaConnectionSettings(){}

    static boolean isTarget(String id){return BLUETOOTH.equals(id)||WIFI.equals(id);}
    static String label(String id){return L10n.text(BLUETOOTH.equals(id)?"Bluetooth accessories":"Wi-Fi settings");}
    static String description(String id){
        return L10n.text(BLUETOOTH.equals(id)?"Manage paired headphones, speakers and remotes.":"Choose a network in the TV’s connection settings.");
    }

    static void open(Context context,String target){
        if(!isTarget(target))return;
        if(VelaSessions.blocked(context)){
            if(context instanceof VelaHub.Owner)((VelaHub.Owner)context).tools(4);
            else toast(context,"Protected settings");
            return;
        }
        boolean bluetooth=BLUETOOTH.equals(target);
        String[] actions=bluetooth
                ?new String[]{Settings.ACTION_BLUETOOTH_SETTINGS,"com.android.tv.settings.CONNECTED_DEVICES"}
                :new String[]{Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_WIRELESS_SETTINGS};
        for(String action:actions)if(launch(context,new Intent(action)))return;
        if(bluetooth){
            PackageManager pm=context.getPackageManager();
            ProviderInfo provider=pm.resolveContentProvider(ACCESSORIES_PROVIDER,PackageManager.MATCH_SYSTEM_ONLY);
            if(provider!=null && TV_SETTINGS.equals(provider.packageName)){
                Intent panel=new Intent("android.settings.SLICE_SETTINGS").setPackage(TV_SETTINGS);
                panel.putExtra("slice_uri","content://"+ACCESSORIES_PROVIDER+"/general");
                if(launch(context,panel))return;
            }
            if(!pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
                    && !pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)){
                toast(context,"This TV does not report Bluetooth support.");
                return;
            }
        }
        if(launch(context,new Intent(Settings.ACTION_SETTINGS))){
            toast(context,bluetooth?"In TV settings, open Remotes & accessories.":"In TV settings, open Network & Internet.");
        }else toast(context,"Could not open this option.");
    }

    private static boolean launch(Context context,Intent request){
        PackageManager pm=context.getPackageManager();
        int flags=PackageManager.MATCH_DEFAULT_ONLY|PackageManager.MATCH_SYSTEM_ONLY;
        for(ResolveInfo match:pm.queryIntentActivities(request,flags)){
            ActivityInfo info=match.activityInfo;
            if(info==null||!info.exported)continue;
            Intent intent=new Intent(request).setClassName(info.packageName,info.name);
            try{
                context.startActivity(intent);
                return true;
            }catch(ActivityNotFoundException|SecurityException unavailable){
                // A vendor may restrict an exported activity or remove it during an update.
            }
        }
        return false;
    }

    private static void toast(Context context,String text){
        Toast.makeText(context,L10n.text(text),Toast.LENGTH_LONG).show();
    }
}
