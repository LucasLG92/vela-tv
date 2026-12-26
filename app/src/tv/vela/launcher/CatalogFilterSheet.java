package tv.vela.launcher;

import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Recycled text rows and lazy option pages, sharing the home's existing worker. */
final class CatalogFilterSheet extends FrameLayout {
    interface Result {void apply(CatalogFilters.Query query);}
    private final LibraryClient library;
    private final PlexClient.Section section;
    private final CatalogFilters.Query draft;
    private final ExecutorService io;
    private final Result result;
    private final Runnable close;
    private final boolean sorting;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ListView list;
    private final EditText search;
    private final TextView find,apply,reset,back,status,previous,next,count;
    private CatalogFilters.Options options;
    private CatalogFilters.Facet facet;
    private CatalogFilters.Choices choices;
    private final CatalogFilters.PageHistory history=new CatalogFilters.PageHistory();
    private Future<?> work;
    private String term="",account;
    private boolean live=true,loading;
    private int generation,rootPosition;
    private final TextView criteria,order;
    private final int accent;
    private final Rows adapter=new Rows();
    private int returnPosition;
    private static String t(String pt,String en,String es){return Ui.tr(pt,en,es);}
    CatalogFilterSheet(Context context,LibraryClient library,PlexClient.Section section,CatalogFilters.Query query,boolean sorting,ExecutorService worker,Result result,Runnable close){
        super(context);this.library=library;this.section=section;draft=query.copy();this.sorting=sorting;io=worker;this.result=result;this.close=close;account=library.identity();
        accent=Appearance.accent(context);

        // A single search surface and a fixed action column, independent of list scroll.
        View searchBar=new View(context);searchBar.setBackground(VelaTheme.shape(0x10FFFFFF,36));
        put(searchBar,78,12,1044,72);
        search=new EditText(context);search.setId(View.generateViewId());search.setSingleLine();search.setSaveEnabled(false);
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        search.setTextColor(VelaTheme.WHITE);search.setHintTextColor(VelaTheme.SECONDARY);
        search.setTextSize(TypedValue.COMPLEX_UNIT_PX,24);search.setTypeface(Ui.regular);
        search.setPadding(26,0,22,0);search.setBackground(null);
        search.setOnFocusChangeListener((view,focus)->{
            GradientDrawable field=VelaTheme.shape(0x10FFFFFF,36);
            if(focus)field.setStroke(3,VelaTheme.pearl(accent));
            searchBar.setBackground(field);
        });
        search.setHint(L10n.text("Search titles"));search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);put(search,78,12,824,72);
        searchBar.setVisibility(sorting?GONE:VISIBLE);search.setVisibility(sorting?GONE:VISIBLE);
        find=button(L10n.text("Search"),908,16,208,null,this::search);
        find.setVisibility(sorting?GONE:VISIBLE);
        View rule=new View(context);rule.setBackgroundColor(VelaTheme.LINE);put(rule,1174,14,1,804);

        // Mixed catalogues include the source in both the section key and display title.
        boolean jellyfin=library.sectionJf(section);
        String provider=jellyfin?"Jellyfin":"Plex",prefix=provider+" · ";
        String title=section.title.startsWith(prefix)&&section.title.length()>prefix.length()
                ?section.title.substring(prefix.length()):section.title;
        ImageView service=new ImageView(context);
        service.setImageResource(jellyfin?R.drawable.brand_jellyfin:R.drawable.logo_plex);
        service.setScaleType(ImageView.ScaleType.FIT_START);service.setContentDescription(provider);
        put(service,1234,22,132,38);
        TextView heading=label(title,39);heading.setTypeface(Ui.displaySemibold);
        heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        put(heading,1232,77,500,96);heading.setGravity(Gravity.TOP|Gravity.START);
        int extra=heading.getPaint().measureText(title)>500?48:0;
        criteria=summary(VelaTheme.Mark.TUNE,144+extra);order=summary(VelaTheme.Mark.SORT,198+extra);
        apply=button(L10n.text("Apply"),1210,284+extra,504,VelaTheme.Mark.CHECK,this::apply);
        reset=button(L10n.text("Reset"),1210,364+extra,504,VelaTheme.Mark.HISTORY,()->{
            draft.values.clear();draft.search="";draft.sort="";draft.descending=true;
            hideKeyboard();result.apply(draft.copy());
        });
        back=button(L10n.text("Back"),1210,(sorting?284:444)+extra,504,VelaTheme.Mark.BACK,()->{if(!back())close.run();});
        if(sorting){apply.setVisibility(GONE);reset.setVisibility(GONE);}
        status=label("",26);status.setMaxLines(6);status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setTextColor(VelaTheme.SECONDARY);status.setTypeface(Ui.regular);status.setLineSpacing(5,1);
        status.setGravity(Gravity.TOP);status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        put(status,1234,(sorting?386:548)+extra,484,226);
        list=new ListView(context);list.setId(View.generateViewId());
        list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(6);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setCacheColorHint(Color.TRANSPARENT);list.setVerticalScrollBarEnabled(false);
        list.setItemsCanFocus(false);list.setNextFocusRightId((sorting?back:apply).getId());
        if(!sorting)list.setNextFocusUpId(search.getId());
        put(list,78,sorting?12:114,1044,sorting?814:732);
        previous=button(t("‹ Anterior","‹ Previous","‹ Anterior"),78,778,242,null,()->{
            if(!loading&&history.hasPrevious())loadChoices(history.previous(),term);
        });
        next=button(t("Seguinte ›","Next ›","Siguiente ›"),880,778,242,null,()->{
            if(!loading&&choices!=null&&choices.next())loadChoices(choices.nextOffset(),term);
        });
        count=label("",22);count.setTextColor(VelaTheme.SECONDARY);count.setGravity(Gravity.CENTER);put(count,332,778,536,64);
        search.setNextFocusDownId(list.getId());find.setNextFocusDownId(list.getId());
        search.setNextFocusRightId(find.getId());find.setNextFocusLeftId(search.getId());
        for(View action:new View[]{apply,reset,back})action.setNextFocusLeftId(list.getId());
        search.setOnEditorActionListener((v,a,e)->{search();return true;});
        list.setOnItemClickListener((p,v,position,id)->choose(position));
        list.setAdapter(adapter);pagination(false);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){
                if(live&&facet==null&&!sorting){draft.search=s.toString().trim();updateSummary();}
            }
        });
        updateSummary();loadOptions();
    }
    private TextView label(String text,int size){TextView v=new TextView(getContext());v.setText(text);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(VelaTheme.WHITE);v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void put(View view,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;addView(view,p);}
    private TextView summary(VelaTheme.Mark mark,int y){
        TextView v=label("",23);v.setTextColor(VelaTheme.SECONDARY);v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        VelaTheme.icon(v,mark,25,VelaTheme.SILVER);v.setCompoundDrawablePadding(16);put(v,1234,y,492,44);return v;
    }
    private String direction(boolean desc){return L10n.text(desc?"Descending":"Ascending");}
    private void updateSummary(){
        int n=draft.count();
        criteria.setText(L10n.text("Filters")+"   ·   "+(n==0?L10n.text("All"):Integer.toString(n)));
        boolean recent=draft.descending&&(draft.sort.isEmpty()||"addedAt".equals(draft.sort)||"DateCreated".equals(draft.sort));
        order.setText(recent?L10n.text("Latest additions"):sortLabel(draft.sort,draft.sort)+"  ·  "+direction(draft.descending));
    }
    private TextView button(String title,int x,int y,int w,VelaTheme.Mark mark,Runnable action){
        TextView v=label(title,24);v.setId(View.generateViewId());v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setFocusable(true);v.setDefaultFocusHighlightEnabled(false);v.setPadding(24,0,24,0);
        v.setGravity(Gravity.CENTER_VERTICAL|(mark==null?Gravity.CENTER_HORIZONTAL:Gravity.START));
        v.setOnFocusChangeListener((view,on)->styleAction(v,mark,on));styleAction(v,mark,false);
        v.setOnClickListener(view->action.run());put(v,x,y,w,64);return v;
    }
    private void styleAction(TextView v,VelaTheme.Mark mark,boolean focus){
        int ink=focus?VelaTheme.INK:VelaTheme.WHITE;
        v.setTextColor(ink);
        if(mark!=null){VelaTheme.icon(v,mark,26,ink);v.setCompoundDrawablePadding(16);}
        int fill=focus?VelaTheme.pearl(accent):mark==null||mark==VelaTheme.Mark.CHECK?VelaTheme.SELECTED:Color.TRANSPARENT;
        v.setBackground(VelaTheme.shape(fill,32));
    }
    private void pagination(boolean show){
        previous.setVisibility(show?VISIBLE:GONE);next.setVisibility(show?VISIBLE:GONE);count.setVisibility(show?VISIBLE:GONE);
        LayoutParams p=(LayoutParams)list.getLayoutParams();
        // Nine, eight or ten full rows. Don't leave half of a selectable row behind the footer.
        int height=sorting?814:show?650:732;
        if(p.height!=height){p.height=height;list.setLayoutParams(p);}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int k=e.getKeyCode();
        if(list.hasFocus()){
            boolean forward=k==KeyEvent.KEYCODE_CHANNEL_UP||k==KeyEvent.KEYCODE_PAGE_DOWN;
            boolean backward=k==KeyEvent.KEYCODE_CHANNEL_DOWN||k==KeyEvent.KEYCODE_PAGE_UP;
            if((forward||backward)&&choices!=null){
                View target=forward?next:previous;
                if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0&&target.isShown()&&target.isEnabled())target.performClick();
                return true;
            }
            if(k==KeyEvent.KEYCODE_DPAD_RIGHT){
                returnPosition=list.getSelectedItemPosition();
                if(e.getAction()==KeyEvent.ACTION_DOWN)(sorting||!apply.isEnabled()?back:apply).requestFocus();
                return true;
            }
        }else if(k==KeyEvent.KEYCODE_DPAD_LEFT&&(apply.hasFocus()||reset.hasFocus()||back.hasFocus())){
            if(e.getAction()==KeyEvent.ACTION_DOWN){
                if(list.isEnabled()&&list.getCount()>0){list.requestFocus();list.setSelection(Math.max(0,returnPosition));}
                else if(find.isShown())find.requestFocus();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    private void hideKeyboard(){((InputMethodManager)getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(),0);}
    private void cancel(){generation++;if(work!=null)work.cancel(true);work=null;loading=false;}
    private void loadOptions(){cancel();loading=true;apply.setEnabled(false);status.setText(t("Carregando filtros do servidor…","Loading server filters…","Cargando filtros del servidor…"));int epoch=generation;work=io.submit(()->{try{CatalogFilters.Options fresh=library.filters(section);main.post(()->{if(!valid(epoch))return;options=fresh;loading=false;apply.setEnabled(true);root();});}catch(Exception error){main.post(()->{if(!valid(epoch))return;loading=false;status.setText(t("Não foi possível ler os filtros. Use Buscar para tentar novamente.","Could not read filters. Use Search to retry.","No se han podido leer los filtros. Pulsa Buscar para reintentar."));find.setVisibility(VISIBLE);find.requestFocus();});}});}
    private boolean valid(int epoch){return live&&generation==epoch&&account.equals(library.identity());}
    private void root(){
        facet=null;choices=null;history.clear();term="";apply.setEnabled(true);
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        search.setText(draft.search);search.setHint(L10n.text("Search titles"));
        find.setVisibility(sorting?GONE:VISIBLE);pagination(false);
        if(sorting){
            for(int i=0;i<options.sorts.size();i++)if(active(options.sorts.get(i)))rootPosition=i*2+(draft.descending?0:1);
        }
        status.setText("");updateSummary();showRows(rootPosition);
    }
    private boolean active(CatalogFilters.Sort option){
        return draft.sort.isEmpty()?option==options.sorts.get(0):option.key.equals(draft.sort);
    }
    private void showRows(int position){
        adapter.notifyDataSetChanged();
        if(adapter.getCount()==0){if(sorting)back.requestFocus();else find.requestFocus();return;}
        returnPosition=Math.max(0,Math.min(position,adapter.getCount()-1));
        list.setSelection(returnPosition);list.requestFocus();
    }
    private String detail(CatalogFilters.Facet field){
        List<CatalogFilters.Choice> selected=draft.values.get(field.id);
        if(selected==null||selected.isEmpty())return L10n.text("All");
        StringBuilder text=new StringBuilder();
        for(CatalogFilters.Choice c:selected){
            if(text.length()>0)text.append(", ");
            text.append(choiceLabel(field,c));
        }
        return text.toString();
    }
    // One recycled adapter for facets, choices and sort directions. No bitmaps or extra pages.
    private final class Rows extends BaseAdapter {
        public int getCount(){
            if(options==null)return 0;
            if(sorting)return options.sorts.size()*2;
            if(facet==null)return options.facets.size();
            return choices==null?0:choices.items.size();
        }
        public Object getItem(int i){
            if(sorting)return options.sorts.get(i/2);
            return facet==null?options.facets.get(i):choices.items.get(i);
        }
        public long getItemId(int i){return i;}
        public View getView(int i,View reuse,ViewGroup parent){
            FilterRow row=reuse instanceof FilterRow?(FilterRow)reuse:new FilterRow();
            if(sorting){
                CatalogFilters.Sort s=options.sorts.get(i/2);boolean desc=i%2==0;
                row.bind(sortLabel(s.key,s.title),direction(desc),active(s)&&draft.descending==desc);
            }else if(facet==null){
                CatalogFilters.Facet f=options.facets.get(i);
                row.bind(label(f.id,f.title),detail(f)+"   ›",draft.values.containsKey(f.id));
            }else{
                CatalogFilters.Choice c=choices.items.get(i);
                row.bind(choiceLabel(facet,c),"",draft.selected(facet.id,c.value));
            }
            return row;
        }
    }
    private final class FilterRow extends FrameLayout {
        final TextView name=label("",25),value=label("",22);
        boolean checked;
        FilterRow(){
            super(CatalogFilterSheet.this.getContext());
            setLayoutParams(new AbsListView.LayoutParams(-1,76));
            setPadding(24,0,24,0);
            for(TextView v:new TextView[]{name,value}){
                v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            addView(name,new LayoutParams(-1,-1));
            addView(value,new LayoutParams(420,-1,Gravity.END));
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_selected},VelaTheme.row(true,accent));
            bg.addState(android.util.StateSet.WILD_CARD,VelaTheme.row(false,accent));setBackground(bg);
        }
        void bind(String text,String sub,boolean selected){
            checked=selected;name.setText(text);value.setText(sub);
            name.setPadding(0,0,sub.isEmpty()?0:438,0);
            setContentDescription((checked?"✓ ":"")+text+(sub.isEmpty()?"":", "+sub));
            ink(isSelected());
        }
        @Override public void setSelected(boolean selected){super.setSelected(selected);ink(selected);}
        private void ink(boolean selected){
            int color=selected?VelaTheme.INK:VelaTheme.WHITE;
            name.setTextColor(color);value.setTextColor(selected?0xFF353D3D:VelaTheme.SECONDARY);
            if(checked)VelaTheme.icon(name,VelaTheme.Mark.CHECK,24,color);
            else name.setCompoundDrawables(null,null,null,null);
        }
    }
    private void choose(int position){
        if(loading||options==null||position<0||position>=adapter.getCount())return;
        if(sorting){
            CatalogFilters.Sort s=options.sorts.get(position/2);
            draft.sort=s.key;draft.descending=position%2==0;result.apply(draft.copy());
            return;
        }
        if(facet==null){
            rootPosition=position;facet=options.facets.get(position);
            adapter.notifyDataSetChanged();term="";search.setText("");
            search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
            search.setHint(label(facet.id,facet.title));loadChoices(0,"");
            return;
        }
        CatalogFilters.Choice choice=choices.items.get(position);
        if(!draft.selected(facet.id,choice.value)&&draft.count()>=CatalogFilters.MAX_VALUES
                &&(facet.multiple||!draft.values.containsKey(facet.id))){
            status.setText(t("Máximo de 24 opções. Remova uma para continuar.","Maximum 24 selections. Remove one to continue.","Máximo de 24 opciones. Quita alguna para continuar."));
            return;
        }
        draft.toggle(facet,choice);
        // Keep the selected row at its current screen position when toggling a value.
        updateSummary();choiceHint();adapter.notifyDataSetChanged();
    }
    private void search(){
        if(options==null){loadOptions();return;}
        if(facet==null){apply();return;}
        hideKeyboard();loadChoices(0,search.getText().toString().trim());
    }
    private void loadChoices(int offset,String prefix){
        if(facet==null)return;
        cancel();loading=true;apply.setEnabled(false);list.setEnabled(false);previous.setEnabled(false);next.setEnabled(false);
        status.setText(t("Carregando opções…","Loading choices…","Cargando opciones…"));
        int epoch=generation;CatalogFilters.Facet selected=facet;
        work=io.submit(()->{
            try{
                CatalogFilters.Choices page=library.choices(section,selected,offset,prefix);
                main.post(()->{
                    if(!valid(epoch)||facet!=selected)return;
                    if(choices!=null&&term.equals(prefix))history.arrived(choices.offset,page.offset);
                    else history.clear();
                    choices=page;term=prefix;loading=false;apply.setEnabled(true);list.setEnabled(true);showChoices(0);
                });
            }catch(Exception error){
                main.post(()->{
                    if(!valid(epoch)||facet!=selected)return;
                    loading=false;apply.setEnabled(true);
                    if(choices!=null&&term.equals(prefix)){
                        list.setEnabled(true);showChoices(Math.max(0,list.getSelectedItemPosition()));
                    }
                    status.setText(t("Não foi possível carregar as opções. Refine a busca ou volte para tentar novamente.","Could not load choices. Refine the search or go back to retry.","No se han podido cargar las opciones. Concreta la búsqueda o vuelve para reintentar."));
                    find.requestFocus();
                });
            }
        });
    }
    private void showChoices(int position){
        previous.setEnabled(history.hasPrevious());next.setEnabled(choices.next());
        previous.setAlpha(previous.isEnabled()?1:.4f);next.setAlpha(next.isEnabled()?1:.4f);
        pagination(previous.isEnabled()||next.isEnabled());
        count.setText((choices.received==0?"0":(choices.offset+1)+"–"+choices.nextOffset())+(choices.total<0?"":" / "+choices.total));
        choiceHint();updateSummary();showRows(position);
    }
    private void choiceHint(){
        String hint=choices.items.isEmpty()?L10n.text("No results."):facet.multiple?
                L10n.text("Choose one or more options."):L10n.text("Choose one option. Select it again to remove it.");
        VelaTheme.rowText(status,label(facet.id,facet.title),hint,false);
    }
    private void apply(){if(loading||options==null||!account.equals(library.identity()))return;if(facet==null&&!sorting)draft.search=search.getText().toString().trim();if(draft.count()>CatalogFilters.MAX_VALUES){status.setText(t("Máximo de 24 opções. Remova uma para continuar.","Maximum 24 selections. Remove one to continue.","Máximo de 24 opciones. Quita alguna para continuar."));return;}hideKeyboard();result.apply(draft.copy());}
    boolean back(){if(facet==null)return false;cancel();hideKeyboard();list.setEnabled(true);root();return true;}
    void release(){live=false;cancel();main.removeCallbacksAndMessages(null);hideKeyboard();list.setAdapter(null);search.setText("");removeAllViews();}
    static String label(String key,String fallback){String k=key.contains(".")?key.substring(key.lastIndexOf('.')+1):key;switch(k){case "$state":return t("Estado","Watch status","Estado de visto");case "genre":case "genres":case "genreIds":return t("Gênero","Genre","Género");case "year":case "years":return t("Ano","Year","Año");case "decade":return t("Década","Decade","Década");case "contentRating":case "officialRatings":return t("Classificação etária","Content rating","Clasificación por edades");case "collection":return t("Coleção","Collection","Colección");case "country":return t("País","Country","País");case "director":return t("Diretor","Director","Director");case "actor":return t("Elenco","Cast","Reparto");case "writer":return t("Roteirista","Writer","Guionista");case "producer":return t("Produtor","Producer","Productor");case "studio":case "studioIds":return t("Estúdio","Studio","Estudio");case "personIds":return t("Pessoas","People","Personas");case "label":case "tags":return t("Etiquetas","Tags","Etiquetas");case "resolution":return t("Resolução","Resolution","Resolución");case "audioLanguage":case "audioLanguages":return t("Idioma de áudio","Audio language","Idioma de audio");case "subtitleLanguage":case "subtitleLanguages":return t("Idioma de legendas","Subtitle language","Idioma de subtítulos");case "isFavorite":return t("Favoritos","Favorites","Favoritos");case "hasSubtitles":return t("Legendas","Subtitles","Subtítulos");case "is3D":return "3D";case "isHd":return "HD";case "is4K":return "4K";case "minCommunityRating":return t("Nota mínima","Minimum rating","Puntuación mínima");case "seriesStatus":return t("Estado da série","Series status","Estado de la serie");default:return fallback;}}
    static String sortLabel(String key,String fallback){String k=key.contains(".")?key.substring(key.lastIndexOf('.')+1):key;switch(k){case "addedAt":case "DateCreated":return t("Data de adição","Date added","Fecha de incorporación");case "titleSort":case "SortName":return t("Título","Title","Título");case "year":case "ProductionYear":return t("Ano","Year","Año");case "originallyAvailableAt":case "PremiereDate":return t("Estreia","Release date","Estreno");case "rating":case "CriticRating":return t("Crítica","Critic rating","Puntuación de la crítica");case "audienceRating":case "CommunityRating":return t("Público","Audience rating","Puntuación del público");case "userRating":return t("Sua nota","Your rating","Tu puntuación");case "duration":case "Runtime":return t("Duração","Runtime","Duración");case "lastViewedAt":case "DatePlayed":case "SeriesDatePlayed":return t("Última reprodução","Last played","Última reproducción");case "viewCount":case "PlayCount":return t("Reproduções","Play count","Número de reproducciones");case "DateLastContentAdded":return t("Último episódio adicionado","Last content added","Último contenido añadido");case "OfficialRating":return label("officialRatings",fallback);case "Studio":return label("studio",fallback);case "VideoBitRate":return t("Taxa de bits","Bitrate","Tasa de bits");default:return fallback;}}
    private static String choiceLabel(CatalogFilters.Facet f,CatalogFilters.Choice c){if(f.id.equals("$state")){if(c.value.equals("unwatched"))return t("Não vistos","Unwatched","Sin ver");if(c.value.equals("watched"))return t("Vistos","Watched","Vistos");if(c.value.equals("progress"))return t("Em andamento","In progress","En progreso");}if(Arrays.asList("isFavorite","hasSubtitles","is3D","isHd","is4K","unwatched").contains(f.id)&&(c.value.equals("true")||c.value.equals("1")))return t("Sim","Yes","Sí");if(Arrays.asList("isFavorite","hasSubtitles","is3D","isHd","is4K","unwatched").contains(f.id)&&(c.value.equals("false")||c.value.equals("0")))return t("Não","No","No");if(f.id.equals("seriesStatus")){if(c.value.equals("Continuing"))return t("Em exibição","Continuing","En emisión");if(c.value.equals("Ended"))return t("Finalizada","Ended","Finalizada");if(c.value.equals("Unreleased"))return t("Não lançada","Unreleased","Sin estrenar");}return c.title;}
}
