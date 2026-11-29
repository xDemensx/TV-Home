package com.gathin.tvhome;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** TV-friendly source selection. No accounts, access tokens or preselected third-party collections. */
public final class WallpaperSourcesActivity extends Activity {
    private WallpaperSources sources;
    private final Runnable changed=this::render;
    private int dp(int value){return(int)(getResources().getDisplayMetrics().density*value+.5f);}
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    private GradientDrawable background(boolean focused){GradientDrawable d=new GradientDrawable();d.setColor(focused?0xff344d5b:0xff1a232b);d.setCornerRadius(dp(13));if(focused)d.setStroke(dp(2),0xffedf2f8);return d;}
    @Override public void onCreate(Bundle state){super.onCreate(state);sources=WallpaperSources.get(this);render();}
    @Override protected void onStart(){super.onStart();sources.subscribe(changed);}
    @Override protected void onStop(){sources.unsubscribe(changed);super.onStop();}
    private void render(){
        Object old=getCurrentFocus()==null?null:getCurrentFocus().getTag();
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff101419);scroll.setClipToPadding(false);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(50),dp(25),dp(50),dp(35));body.setClipChildren(false);scroll.addView(body);
        body.addView(text("Источники обоев",27,0xffedf2f8));
        TextView intro=text("Встроенные фотографии или ваши открытые репозитории GitHub",13,0xffaab6c2);intro.setPadding(0,dp(7),0,dp(13));body.addView(intro);
        body.addView(text(WallpaperSources.summary(this),15,0xff67d5af));
        if(!sources.status().isEmpty()){TextView status=text(sources.status(),12,0xffaab6c2);status.setPadding(0,dp(7),0,dp(7));body.addView(status);}
        GitHubWallpaperSource active=sources.source();List<View> rows=new ArrayList<>();
        rows.add(row(body,"builtin","Встроенные обои","9 фотографий · доступны без интернета",SettingsGlyph.PICTURE,()->sources.useBuiltIn()));
        List<GitHubWallpaperSource> saved=sources.saved();
        if(!saved.isEmpty()){TextView header=text("Сохранённые GitHub-репозитории",13,0xffaab6c2);header.setPadding(0,dp(16),0,dp(5));body.addView(header);}
        for(GitHubWallpaperSource item:saved){String detail=(item.ref.isEmpty()?"Основная ветка":item.ref)+(item.folder.isEmpty()?"":" · "+item.folder);if(active!=null&&item.fingerprint().equals(active.fingerprint()))detail="Выбран · "+detail;rows.add(row(body,item.fingerprint(),item.owner+"/"+item.repo,detail,SettingsGlyph.PICTURE,()->sources.configure(item.repositoryUrl(),item.ref,item.folder)));}
        rows.add(row(body,"add","Добавить GitHub-репозиторий","Адрес репозитория, ветка и папка с изображениями",SettingsGlyph.APPS,()->edit(null)));
        if(active!=null){
            rows.add(row(body,"edit","Изменить выбранный источник",active.owner+"/"+active.repo,SettingsGlyph.SETTINGS,()->edit(active)));
            rows.add(row(body,"refresh",sources.loading()?"Загружается список…":"Обновить список","До 200 JPG, PNG или WebP из выбранной папки",SettingsGlyph.PICTURE,()->{if(!sources.loading())sources.refresh();}));
            String license=sources.license().isEmpty()?"Лицензия и авторы указаны в репозитории":"Лицензия репозитория: "+sources.license();
            rows.add(row(body,"repository","Открыть репозиторий",license,SettingsGlyph.INPUT,()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(active.repositoryUrl())));}catch(ActivityNotFoundException ignored){Toast.makeText(this,"Браузер не установлен",Toast.LENGTH_SHORT).show();}}));
        }
        rows.add(row(body,"cache","Очистить загруженные обои",String.format(Locale.ROOT,"Кэш: %.1f / 100 МБ · выбранные загрузки заменятся стандартным фоном",sources.cacheBytes()/1048576.0),SettingsGlyph.SETTINGS,sources::clearCache));
        TextView footer=text("Фон меняется после выбора изображения в галерее. Сохраняется до 8 источников. Загружаются статичные изображения до 4К и 16 МБ; выбранные обои доступны без интернета. Права на изображения смотрите в репозитории.",12,0xffaab6c2);footer.setPadding(0,dp(15),0,0);body.addView(footer);
        setContentView(scroll);View focus=null;for(View row:rows)if(Objects.equals(old,row.getTag()))focus=row;if(focus==null&&!rows.isEmpty())focus=rows.get(0);if(focus!=null){View target=focus;target.post(target::requestFocus);}
    }
    private View row(LinearLayout body,String key,String title,String detail,int glyph,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setTag(key);row.setFocusable(true);row.setClickable(true);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(18),dp(13),dp(18),dp(13));row.setBackground(background(false));
        ImageView icon=new ImageView(this);icon.setImageDrawable(new SettingsGlyph(glyph));row.addView(icon,new LinearLayout.LayoutParams(dp(25),dp(25)));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(17);row.addView(labels,lp);labels.addView(text(title,17,0xffedf2f8));TextView summary=text(detail,12,0xffaab6c2);summary.setPadding(0,dp(4),0,0);labels.addView(summary);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(8);body.addView(row,params);row.setOnFocusChangeListener((v,f)->row.setBackground(background(f)));row.setOnClickListener(v->action.run());return row;
    }
    private void edit(GitHubWallpaperSource old){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(22),dp(10),dp(22),dp(6));
        EditText url=field(form,"https://github.com/owner/repository",old==null?"":old.repositoryUrl());
        EditText branch=field(form,"Ветка: пусто — основная или из URL",old==null?"":old.ref);
        EditText folder=field(form,"Папка: пусто — весь репозиторий",old==null?"":old.folder);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(old==null?"Добавить GitHub":"Изменить источник").setView(form).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{sources.configure(url.getText().toString(),branch.getText().toString(),folder.getText().toString());dialog.dismiss();}catch(IllegalArgumentException failure){url.setError(failure.getMessage());}}));dialog.show();url.requestFocus();
    }
    private EditText field(LinearLayout body,String hint,String value){EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);input.setHint(hint);input.setText(value);input.setTextSize(14);input.setSelectAllOnFocus(true);body.addView(input,new LinearLayout.LayoutParams(-1,dp(54)));return input;}
}
