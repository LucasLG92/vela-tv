package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Profile-local HDMI controls shared by the device browser and appearance settings. */
final class VelaHdmiPorts {
    private VelaHdmiPorts(){}

    private static boolean editable(Activity owner,String profile){
        if(!profile.equals(VelaWorkspace.active(owner)))return false;
        if(!VelaSessions.blocked(owner))return true;
        if(owner instanceof VelaHub.Owner)((VelaHub.Owner)owner).tools(4);
        return false;
    }

    static void actions(Activity owner,LinearLayout list,TvInputs.Entry entry,Runnable refresh){
        String profile=VelaWorkspace.active(owner);
        addAction(list,"Rename input",()->{
            if(!editable(owner,profile))return;
            EditText name=new EditText(owner);
            name.setSingleLine();name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
            name.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            name.setHint(entry.port);name.setContentDescription(L10n.text("Input name"));
            name.setText(TvInputs.alias(owner,entry.key));name.setSelectAllOnFocus(true);
            new AlertDialog.Builder(owner).setTitle(entry.port+" · "+L10n.text("Rename input")).setView(name)
                    .setPositiveButton(L10n.text("Save"),(dialog,which)->rename(owner,profile,entry.key,name,true,refresh))
                    .setNeutralButton(L10n.text("Automatic"),(dialog,which)->rename(owner,profile,entry.key,name,false,refresh))
                    .setNegativeButton(L10n.text("Cancel"),null).show();
        });
        addAction(list,"Hide input",()->{
            if(editable(owner,profile)){
                TvInputs.setHidden(owner,entry.key,true);refresh.run();
            }
        });
    }

    private static void rename(Activity owner,String profile,String key,EditText field,boolean keepName,Runnable refresh){
        InputMethodManager keyboard=owner.getSystemService(InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(field.getWindowToken(),0);
        if(editable(owner,profile)){
            TvInputs.rename(owner,key,keepName?field.getText().toString():"");
            refresh.run();
        }
    }

    private static void addAction(LinearLayout list,String label,Runnable action){
        Context c=list.getContext();
        TextView button=new TextView(c);
        button.setText(L10n.text(label));button.setTypeface(Ui.medium);VelaReading.textSize(button,24);
        button.setPadding(28,0,28,0);button.setGravity(Gravity.CENTER_VERTICAL);
        button.setFocusable(true);button.setFocusableInTouchMode(true);button.setDefaultFocusHighlightEnabled(false);
        int accent=VelaReading.accent(c);
        button.setBackground(VelaTheme.row(false,accent));button.setTextColor(VelaTheme.WHITE);
        button.setOnFocusChangeListener((v,focused)->{
            button.setBackground(VelaTheme.row(focused,accent));
            button.setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
        });
        button.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,76);params.bottomMargin=12;
        list.addView(button,params);
    }

    static void manage(Activity owner,List<TvInputs.Entry> ports,Runnable refresh){
        String profile=VelaWorkspace.active(owner);
        if(!editable(owner,profile))return;
        AlertDialog.Builder dialog=new AlertDialog.Builder(owner).setTitle(L10n.text("Manage HDMI inputs"))
                .setNegativeButton(L10n.text("Cancel"),null);
        List<String> hiddenKeys=new ArrayList<>();
        SharedPreferences prefs=TvInputs.prefs(owner);
        for(String key:prefs.getAll().keySet())if(key.startsWith("hidden_"))hiddenKeys.add(key);
        if(!hiddenKeys.isEmpty())dialog.setNeutralButton(L10n.text("Show all inputs"),(d,which)->{
            if(!editable(owner,profile))return;
            SharedPreferences.Editor edit=prefs.edit();for(String key:hiddenKeys)edit.remove(key);
            edit.apply();refresh.run();
        });
        if(ports.isEmpty()){
            dialog.setMessage(L10n.text("No HDMI inputs reported by this TV."));
        }else{
            String[] labels=new String[ports.size()];
            boolean[] initial=new boolean[ports.size()];
            for(int i=0;i<ports.size();i++){
                TvInputs.Entry entry=ports.get(i);
                labels[i]=entry.port.equals(entry.title)?entry.port:entry.port+" · "+entry.title;
                initial[i]=!TvInputs.hidden(owner,entry.key);
            }
            boolean[] selected=initial.clone();
            dialog.setMultiChoiceItems(labels,selected,(d,which,checked)->selected[which]=checked)
                    .setPositiveButton(L10n.text("Save"),(d,which)->{
                        if(!editable(owner,profile))return;
                        SharedPreferences.Editor edit=prefs.edit();
                        for(int i=0;i<ports.size();i++)if(initial[i]!=selected[i])TvInputs.setHidden(edit,ports.get(i).key,!selected[i]);
                        edit.apply();refresh.run();
                    });
        }
        dialog.show();
    }
}
