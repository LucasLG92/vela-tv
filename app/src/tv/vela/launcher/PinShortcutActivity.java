package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Bundle;
import android.os.Process;
import android.widget.Toast;

/** Receives Android's user-confirmed pin flow when Vela is the default Home. */
public final class PinShortcutActivity extends Activity {
    private AlertDialog dialog;
    private String profile="";
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Ui.init(this);
        if(!LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT.equals(getIntent().getAction())){finish();return;}
        try{
            LauncherApps apps=getSystemService(LauncherApps.class);
            LauncherApps.PinItemRequest request=apps.getPinItemRequest(getIntent());
            if(request==null||request.getRequestType()!=LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT
                    ||!request.isValid()){finish();return;}
            ShortcutInfo info=request.getShortcutInfo();
            if(info==null||!Process.myUserHandle().equals(info.getUserHandle())){finish();return;}
            profile=saved==null?VelaWorkspace.active(this):saved.getString("profile","");
            if(!VelaWorkspace.active(this).equals(profile)||VelaSessions.blocked(this)){
                notice("Unlock your profile before adding a shortcut.");return;
            }
            VelaWidgets.State state=VelaWidgets.read(this);
            if(!state.has("shortcut")&&state.items.size()>=VelaWidgets.LIMIT){
                notice("Hide a widget before adding another.");return;
            }
            VelaPinnedShortcut previous=VelaPinnedShortcut.read(this);
            String message=VelaPinnedShortcut.label(info)+"\n"+info.getPackage()+"\n\n"
                    +L10n.text("Profiles · ")+VelaWorkspace.profiles(this).get(profile);
            if(state.has("shortcut"))message+="\n"+L10n.text("Replaces")+" · "+VelaWidgets.target(this,state.shortcut);
            if(previous!=null&&(!state.has("shortcut")||!VelaPinnedShortcut.TARGET.equals(state.shortcut)))
                message+="\n"+L10n.text("Pinned shortcut")+" · "+previous.display(previous.resolve(this));
            dialog=new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert).setTitle(L10n.text("Quick access")).setMessage(message)
                    .setNegativeButton(L10n.text("Cancel"),(d,w)->finish())
                    .setPositiveButton(L10n.text("Add to Home"),(d,w)->{
                        boolean accepted=false;
                        try{
                            VelaWidgets.State now=VelaWidgets.read(this);
                            VelaPinnedShortcut current=VelaPinnedShortcut.read(this);
                            if(now.shortcut.equals(state.shortcut)&&now.has("shortcut")==state.has("shortcut")
                                    &&(previous==null?current==null:previous.matches(current)))
                                accepted=VelaPinnedShortcut.accept(this,request,info,profile);
                        }
                        catch(RuntimeException expired){/* The publisher or launcher role may have changed. */}
                        Toast.makeText(this,L10n.text(accepted?"Shortcut saved.":"Shortcut unavailable"),Toast.LENGTH_SHORT).show();
                        if(accepted)setResult(RESULT_OK);
                        finish();
                    }).setOnCancelListener(d->finish()).show();
        }catch(RuntimeException invalid){finish();}
    }
    private void notice(String key){
        dialog=new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert).setTitle(L10n.text("Quick access")).setMessage(L10n.text(key))
                .setPositiveButton(L10n.text("Close"),(d,w)->finish()).setOnCancelListener(d->finish()).show();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("profile",profile);
    }
    @Override protected void onDestroy(){if(dialog!=null)dialog.dismiss();super.onDestroy();}
}
