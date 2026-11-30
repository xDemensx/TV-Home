package com.gathin.tvhome;

import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Remote-friendly manual GitHub checks, download, then explicit system installer confirmation. */
public final class UpdatesActivity extends Activity {
    private static final int WHITE=0xffedf2f8,MUTED=0xffaab6c2;
    private AppUpdates updates;
    private boolean visible,checkOnStart;
    private String focusedKey="check",layoutState;
    private TextView statusText,fileText,notesTitle,notesText;
    private LinearLayout notesPanel;
    private ScrollView notesScroll;
    private UpdatePolicy.Release shownNotes,layoutRelease;
    private String shownNotesHint;
    private final Map<String,View> actionViews=new LinkedHashMap<>();
    private final Runnable changed=this::render;

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);updates=AppUpdates.get(this);
        if(state!=null)focusedKey=state.getString("focused_action","check");
        checkOnStart=state==null&&!updates.busy();
    }
    @Override protected void onStart(){
        super.onStart();visible=true;updates.subscribe(changed);
        boolean check=checkOnStart&&!updates.busy();checkOnStart=false;
        if(check)updates.check();else render();
    }
    @Override protected void onPause(){cancelMotion();super.onPause();}
    @Override protected void onStop(){visible=false;updates.unsubscribe(changed);cancelMotion();super.onStop();}
    @Override protected void onSaveInstanceState(Bundle state){state.putString("focused_action",focusedKey);super.onSaveInstanceState(state);}

    /** Percentage/status changes update their labels without rebuilding the focused action rows. */
    private void render(){
        if(!visible||isFinishing())return;
        UpdatePolicy.Release release=updates.release();
        String state=updates.busy()?"busy":updates.ready()?"ready":release!=null&&release.apk()!=null?"available":"idle";
        if(!state.equals(layoutState)||release!=layoutRelease)buildScreen(state);
        setText(statusText,updates.status());
        String file=release!=null&&release.apk()!=null?"APK DM Launcher · "+size(release.apk().size):"";
        setText(fileText,file);fileText.setVisibility(file.isEmpty()?View.GONE:View.VISIBLE);
        renderNotes(updates.notesRelease());
    }
    private String size(long bytes){return String.format(Locale.ROOT,"%.1f МБ",bytes/1048576.0);}
    private static void setText(TextView view,String value){if(!TextUtils.equals(view.getText(),value))view.setText(value);}

    private void buildScreen(String state){
        String wanted=focusedKey;cancelMotion();actionViews.clear();layoutState=state;layoutRelease=updates.release();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xff101419);root.setPadding(dp(48),dp(30),dp(42),dp(30));root.setClipChildren(false);

        // Normally all details fit beside the actions. Long errors or large system fonts can
        // be read with D-pad Left, then Up/Down, without hiding or truncating their text.
        ScrollView details=new ScrollView(this);details.setFocusable(false);details.setVerticalScrollBarEnabled(false);
        details.setContentDescription("Сведения об обновлении");details.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.addView(details,new LinearLayout.LayoutParams(dp(300),-1));
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(8),dp(38),dp(36),dp(12));details.addView(heading,new ScrollView.LayoutParams(-1,-2));
        heading.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB)->details.setFocusable(heading.getHeight()>details.getHeight()));
        details.setOnFocusChangeListener((v,f)->{details.setBackground(shape(f?0xff1a232b:0,14));details.setVerticalScrollBarEnabled(f);});

        TextView back=text("‹  Настройки",13,MUTED,400);back.setPadding(0,0,0,dp(22));back.setOnClickListener(v->finish());back.setFocusable(false);heading.addView(back);
        heading.addView(text("Обновления",32,WHITE,500),new LinearLayout.LayoutParams(-1,-2));
        TextView version=text("Установлена "+BuildConfig.VERSION_NAME+" · код "+BuildConfig.VERSION_CODE,14,MUTED,400);
        addDetail(heading,version,18);
        addDetail(heading,text("GitHub Releases\nВключая бета-выпуски",12,MUTED,400),8);
        addDetail(heading,text("Состояние",12,MUTED,500),22);
        statusText=text("",14,WHITE,400);statusText.setLineSpacing(dp(4),1);addDetail(heading,statusText,6);
        fileText=text("",12,MUTED,400);fileText.setLineSpacing(dp(3),1);addDetail(heading,fileText,12);

        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setClipChildren(false);scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(6),dp(6),dp(6),dp(6));list.setClipChildren(false);scroll.addView(list);
        UpdatePolicy.Release release=updates.release();
        if(state.equals("busy"))row(list,"cancel","Отменить","Остановить текущую проверку или загрузку",SettingsGlyph.SETTINGS,updates::cancel);
        else{
            if(state.equals("ready"))row(list,"install","Установить обновление","Версия, SHA256 и подпись проверены",SettingsGlyph.APPS,this::install);
            else if(state.equals("available"))row(list,"download","Скачать APK",release.tag+" · "+size(release.apk().size),SettingsGlyph.APPS,updates::download);
            row(list,"check","Проверить обновления","GitHub Releases · включая бета-выпуски",SettingsGlyph.SETTINGS,updates::check);
        }
        row(list,"back","Назад","Вернуться к предыдущему экрану",SettingsGlyph.PANEL,this::finish);
        buildNotes(list);
        TextView hint=text("Проверка и скачивание запускаются здесь. Установку подтверждает Android; может понадобиться разрешение «Установка неизвестных приложений» для DM Launcher.",14,MUTED,400);
        hint.setLineSpacing(dp(4),1);hint.setPadding(dp(18),dp(18),dp(18),0);list.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        View selected=actionViews.get(wanted);
        if(selected==null)selected=actionViews.values().iterator().next();
        // Capture before setContentView: its initial focus can briefly select the first row.
        View target=selected;setContentView(root);target.post(target::requestFocus);
    }
    private void buildNotes(LinearLayout list){
        shownNotes=null;shownNotesHint=null;
        notesPanel=new LinearLayout(this);notesPanel.setOrientation(LinearLayout.VERTICAL);
        notesPanel.setPadding(dp(18),dp(16),dp(18),dp(16));notesPanel.setBackground(shape(0xff151c22,14));
        LinearLayout.LayoutParams panelParams=new LinearLayout.LayoutParams(-1,-2);panelParams.topMargin=dp(14);
        list.addView(notesPanel,panelParams);
        notesTitle=text("",17,WHITE,500);notesPanel.addView(notesTitle,new LinearLayout.LayoutParams(-1,-2));
        TextView guide=text("Длинный текст: выберите блок и листайте ↑ ↓",12,MUTED,400);
        LinearLayout.LayoutParams guideParams=new LinearLayout.LayoutParams(-1,-2);guideParams.topMargin=dp(5);notesPanel.addView(guide,guideParams);
        notesScroll=new ScrollView(this);notesScroll.setTag("notes");notesScroll.setFocusable(true);
        notesScroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);notesScroll.setVerticalScrollBarEnabled(false);
        notesScroll.setPadding(dp(10),dp(8),dp(10),dp(8));notesScroll.setBackground(shape(0,10));
        LinearLayout.LayoutParams scrollParams=new LinearLayout.LayoutParams(-1,dp(180));scrollParams.topMargin=dp(8);notesPanel.addView(notesScroll,scrollParams);
        notesText=text("",14,WHITE,400);notesText.setLineSpacing(dp(4),1);notesScroll.addView(notesText,new ScrollView.LayoutParams(-1,-2));
        actionViews.put("notes",notesScroll);
        notesScroll.setOnFocusChangeListener((v,focused)->{
            notesScroll.setBackground(shape(focused?0xff253440:0,10));notesScroll.setVerticalScrollBarEnabled(focused);
            if(focused)focusedKey="notes";
        });
        renderNotes(updates.notesRelease());
    }
    private void renderNotes(UpdatePolicy.Release release){
        String hint=updates.notesHint();
        // A progress tick must not reset the reading position or the focused view.
        if(release==shownNotes&&TextUtils.equals(hint,shownNotesHint))return;
        shownNotes=release;shownNotesHint=hint;
        String title=release==null?"Что нового":UpdatePolicy.sameVersion(release.tag,BuildConfig.VERSION_NAME)?"Что нового в установленной версии "+release.tag:"Что нового в "+release.tag;
        setText(notesTitle,title);
        setText(notesText,release!=null&&!release.notes.isEmpty()?release.notes:hint);
        notesScroll.setContentDescription(title+". Прокрутка вверх и вниз");
        notesScroll.scrollTo(0,0);
    }
    private void addDetail(LinearLayout heading,TextView view,int margin){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(margin);heading.addView(view,params);
    }
    private TextView text(String value,int size,int color,int weight){
        TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setTypeface(TclTypography.face(this,"system",weight));return view;
    }
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void cancelMotion(){for(View row:actionViews.values())row.animate().cancel();}
    private void row(LinearLayout list,String key,String label,String summary,int glyph,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setTag(key);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18),dp(10),dp(18),dp(10));row.setFocusable(true);row.setClickable(true);row.setBackground(shape(0,14));actionViews.put(key,row);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(68));params.topMargin=dp(3);params.bottomMargin=dp(3);list.addView(row,params);
        ImageView icon=new ImageView(this);icon.setImageDrawable(new SettingsGlyph(glyph));icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(24),dp(24));iconParams.rightMargin=dp(18);row.addView(icon,iconParams);
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        TextView primary=text(label,17,WHITE,500);primary.setSingleLine();primary.setEllipsize(TextUtils.TruncateAt.END);labels.addView(primary);
        TextView secondary=text(summary,12,MUTED,400);secondary.setSingleLine();secondary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams secondaryParams=new LinearLayout.LayoutParams(-1,-2);secondaryParams.topMargin=dp(3);labels.addView(secondary,secondaryParams);
        TextView arrow=text("›",24,MUTED,400);LinearLayout.LayoutParams arrowParams=new LinearLayout.LayoutParams(dp(22),-2);arrowParams.leftMargin=dp(12);row.addView(arrow,arrowParams);
        row.setOnFocusChangeListener((v,focused)->{
            ((GradientDrawable)row.getBackground()).setColor(focused?0xffdce8ee:0);
            primary.setTextColor(focused?0xff121b22:WHITE);secondary.setTextColor(focused?0xff3e505d:MUTED);
            icon.setColorFilter(focused?0xff16232e:WHITE);arrow.setTextColor(focused?0xff253945:MUTED);
            row.animate().cancel();if(PerformancePrefs.economy(this))row.setTranslationX(focused?dp(2):0);else row.animate().translationX(focused?dp(2):0).setDuration(140).start();
            if(focused)focusedKey=key;
        });
        row.setOnClickListener(v->{focusedKey=key;action.run();});
    }

    private void install(){
        if(!getPackageManager().canRequestPackageInstalls()){
            try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException unavailable){updates.installError();}return;
        }
        updates.prepareInstall(file->{
            if(!visible||isFinishing())return;
            String name=file.getName();Uri uri=new Uri.Builder().scheme("content").authority(getPackageName()+".updates").appendPath("apk").appendPath(name.substring(0,64)).build();
            Intent install=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            install.setClipData(ClipData.newRawUri("DM Launcher update",uri));
            try{startActivity(install);}catch(RuntimeException unavailable){updates.installError();}
        });
    }
}
