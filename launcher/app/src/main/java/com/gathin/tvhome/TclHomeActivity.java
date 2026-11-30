package com.gathin.tvhome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.tv.*;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** A separate TCL home. Original launchers and their private data are left installed. */
public final class TclHomeActivity extends Activity {
    private static final int WHITE = 0xfff3f6fa, MUTED = 0xffc2cbd4;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlaybackRepository media;
    private HomeReturnGuard spotifyHomeReturn;
    private SharedPreferences prefs;
    private FrameLayout root;
    private SceneBackdrop backdrop;
    private long lastInteraction=SystemClock.uptimeMillis();
    private LinearLayout dock, utilities, player;
    private TextView clock, date, weather, track, artist, elapsed;
    private ImageView play,vpn;
    private VpnShield vpnShield;
    private View dockFocusRing;
    private int dockIconSize=56;
    private String layoutSignature="";
    private ImageView artwork;
    private WavyTrackProgress progress;
    private PlaybackEqualizer equalizer;
    private MediaPlaybackRepository.Snapshot renderedPlayer;
    private boolean renderedAccess;
    private View firstApp, settingsButton;
    private boolean resumed;
    private WeatherTicker weatherUpdates;
    private String lastFocusedPackage;
    private final Runnable playerChanged = this::updatePlayer;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            updateClock(); updatePlayer();
            if(prefs.getBoolean("saver_enabled",true) && getWindow().getDecorView().hasWindowFocus()
                && SystemClock.uptimeMillis()-lastInteraction>=prefs.getInt("saver_delay",5)*60000L){
                lastInteraction=SystemClock.uptimeMillis();startActivity(new Intent(TclHomeActivity.this,AmbientActivity.class));return;
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        prefs = PhotoBackdrop.prefs(this);
        if(!prefs.contains("dock"))prefs.edit().putString("dock",PublicApps.defaultDock(this)).apply();
        vpnShield=new VpnShield(this);
        media = MediaPlaybackRepository.get(this);
        spotifyHomeReturn = new HomeReturnGuard(this);
        build();
    }
    private void allowFocusOverflow(ViewGroup group) {
        group.setClipChildren(false);group.setClipToPadding(false);
        for(int i=0;i<group.getChildCount();i++)if(group.getChildAt(i) instanceof ViewGroup)allowFocusOverflow((ViewGroup)group.getChildAt(i));
    }
    private String homeSignature(){return prefs.getInt("dock_icon_scale",100)+"|"+IconPacks.selected(this)+"|"+prefs.getString("dock","")+"|"+prefs.getBoolean("app_dock",true)+"|"+prefs.getBoolean("utility_bar",false)+"|"+prefs.getBoolean("player",true)+"|"+prefs.getInt("wallpaper_index",0)+"|"+prefs.getString("background_mode","photo")+"|"+prefs.getInt("home_rotation",0)+"|"+PerformancePrefs.economy(this);}
    private boolean dockHasFocus(){View v=root.findFocus();while(v!=null){if(v==dock)return true;android.view.ViewParent parent=v.getParent();v=parent instanceof View?(View)parent:null;}return false;}
    private void dockFocus(View tile,boolean focus){
        tile.animate().cancel();tile.animate().scaleX(focus?1.08f:1).scaleY(focus?1.08f:1).translationY(focus?-dp(2):0).setDuration(PerformancePrefs.economy(this)?0:160).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        if(focus)tile.post(()->{
            if(dockFocusRing==null||!tile.hasFocus())return;
            float half=dockFocusRing.getLayoutParams().width/2f;
            float x=Math.round(dock.getLeft()+tile.getLeft()+tile.getWidth()/2f-half),y=Math.round(dock.getTop()+tile.getTop()+tile.getHeight()/2f-half-dp(2));
            if(dockFocusRing.getAlpha()<.1f){dockFocusRing.setTranslationX(x);dockFocusRing.setTranslationY(y);}
            dockFocusRing.animate().cancel();dockFocusRing.animate().translationX(x).translationY(y).alpha(1).setDuration(PerformancePrefs.economy(this)?0:180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        });else tile.post(()->{if(dockFocusRing!=null&&!dockHasFocus())dockFocusRing.animate().alpha(0).setDuration(PerformancePrefs.economy(this)?0:100).start();});
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String s, float size, int color) {
        TextView v = new TextView(this); v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.CENTER); v.setFontFeatureSettings("tnum");
        v.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL)); return v;
    }
    private GradientDrawable panel(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke); return d;
    }
    private void interactive(View v, int radius) {
        v.setFocusable(true); v.setClickable(true);
        v.setBackground(panel(0x3015222c, 0x35ffffff, radius));
        v.setOnFocusChangeListener((view, hasFocus) -> {
            view.setBackground(panel(hasFocus ? 0x7095a8b4 : 0x3015222c,
                hasFocus ? 0xeeffffff : 0x35ffffff, radius));
            view.animate().scaleX(hasFocus ? 1.08f : 1f).scaleY(hasFocus ? 1.08f : 1f)
                .setDuration(PerformancePrefs.economy(this)?0:140).start();
            view.setElevation(PerformancePrefs.economy(this)?0:dp(hasFocus ? 12 : 2));
            Object tag = view.getTag();
            if (hasFocus && tag instanceof String) lastFocusedPackage = (String) tag;
        });
    }
    private TextView button(String title, Runnable action) {
        TextView b = text(title, 12, WHITE); b.setPadding(dp(15), dp(9), dp(15), dp(9));
        interactive(b, 18); b.setOnClickListener(v -> action.run()); return b;
    }
    private void place(View v, int w, int h, int gravity, int x, int y) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h), gravity);
        if ((gravity & Gravity.RIGHT) == Gravity.RIGHT) p.rightMargin = dp(x); else p.leftMargin = dp(x);
        if ((gravity & Gravity.BOTTOM) == Gravity.BOTTOM) p.bottomMargin = dp(y); else p.topMargin = dp(y);
        root.addView(v, p);
    }
    private void build() {
        renderedPlayer=null;
        if(weatherUpdates!=null)weatherUpdates.close();
        root = new FrameLayout(this); root.setBackgroundColor(0xff122328);
        if(backdrop!=null)backdrop.close();
        // Home is static even if an older installation left live_home_enabled=true.
        if("forest".equals(prefs.getString("background_mode","photo"))){
            View bg=new View(this);bg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff294941,0xff122b2b,0xff08131c}));root.addView(bg,new FrameLayout.LayoutParams(-1,-1));backdrop=null;
        }else{backdrop=new PhotoBackdrop(this,root,false);}
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x30101b29, 0x15101b29, 0xc008101b})); root.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout nav = new LinearLayout(this); nav.setGravity(Gravity.CENTER);nav.setBaselineAligned(false);
        settingsButton = button("Настройки", this::showSettings);
        SettingsGlyph gear=new SettingsGlyph(SettingsGlyph.SETTINGS);gear.setBounds(0,0,dp(18),dp(18));
        ((TextView)settingsButton).setCompoundDrawables(gear,null,null,null);((TextView)settingsButton).setCompoundDrawablePadding(dp(7));
        vpn=new ImageView(this);vpn.setImageDrawable(vpnShield);
        vpn.setFocusable(false);vpn.setClickable(false);
        LinearLayout.LayoutParams status=new LinearLayout.LayoutParams(dp(28),dp(28));status.rightMargin=dp(12);status.gravity=Gravity.CENTER_VERTICAL;nav.addView(vpn,status);
        addNav(nav,settingsButton);
        place(nav, -2, 54, Gravity.TOP | Gravity.RIGHT, 30, 12);

        date = text("", 12, MUTED); date.setLetterSpacing(.04f);
        place(date, -1, 28, Gravity.TOP, 0, 99);
        clock = text("", 88, WHITE); clock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);
        place(clock, -1, 110, Gravity.TOP, 0, 122);
        weather = text("", 13, MUTED); place(weather, -2, 30, Gravity.TOP|Gravity.CENTER_HORIZONTAL, 0, 231);
        weatherUpdates=new WeatherTicker(this,weather,20);

        for(TextView label:new TextView[]{clock,date,weather})label.setShadowLayer(dp(3),0,dp(1),0xb0000000);
        buildPlayer();
        dockIconSize=Math.round(56*Math.max(70,Math.min(130,prefs.getInt("dock_icon_scale",100)))/100f);
        int dockBottom = prefs.getBoolean("utility_bar", false) ? 75 : 42;
        dock = new LinearLayout(this); dock.setOrientation(LinearLayout.HORIZONTAL);dock.setBaselineAligned(false); dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(18), dp(18), dp(18), dp(18));
        dock.setBackground(panel(0x6015222c, 0x55ffffff, 26));
        firstApp = null;
        for (String pkg : dockPackages()) addDockApp(pkg);
        ImageView library = mediaButton(MediaGlyph.LIBRARY, "Все приложения", this::showApps);
        library.setBackground(panel(0xff181c24,0,Math.round(dockIconSize*14f/64f)));
        library.setOnFocusChangeListener((v,focus)->dockFocus(library,focus));
        LinearLayout.LayoutParams lib = new LinearLayout.LayoutParams(dp(dockIconSize), dp(dockIconSize));
        lib.setMargins(dp(8),0,dp(8),0); dock.addView(library, lib);
        place(dock, -2, dockIconSize+36, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dockBottom);
        int ringSize=dp(dockIconSize*1.08f)+dp(2);
        dockFocusRing=new View(this);dockFocusRing.setBackground(panel(0,0xeeffffff,Math.round(dockIconSize*14f/64f*1.08f+1)));dockFocusRing.setAlpha(0f);
        dockFocusRing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(dockFocusRing,new FrameLayout.LayoutParams(ringSize,ringSize));
        dock.setVisibility(prefs.getBoolean("app_dock", true) ? View.VISIBLE : View.GONE);
        buildUtilities();
        allowFocusOverflow(root);
        TclTypography.apply(root,prefs.getString("main_font","system"));
        layoutSignature=homeSignature();
        setContentView(root); updateClock(); updatePlayer(); if(resumed){weatherUpdates.start();if(backdrop!=null)backdrop.start();}
        handler.post(() -> {
            View wanted = null;
            if (lastFocusedPackage != null) wanted = dock.findViewWithTag(lastFocusedPackage);
            if (wanted != null && dock.getVisibility() == View.VISIBLE) wanted.requestFocus(); else focusDock();
        });
    }
    private void addNav(LinearLayout nav, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(38)); p.setMargins(dp(6), 0, dp(6), 0); nav.addView(v,p);
    }
    private void focusDock() {
        if (firstApp != null && dock.getVisibility() == View.VISIBLE) firstApp.requestFocus(); else settingsButton.requestFocus();
    }
    private List<String> dockPackages() {
        String saved = prefs.getString("dock", "");
        List<String> result = new ArrayList<>();
        for (String p : saved.split(",")) if (!p.isEmpty() && !result.contains(p) && appIntent(p) != null) result.add(p);
        return result;
    }
    private Intent appIntent(String pkg) {
        PackageManager pm = getPackageManager(); Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
        return intent == null ? pm.getLaunchIntentForPackage(pkg) : intent;
    }
    private String label(String pkg) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString(); }
        catch (Exception e) { return pkg; }
    }
    private void launch(String pkg) {
        HomeReturnGuard.cancelCurrent("home-launch");
        if(!AppOpener.open(this,pkg))toast("Не удалось открыть приложение");
    }
    private void addDockApp(String pkg) {
        FrameLayout tile = new FrameLayout(this); tile.setFocusable(true);tile.setClickable(true);tile.setTag(pkg);
        tile.setBackground(panel(0x00000000, 0, 15));
        ImageView icon = new ImageView(this); icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try { icon.setImageDrawable(new AppTileDrawable(pkg,BrandAssets.icon(this,pkg),IconPacks.selected(this).equals("original"))); } catch (Exception ignored) { }
        int iconSize=IconPacks.selected(this).equals("original")?dockIconSize:Math.round(dockIconSize*48f/56f);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER); tile.addView(icon, ip);
        tile.setContentDescription(label(pkg)); tile.setOnClickListener(v -> launch(pkg));
        tile.setOnLongClickListener(v -> { showDockActions(pkg); return true; });
        tile.setOnFocusChangeListener((v,focus)->{
            dockFocus(tile,focus);
            if(focus)lastFocusedPackage=pkg;
        });
        LinearLayout.LayoutParams position=new LinearLayout.LayoutParams(dp(dockIconSize),dp(dockIconSize));position.setMargins(dp(8),0,dp(8),0);
        dock.addView(tile,position);if(firstApp==null)firstApp=tile;
    }
    private ImageView mediaButton(int glyph, String label, Runnable action) {
        ImageView view=new ImageView(this);view.setImageDrawable(new MediaGlyph(glyph));
        view.setPadding(dp(8),dp(8),dp(8),dp(8));view.setContentDescription(label);
        view.setFocusable(true);view.setClickable(true);view.setBackground(panel(0x15ffffff,0,24));
        view.setOnFocusChangeListener((v,focus)->{
            view.setBackground(panel(focus?0x60ffffff:0x15ffffff,focus?0xffffffff:0,24));
            view.animate().scaleX(focus?1.08f:1).scaleY(focus?1.08f:1).setDuration(PerformancePrefs.economy(this)?0:140).start();
        });
        view.setOnClickListener(v->action.run());return view;
    }
    private void buildUtilities() {
        utilities = new LinearLayout(this); utilities.setGravity(Gravity.CENTER);
        addNav(utilities, button("Все приложения", this::showApps));
        addNav(utilities, button("Медиаплеер", this::chooseMediaSource));
        addNav(utilities, button("Настройки", this::showSettings));
        place(utilities, -2, 38, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 18);
        utilities.setVisibility(prefs.getBoolean("utility_bar", false) ? View.VISIBLE : View.GONE);
    }
    private void buildPlayer() {
        if(progress!=null)progress.setHostActive(false);
        player = new LinearLayout(this); player.setOrientation(LinearLayout.HORIZONTAL);player.setBaselineAligned(false); player.setGravity(Gravity.CENTER_VERTICAL);
        player.setPadding(dp(16), dp(12), dp(16), dp(12)); player.setBackground(panel(0x85111e29, 0x45ffffff, 20));
        artwork = new ImageView(this); artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.setBackground(panel(0xff1c6b4b, 0, 11)); artwork.setClipToOutline(true);
        player.addView(artwork, new LinearLayout.LayoutParams(dp(50),dp(50)));
        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        track = text("Медиаплеер", 13, WHITE); track.setGravity(Gravity.LEFT); track.setSingleLine(); track.setEllipsize(TextUtils.TruncateAt.END);
        artist = text("Выберите источник в настройках", 10, MUTED); artist.setGravity(Gravity.LEFT); artist.setSingleLine(); artist.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(track, new LinearLayout.LayoutParams(-1,dp(21))); info.addView(artist,new LinearLayout.LayoutParams(-1,dp(18)));
        LinearLayout timeline = new LinearLayout(this); timeline.setGravity(Gravity.CENTER_VERTICAL);
        equalizer=new PlaybackEqualizer(this);
        LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(dp(24),dp(14));ep.rightMargin=dp(8);timeline.addView(equalizer,ep);
        progress = new WavyTrackProgress(this); progress.setHostActive(resumed);
        timeline.addView(progress,new LinearLayout.LayoutParams(0,dp(14),1));
        elapsed = text("",8,MUTED); timeline.addView(elapsed,new LinearLayout.LayoutParams(dp(57),dp(14)));
        info.addView(timeline,new LinearLayout.LayoutParams(-1,dp(15)));
        LinearLayout.LayoutParams infop = new LinearLayout.LayoutParams(0,-2,1); infop.setMargins(dp(12),0,dp(8),0); player.addView(info,infop);
        ImageView prev = mediaButton(MediaGlyph.PREVIOUS,"Предыдущий трек",()->transport(0));
        play = mediaButton(MediaGlyph.PLAY,"Воспроизведение",()->transport(1));
        ImageView next = mediaButton(MediaGlyph.NEXT,"Следующий трек",()->transport(2));
        for (ImageView control : new ImageView[]{prev,play,next}) {
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(dp(36),dp(36));bp.leftMargin=dp(4);player.addView(control,bp);
        }
        place(player, 450, 81, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, prefs.getBoolean("utility_bar",false)?270:285);
        player.setVisibility(prefs.getBoolean("player",true) ? View.VISIBLE : View.GONE);
        interactive(artwork, 11); artwork.setContentDescription("Открыть медиаплеер"); artwork.setOnClickListener(v -> media.openCurrentApp());
        artwork.setOnLongClickListener(v->{chooseMediaSource();return true;});
    }
    private void updateClock() {
        if (clock == null) return;
        Date now = new Date(); Locale ru = new Locale("ru","RU");
        textIfChanged(clock,new SimpleDateFormat("HH:mm",ru).format(now));
        textIfChanged(date,new SimpleDateFormat("EEEE, d MMMM",ru).format(now));
        boolean active=VpnStatus.connected(this);
        vpnShield.setConnected(active);String status=active?"VPN включён":"VPN выключен";
        if(!status.contentEquals(vpn.getContentDescription()==null?"":vpn.getContentDescription()))vpn.setContentDescription(status);
    }
    private void textIfChanged(TextView view,String value){if(!value.contentEquals(view.getText()))view.setText(value);}
    private void updatePlayer() {
        if(track==null) return;
        MediaPlaybackRepository.Snapshot current=media.snapshot();
        boolean access=media.hasSessionAccess(),changed=current!=renderedPlayer||access!=renderedAccess;
        if(changed){
            String sourceLabel=MediaSourcePrefs.label(this,current.sourcePackage);
            textIfChanged(track,current.hasTrack ? current.title : sourceLabel);
            textIfChanged(artist,!access ? "Разрешите доступ к медиаплееру" : !current.artist.isEmpty() ? current.artist : current.hasTrack ? sourceLabel
                : current.sourcePackage.isEmpty() ? "Выберите источник в настройках" : "Откройте приложение и включите воспроизведение");
            if(current.cover!=null) artwork.setImageBitmap(current.cover);
            else try { artwork.setImageDrawable(getPackageManager().getApplicationIcon(current.sourcePackage)); }
            catch(Exception ignored){artwork.setImageDrawable(new SettingsGlyph(SettingsGlyph.MUSIC));}
            artwork.setContentDescription(current.sourcePackage.isEmpty()?"Выбрать медиаплеер":"Открыть "+sourceLabel);
            play.setImageDrawable(access ? new MediaGlyph(current.playing ? MediaGlyph.PAUSE : MediaGlyph.PLAY) : new SettingsGlyph(SettingsGlyph.LOCK));
            play.setContentDescription(!access ? "Разрешить доступ к медиаплееру" : current.playing ? "Пауза" : "Воспроизведение");
            renderedPlayer=current;renderedAccess=access;
        }
        boolean playing=current.playing;
        equalizer.setPlaying(playing&&resumed&&player.getVisibility()==View.VISIBLE);
        long duration=current.durationMs;
        long pos=current.positionAt(SystemClock.elapsedRealtime());
        if(changed||playing)progress.setPlayback(pos,duration,playing,current.progress.speed);
        textIfChanged(elapsed,duration>0 ? time(pos)+" / "+time(duration):"");
    }
    private String time(long ms) { long secs=ms/1000; return String.format(Locale.ROOT,"%d:%02d",secs/60,secs%60); }
    private void transport(int action) {
        HomeReturnGuard.cancelCurrent("new-transport");
        media.refresh();
        if (!media.hasSessionAccess()) { PublicSetupActivity.mediaAccess(this); return; }
        boolean homeReady=resumed&&getWindow().getDecorView().hasWindowFocus();
        boolean acceptedPlay=media.transport(action);
        spotifyHomeReturn.arm(acceptedPlay,homeReady);
    }
    private void chooseMediaSource(){HomeReturnGuard.cancelCurrent("media-picker");media.cancelPendingPlay();startActivity(new Intent(this,MediaSourcePickerActivity.class));}
    private void openSettings(String page,String pkg){HomeReturnGuard.cancelCurrent("settings");media.cancelPendingPlay();Intent intent=new Intent(this,TclSettingsActivity.class).putExtra("page",page);if(pkg!=null)intent.putExtra("package",pkg);startActivityForResult(intent,42);overridePendingTransition(R.anim.tcl_page_enter,R.anim.tcl_page_exit);}
    private void showSettings(){openSettings("root",null);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if((request==41||request==42)&&result==RESULT_OK&&!layoutSignature.equals(homeSignature()))build();}
    @Override public boolean dispatchKeyEvent(KeyEvent event){if(event.getAction()==KeyEvent.ACTION_DOWN)HomeReturnGuard.cancelCurrent("key-input");lastInteraction=SystemClock.uptimeMillis();return super.dispatchKeyEvent(event);}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN||event.getActionMasked()==android.view.MotionEvent.ACTION_POINTER_DOWN)HomeReturnGuard.cancelCurrent("touch-input");lastInteraction=SystemClock.uptimeMillis();return super.dispatchTouchEvent(event);}
    private void ensureOpaqueHome() {
        // The TCL firmware can retain a translucent ActivityRecord after a package update.
        // Home then receives keys and draws behind the previous app. Restore server-side
        // occlusion, not just an opaque View background, so that app is actually hidden.
        if (Build.VERSION.SDK_INT >= 30) setTranslucent(false);
    }
    @Override protected void onNewIntent(Intent intent){HomeReturnGuard.cancelCurrent("home-intent");if(media!=null)media.cancelPendingPlay();super.onNewIntent(intent);ensureOpaqueHome();}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus){lastInteraction=SystemClock.uptimeMillis();ensureOpaqueHome();}else{if(media!=null)media.cancelPendingPlay();if(spotifyHomeReturn!=null)spotifyHomeReturn.onHomeFocusLost();}}
    private String on(boolean b){return b?"показана":"скрыта";}
    private void toggle(String key,boolean initial){prefs.edit().putBoolean(key,!prefs.getBoolean(key,initial)).apply();build();}
    private List<String> apps(){
        PackageManager pm=getPackageManager(); Set<String> set=new HashSet<>();
        for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}) {
            Intent query=new Intent(Intent.ACTION_MAIN).addCategory(category);
            for(ResolveInfo info:pm.queryIntentActivities(query,0))if(!info.activityInfo.packageName.equals(getPackageName()))set.add(info.activityInfo.packageName);
        }
        List<String> result=new ArrayList<>(set); result.sort((a,b)->label(a).compareToIgnoreCase(label(b))); return result;
    }
    private void showApps(){openSettings("apps",null);}
    private void showDockActions(String pkg){openSettings("app",pkg);}
    private void showInputs(){openSettings("inputs",null);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public boolean onKeyDown(int key,KeyEvent e){
        if(key==KeyEvent.KEYCODE_MENU || key==KeyEvent.KEYCODE_SETTINGS){showSettings();return true;}
        if(key==KeyEvent.KEYCODE_TV_INPUT || key==KeyEvent.KEYCODE_TV){showInputs();return true;}
        return super.onKeyDown(key,e);
    }
    @Override public void onBackPressed(){focusDock();}
    @Override protected void onResume(){super.onResume();ensureOpaqueHome();
        // Let the launcher's idle timer reach its saver before Android starts a second one.
        // Android ignores this window flag while Home is covered; disabling our saver clears it.
        getWindow().setFlags(prefs.getBoolean("saver_enabled",true)?WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON:0,WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(!layoutSignature.equals(homeSignature()))build();if(root!=null)TclTypography.apply(root,prefs.getString("main_font","system"));resumed=true;progress.setHostActive(true);media.subscribe(playerChanged);media.refresh();if(weatherUpdates!=null)weatherUpdates.start();lastInteraction=SystemClock.uptimeMillis();if(backdrop!=null)backdrop.start();handler.removeCallbacks(tick);handler.post(tick);PublicSetupActivity.offerOnce(this);}
    @Override protected void onPause(){spotifyHomeReturn.onHomePaused();media.cancelPendingPlay();progress.setHostActive(false);media.unsubscribe(playerChanged);if(weatherUpdates!=null)weatherUpdates.stop();if(equalizer!=null)equalizer.setPlaying(false);if(backdrop!=null)backdrop.stop();resumed=false;handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){spotifyHomeReturn.close();media.unsubscribe(playerChanged);if(weatherUpdates!=null)weatherUpdates.close();if(backdrop!=null)backdrop.close();handler.removeCallbacks(tick);super.onDestroy();}
}
