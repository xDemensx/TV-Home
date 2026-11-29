package com.gathin.tvhome;

import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Remote-friendly manual GitHub checks, download, then explicit system installer confirmation. */
public final class UpdatesActivity extends Activity {
    private AppUpdates updates;
    private boolean visible;
    private final Runnable changed=this::render;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);updates=AppUpdates.get(this);render();if(state==null&&!updates.busy())updates.check();}
    @Override protected void onStart(){super.onStart();visible=true;updates.subscribe(changed);render();}
    @Override protected void onStop(){visible=false;updates.unsubscribe(changed);super.onStop();}
    private void render(){
        Object focused=getCurrentFocus()==null?null:getCurrentFocus().getTag();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xff101419);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(48),dp(26),dp(48),dp(24));scroll.addView(body);
        body.addView(text("Обновления TV Home",28,0xffedf2f8));
        body.addView(text("Установлена "+BuildConfig.VERSION_NAME+" · код "+BuildConfig.VERSION_CODE,14,0xffaab6c2));
        body.addView(text("Источник: github.com/xDemensx/TV-Home · включая бета-выпуски",13,0xffaab6c2));
        TextView status=text(updates.status(),18,0xff79d8ba);status.setPadding(0,dp(20),0,dp(14));body.addView(status);
        UpdatePolicy.Release release=updates.release();if(release!=null&&release.apk()!=null)body.addView(text(release.apk().name+" · "+String.format(Locale.ROOT,"%.1f МБ",release.apk().size/1048576.0),13,0xffaab6c2));
        List<View> actions=new ArrayList<>();
        if(updates.busy())actions.add(button(body,"cancel","Отменить",updates::cancel));
        else {
            if(updates.ready())actions.add(button(body,"install","Установить обновление",this::install));
            else if(release!=null&&release.apk()!=null)actions.add(button(body,"download","Скачать APK",updates::download));
            actions.add(button(body,"check","Проверить ещё раз",updates::check));
        }
        actions.add(button(body,"back","Назад",this::finish));
        TextView hint=text("Проверка и скачивание запускаются только здесь. Установка требует подтверждения Android; может понадобиться разрешение «Установка неизвестных приложений» для TV Home.",12,0xffaab6c2);hint.setPadding(0,dp(12),0,0);body.addView(hint);
        setContentView(scroll);View focus=actions.get(0);for(View action:actions)if(Objects.equals(focused,action.getTag()))focus=action;View target=focus;target.post(target::requestFocus);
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
            install.setClipData(ClipData.newRawUri("TV Home update",uri));
            try{startActivity(install);}catch(RuntimeException unavailable){updates.installError();}
        });
    }
    private TextView text(String value,int size,int color){TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setTypeface(TclTypography.face(this,"system",400));return view;}
    private GradientDrawable shape(boolean focus){GradientDrawable d=new GradientDrawable();d.setColor(focus?0xff344d5b:0xff1a232b);d.setCornerRadius(dp(12));if(focus)d.setStroke(dp(2),0xffedf2f8);return d;}
    private View button(LinearLayout body,String key,String label,Runnable action){TextView button=text(label,16,0xffedf2f8);button.setTag(key);button.setGravity(Gravity.CENTER_VERTICAL);button.setPadding(dp(18),0,dp(18),0);button.setFocusable(true);button.setClickable(true);button.setBackground(shape(false));button.setOnFocusChangeListener((v,f)->button.setBackground(shape(f)));button.setOnClickListener(v->action.run());LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(47));params.topMargin=dp(9);body.addView(button,params);return button;}
}
