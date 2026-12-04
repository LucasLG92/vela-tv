package tv.vela.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.*;
import java.util.*;

/** A profile-local draft and native controls for arranging Home. */
final class VelaHomeEditor extends FrameLayout {
    private static final String ADD_SECTION="@add-section";
    private final boolean lite;
    interface Host {void save(JSONObject draft)throws Exception;default void save(JSONObject draft,boolean remember)throws Exception{save(draft);}void cancel();void navigation();void focused();}
    final JSONObject draft;final ListView list;final TextView save,cancel;private final Activity activity;private final Host host;
    private final List<VelaLayout.Service> services;private final ArrayList<String> keys=new ArrayList<>();private final TextView[] tabs=new TextView[3];
    private final LinearLayout detail;private final TextView caption,state;private final BaseAdapter adapter;private View firstDetail;private int tab,index;private String grabbed="";private JSONArray beforeMove;private final TextView presets;private VelaHomePresets picker;private boolean remember;
    VelaHomeEditor(Activity a,JSONObject document,List<VelaLayout.Service> candidates,Host h){
        super(a);activity=a;lite=VelaEdition.lite(a);host=h;draft=document;services=new ArrayList<>(candidates.subList(0,Math.min(128,candidates.size())));setBackground(VelaTheme.canvas());
        TextView title=text(L10n.text("Your Home"),38,VelaTheme.WHITE);title.setTypeface(Ui.displaySemibold);put(this,title,50,20,1100,58);
        presets=button(L10n.text("Home layouts"),this::choosePreset);put(this,presets,1250,20,490,62);
        caption=text(L10n.text("Choose what belongs on your Home. Each profile keeps its own layout."),21,VelaTheme.SECONDARY);put(this,caption,50,86,1650,56);
        for(int i=0;i<3;i++){final int at=i;tabs[i]=button(L10n.text(new String[]{"Sections","Continue watching services","Appearance"}[i]),()->tab(at));put(this,tabs[i],50+i*550,152,530,58);}
        if(VelaEdition.lite(a)){tabs[1].setVisibility(GONE);tabs[2].setVisibility(GONE);tabs[0].getLayoutParams().width=1690;}
        list=new ListView(a);list.setFocusable(true);list.setFocusableInTouchMode(true);list.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);list.setId(View.generateViewId());list.setDivider(null);list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setVerticalScrollBarEnabled(false);list.setOverScrollMode(OVER_SCROLL_NEVER);list.setCacheColorHint(Color.TRANSPARENT);put(this,list,50,236,576,526);
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setVerticalFadingEdgeEnabled(true);scroll.setFadingEdgeLength(24);scroll.setOverScrollMode(OVER_SCROLL_NEVER);detail=new LinearLayout(a);detail.setOrientation(LinearLayout.VERTICAL);detail.setPadding(24,12,24,24);scroll.addView(detail,new ScrollView.LayoutParams(-1,-2));scroll.setBackground(VelaTheme.panel());put(this,scroll,654,236,1086,526);
        adapter=new BaseAdapter(){
            public int getCount(){return keys.size();}
            public Object getItem(int p){return keys.get(p);}
            public long getItemId(int p){return keys.get(p).hashCode();}
            public View getView(int p,View recycled,ViewGroup parent){
                TextView v=recycled instanceof TextView?(TextView)recycled:text("",22,VelaTheme.WHITE);
                v.setPadding(20,10,16,10);v.setLayoutParams(new AbsListView.LayoutParams(-1,90));v.setMaxLines(2);v.setEllipsize(TextUtils.TruncateAt.END);
                String key=keys.get(p),title,info="";
                if(ADD_SECTION.equals(key))title="＋  "+L10n.text("Add section");
                else if(tab==0){title=VelaLayout.title(draft,key);if(lite)info=L10n.text(visible(key)?"Visible":"Hidden");}
                else if(tab==1){title=service(key).title;info=L10n.text(selected(service(key))?"On":"Off");}
                else{title=L10n.text(key);info=appearanceValue(key);}
                v.setText(info.isEmpty()?title:title+"\n"+info);v.setContentDescription(v.getText());
                v.setTag(tab==2&&key.equals("Home library")?"@source":key);
                styleRow(v,key,list.hasFocus()&&list.getSelectedItemPosition()==p);
                return v;
            }
        };list.setAdapter(adapter);for(TextView tab:tabs)tab.setNextFocusDownId(list.getId());
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){index=position;paintRows();details();}public void onNothingSelected(AdapterView<?> p){}});
        list.setOnFocusChangeListener((v,f)->{paintRows();if(f)host.focused();});list.setOnItemClickListener((p,v,position,id)->{index=position;if(!grabbed.isEmpty()){grabbed="";beforeMove=null;state();adapter.notifyDataSetChanged();}else if(tab==1){toggleService(keys.get(index));}else{details();if(firstDetail!=null)firstDetail.requestFocus();}});
        list.setOnItemLongClickListener((p,v,position,id)->{
            if(tab!=0||ADD_SECTION.equals(keys.get(position)))return false;
            if(grabbed.isEmpty()){
                index=position;
                grabbed=keys.get(index);
                // move() replaces the array, so this retains even a partial or absent order.
                beforeMove=draft.optJSONArray("order");
                state();adapter.notifyDataSetChanged();
            }
            return true;
        });
        list.setOnKeyListener((v,key,event)->{
            if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(!grabbed.isEmpty()){
                if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
                    move(key==KeyEvent.KEYCODE_DPAD_UP?-1:1);return true;
                }
                if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_LEFT){host.navigation();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(firstDetail!=null)firstDetail.requestFocus();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_UP&&index==0){tabs[tab].requestFocus();return true;}
            return false;
        });
        state=text("",18,VelaTheme.SECONDARY);put(this,state,50,780,1650,40);save=button(L10n.text("Save layout"),()->{try{VelaLayout.validate(draft);host.save(draft,remember);}catch(Exception invalid){state.setText(L10n.text("Could not save the change."));}});cancel=button(L10n.text("Cancel"),h::cancel);put(this,save,50,840,1080,60);put(this,cancel,1150,840,590,60);list.setNextFocusDownId(save.getId());save.setNextFocusUpId(list.getId());cancel.setNextFocusUpId(list.getId());tab(0);
        tabs[0].setNextFocusUpId(presets.getId());presets.setNextFocusDownId(tabs[0].getId());if(!VelaEdition.lite(a))tabs[2].setNextFocusUpId(presets.getId());
    }
    private TextView text(String value,int size,int color){TextView v=new TextView(activity);v.setText(value);v.setTextColor(color);v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(activity));v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private TextView button(String title,Runnable action){TextView v=text(title,22,VelaTheme.WHITE);v.setId(View.generateViewId());v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);v.setGravity(Gravity.CENTER);v.setPadding(18,6,18,6);v.setBackground(VelaTheme.row(false,VelaReading.accent(activity)));v.setOnFocusChangeListener((w,f)->{v.setBackground(VelaTheme.row(f,VelaReading.accent(activity)));v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);v.setAlpha(f||v.isSelected()?1:.9f);if(f)host.focused();});v.setOnClickListener(w->action.run());return v;}
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
    private void note(String value){TextView v=text(value,20,VelaTheme.SECONDARY);v.setMaxLines(4);v.setPadding(6,8,6,18);detail.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void action(String title,Runnable r){TextView v=button(title,r);v.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,64);p.bottomMargin=10;detail.addView(v,p);if(firstDetail==null)firstDetail=v;v.setOnKeyListener((w,k,e)->{if(k==KeyEvent.KEYCODE_DPAD_LEFT){if(e.getAction()==KeyEvent.ACTION_DOWN)list.requestFocus();return true;}return false;});}
    private List<String> order(){return VelaLayout.order(draft);}
    private boolean visible(String key){return VelaLayout.visible(draft,key);}
    private boolean deviceSection(String key){return Arrays.asList("inputs","tv","apps").contains(key);}
    private void sectionKeys(){
        keys.clear();
        boolean available=false;
        for(String key:order()){
            if(deviceSection(key)!=lite)continue;
            if(lite||visible(key))keys.add(key);else available=true;
        }
        if(available)keys.add(ADD_SECTION);
    }
    private void toggleSection(String key){
        boolean adding=!visible(key);
        JSONArray hidden=new JSONArray();
        for(String row:VelaLayout.ROWS){
            boolean keepHidden=row.equals(key)?!adding:!visible(row);
            if(keepHidden)hidden.put(row);
        }
        set("hidden",hidden);
        if(lite){
            adapter.notifyDataSetChanged();details();if(firstDetail!=null)firstDetail.requestFocus();
            return;
        }
        if(adding){
            List<String> rows=order();
            rows.remove(key);rows.add(key);
            set("order",new JSONArray(rows));
        }
        sectionKeys();
        index=adding?keys.indexOf(key):Math.min(index,keys.size()-1);
        adapter.notifyDataSetChanged();list.requestFocus();list.setSelection(index);details();
    }
    private void set(String name,Object value){try{draft.put(name,value);}catch(JSONException impossible){throw new IllegalStateException(impossible);}}
    private void state(){if(state!=null)state.setText(L10n.text(grabbed.isEmpty()?"Draft · Changes apply only when you save.":"Moving section · Up / down to arrange · OK to place · Back to undo move."));}
    void focusFirst(){list.requestFocus();list.setSelection(index);}
    private void tab(int value){tab=value;index=0;grabbed="";keys.clear();
        if(tab==0)sectionKeys();
        else if(tab==1){for(VelaLayout.Service service:services)keys.add(service.key);}
        else keys.addAll(VelaEdition.lite(activity)?Arrays.asList("Focus appearance"):Arrays.asList("Home presentation","Home library","Focus appearance"));
        for(int i=0;i<3;i++){tabs[i].setSelected(i==tab);tabs[i].setAlpha(i==tab?1:.7f);}adapter.notifyDataSetChanged();list.setSelection(0);list.requestFocus();details();state();}
    private void styleRow(View view,String key,boolean focused){
        ((TextView)view).setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
        view.setBackground(VelaTheme.row(focused||key.equals(grabbed),VelaReading.accent(activity)));
        view.setAlpha(lite&&tab==0&&!visible(key)&&!focused?.6f:1);
    }
    private void paintRows(){
        for(int i=0;i<list.getChildCount();i++){
            int at=list.getFirstVisiblePosition()+i;
            if(at>=0&&at<keys.size())styleRow(list.getChildAt(i),keys.get(at),list.hasFocus()&&list.getSelectedItemPosition()==at);
        }
    }
    private void move(int direction){if(keys.isEmpty())return;int to=Math.max(0,Math.min(keys.size()-1,index+direction));if(to==index||ADD_SECTION.equals(keys.get(to)))return;List<String> all=order();Collections.swap(all,all.indexOf(keys.get(index)),all.indexOf(keys.get(to)));Collections.swap(keys,index,to);set("order",new JSONArray(all));index=to;adapter.notifyDataSetChanged();list.setSelection(index);list.requestFocus();details();state();}
    private VelaLayout.Service service(String key){for(VelaLayout.Service s:services)if(s.key.equals(key))return s;return new VelaLayout.Service(key,key,"",false);}
    private boolean selected(VelaLayout.Service s){String source=VelaLayout.source(draft);boolean fallback=s.selected;if(!source.equals("current")&&(s.key.equals(VelaLayout.PLEX)||s.key.equals(VelaLayout.JELLYFIN)))fallback=s.linked&&(source.equals("both")||source.equals(s.key.equals(VelaLayout.PLEX)?"plex":"jellyfin"));return VelaLayout.service(draft,s.key,fallback);}
    private void toggleService(String key){JSONArray selected=new JSONArray();for(VelaLayout.Service s:services)if(selected(s)!=s.key.equals(key))selected.put(s.key);set("resumeServices",selected);adapter.notifyDataSetChanged();details();}
    private String appearanceValue(String key){if(key.equals("Home library"))return VelaLayout.sourceLabel(VelaLayout.source(draft));if(key.equals("Focus appearance"))return L10n.text(draft.optString("focus","soft").equals("clear")?"High contrast":"Soft focus");return VelaLayout.presentationName(VelaLayout.hero(draft));}
    private void details(){detail.removeAllViews();firstDetail=null;if(keys.isEmpty()){note(L10n.text("Services appear when your apps share Continue watching with Android TV."));return;}String key=keys.get(Math.min(index,keys.size()-1));
        if(ADD_SECTION.equals(key)){
            note(L10n.text("Choose a section to add below your current rows."));
            for(String row:order())if(!deviceSection(row)&&!visible(row))action(VelaLayout.title(draft,row),()->toggleSection(row));
            return;
        }
        TextView title=text(tab==0?VelaLayout.title(draft,key):tab==1?service(key).title:L10n.text(key),30,VelaTheme.WHITE);title.setMaxLines(2);title.setPadding(6,0,6,18);detail.addView(title,new LinearLayout.LayoutParams(-1,-2));
        if(tab==0){action(L10n.text(visible(key)?"Hide section":"Show section"),()->toggleSection(key));
            EditText name=new EditText(activity);name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,23*VelaReading.scale(activity));name.setTextColor(VelaTheme.WHITE);name.setHintTextColor(VelaTheme.SECONDARY);name.setHint(L10n.text("Section name"));name.setText(VelaLayout.title(draft,key));name.setSingleLine();name.setImeOptions(EditorInfo.IME_ACTION_DONE);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});name.setBackground(VelaTheme.row(false,VelaReading.accent(activity)));name.setPadding(20,10,20,10);name.setId(View.generateViewId());name.setContentDescription(L10n.text("Section name"));name.setOnFocusChangeListener((v,f)->{name.setBackground(VelaTheme.row(f,VelaReading.accent(activity)));name.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);if(f)host.focused();});LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,64);np.bottomMargin=10;detail.addView(name,np);name.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){JSONObject names=draft.optJSONObject("titles");if(names==null)names=new JSONObject();String clean=VelaWorkspace.clean(s.toString(),40);title.setText(clean.isEmpty()?VelaLayout.label(key):clean);try{if(clean.isEmpty()||clean.equals(VelaLayout.label(key)))names.remove(key);else names.put(key,clean);}catch(JSONException ignored){}set("titles",names);adapter.notifyDataSetChanged();}public void afterTextChanged(Editable e){}});
            JSONObject sizes=draft.optJSONObject("sizes");int size=sizes==null?1:sizes.optInt(key,1);action(L10n.text("Card size")+" · "+L10n.text(new String[]{"Compact","Normal","Large"}[size]),()->{JSONObject z=draft.optJSONObject("sizes");if(z==null)z=new JSONObject();try{z.put(key,(size+1)%3);}catch(JSONException ignored){}set("sizes",z);details();detail.getChildAt(3).requestFocus();});
            if(!VelaEdition.lite(activity)){if(key.equals("resume"))action(L10n.text("Choose services"),()->tab(1));else{JSONObject sources=draft.optJSONObject("sources");String choice=sources==null?"home":sources.optString(key,"home");action(L10n.text("Content source")+" · "+(choice.equals("home")?L10n.text("Home library"):VelaLayout.sourceLabel(choice)),()->{List<String> values=Arrays.asList("home","current","plex","jellyfin","both");JSONObject z=draft.optJSONObject("sources");if(z==null)z=new JSONObject();try{z.put(key,values.get((values.indexOf(choice)+1)%values.size()));}catch(JSONException ignored){}set("sources",z);details();detail.getChildAt(4).requestFocus();});}}
            action(L10n.text("Move up"),()->move(-1));action(L10n.text("Move down"),()->move(1));note(L10n.text("You can also hold OK on a section and move it with the arrows."));
        }else if(tab==1){VelaLayout.Service s=service(key);try{Drawable icon=activity.getPackageManager().getApplicationIcon(key);icon.setBounds(0,0,44,44);title.setCompoundDrawables(icon,null,null,null);title.setCompoundDrawablePadding(16);}catch(Exception unavailable){}note(s.detail);action(L10n.text(selected(s)?"Remove from Continue watching":"Include in Continue watching"),()->{toggleService(key);if(firstDetail!=null)firstDetail.requestFocus();});note(L10n.text("App history depends on what the service shares with Android TV. Linking Plex or Jellyfin also enables their own library feeds."));action(L10n.text("Use automatic service selection"),()->{draft.remove("resumeServices");adapter.notifyDataSetChanged();details();if(firstDetail!=null)firstDetail.requestFocus();});
        }else{note(L10n.text("These choices affect Home only. Movies, Series and your accounts keep their own settings."));if(key.equals("Home presentation"))for(String hero:VelaLayout.PRESENTATIONS)action((VelaLayout.hero(draft).equals(hero)?"✓  ":"")+VelaLayout.presentationName(hero),()->{set("hero",hero);adapter.notifyDataSetChanged();details();if(firstDetail!=null)firstDetail.requestFocus();});else if(key.equals("Home library"))for(String source:Arrays.asList("current","plex","jellyfin","both"))action((VelaLayout.source(draft).equals(source)?"✓  ":"")+VelaLayout.sourceLabel(source),()->{set("librarySource",source);adapter.notifyDataSetChanged();details();if(firstDetail!=null)firstDetail.requestFocus();});else for(String focus:Arrays.asList("soft","clear"))action((draft.optString("focus","soft").equals(focus)?"✓  ":"")+L10n.text(focus.equals("clear")?"High contrast":"Soft focus"),()->{set("focus",focus);adapter.notifyDataSetChanged();details();if(firstDetail!=null)firstDetail.requestFocus();});note(L10n.text("Clock, weather and shortcuts can be arranged in Home widgets."));}
    }
    private void choosePreset(){
        if(picker!=null)return;
        JSONObject previous=VelaLayout.previous(activity);
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);
            if(child.getVisibility()==VISIBLE)child.setVisibility(INVISIBLE);
        }
        picker=new VelaHomePresets(activity,VelaEdition.lite(activity),draft.optString("start"),previous!=null,key->{
            try{
                JSONObject next="previous".equals(key)?previous:VelaLayout.preset(draft,key);
                if(next==null)return;
                for(Iterator<String> it=draft.keys();it.hasNext();){it.next();it.remove();}
                for(Iterator<String> it=next.keys();it.hasNext();){String field=it.next();draft.put(field,next.get(field));}
                remember=true;closePicker();tab(0);save.requestFocus();
            }catch(Exception invalid){closePicker();state.setText(L10n.text("Could not save the change."));}
        },this::closePicker);
        put(this,picker,0,0,1790,940);picker.focusChoice();
        host.focused();
    }
    private void closePicker(){
        if(picker==null)return;
        removeView(picker);picker=null;
        for(int i=0;i<getChildCount();i++)if(getChildAt(i).getVisibility()==INVISIBLE)getChildAt(i).setVisibility(VISIBLE);
        presets.requestFocus();
    }
    boolean back(){
        if(picker!=null){closePicker();return true;}
        if(grabbed.isEmpty())return false;
        set("order",beforeMove);
        sectionKeys();
        index=Math.max(0,keys.indexOf(grabbed));
        grabbed="";
        beforeMove=null;
        adapter.notifyDataSetChanged();
        focusFirst();details();state();
        return true;
    }
    void close(){for(int i=0;i<list.getChildCount();i++)if(list.getChildAt(i) instanceof TextView)((TextView)list.getChildAt(i)).setCompoundDrawables(null,null,null,null);}
}
