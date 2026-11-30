package com.gathin.tvhome;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

/** Shared by the system DreamService and the launcher's idle preview. */
final class AmbientScene {
    final FrameLayout root;private final Context context;private final SharedPreferences prefs;
    private final LinearLayout content;private final TextView clock,date,weather;
    private final SceneBackdrop photos;private final Handler handler=new Handler(Looper.getMainLooper());
    private final WeatherTicker weatherUpdates;
    private final AmbientNowPlaying music;
    private boolean active,closed;private int minute=-1;
    private int dp(float n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
    AmbientScene(Context c){
        context=c;prefs=PhotoBackdrop.prefs(c);root=new FrameLayout(c);root.setBackgroundColor(0xff0a1421);
        photos=LiveWallpapers.enabled(c,true)?new VideoBackdrop(c,root,true):new PhotoBackdrop(c,root,true);
        View dim=new View(c);int alpha=Math.max(0,Math.min(80,prefs.getInt("saver_dim",25)))*255/100;
        dim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{alpha<<24,0x40000000,0xa0000000}));root.addView(dim,new FrameLayout.LayoutParams(-1,-1));
        content=new LinearLayout(c);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(32),dp(16),dp(32),dp(16));
        content.setClipChildren(false);root.setClipChildren(false);
        clock=text(78);clock.setTypeface(Typeface.create("sans-serif-thin",Typeface.NORMAL));clock.setIncludeFontPadding(false);
        date=text(16);weather=text(18);weatherUpdates=new WeatherTicker(c,weather,26);
        if(prefs.getBoolean("saver_clock",true)){content.addView(clock,new LinearLayout.LayoutParams(-2,-2));content.addView(date,new LinearLayout.LayoutParams(-2,-2));}
        if(prefs.getBoolean("saver_weather",true)){LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-2,-2);wp.topMargin=dp(15);content.addView(weather,wp);}
        music=new AmbientNowPlaying(c);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(Math.min(dp(360),c.getResources().getDisplayMetrics().widthPixels-dp(144)),-2);mp.topMargin=dp(18);content.addView(music,mp);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.LEFT);pos.leftMargin=dp(36);pos.bottomMargin=dp(36);root.addView(content,pos);TclTypography.apply(content,prefs.getString("saver_font","system"));
    }
    private TextView text(int sp){TextView v=new TextView(context);v.setTextColor(0xfff7fafc);v.setTextSize(sp);v.setShadowLayer(10,0,2,0x99000000);return v;}
    private final Runnable tick=new Runnable(){public void run(){if(!active||closed)return;update();handler.postDelayed(this,60000-System.currentTimeMillis()%60000);}};
    private void update(){
        Date now=new Date();Locale ru=new Locale("ru","RU");clock.setText(new SimpleDateFormat("HH:mm",ru).format(now));date.setText(new SimpleDateFormat("EEEE, d MMMM",ru).format(now));
        int current=(int)(System.currentTimeMillis()/60000);
        if(current!=minute){minute=current;float x=dp((current%3)*12),y=-dp((current%4)*8);content.animate().cancel();if(PerformancePrefs.economy(context)){content.setTranslationX(x);content.setTranslationY(y);}else content.animate().translationX(x).translationY(y).setDuration(1800).start();}
    }
    void start(){if(active||closed)return;active=true;if(prefs.getBoolean("saver_weather",true))weatherUpdates.start();if(prefs.getBoolean("saver_music",true))music.start();photos.start();handler.post(tick);}
    void stop(){active=false;music.stop();weatherUpdates.stop();handler.removeCallbacks(tick);photos.stop();content.animate().cancel();}
    void close(){closed=true;stop();music.close();photos.close();weatherUpdates.close();}
}
