package com.gathin.tvhome;

import android.app.*;import android.os.*;import android.content.*;import android.content.pm.*;
import android.graphics.*;import android.graphics.drawable.*;import android.media.tv.*;
import android.net.Uri;import android.provider.Settings;import android.view.*;import android.widget.*;
import java.util.*;

/** One consistent TV preference screen for categories, choices, switches and app actions. */
public final class TclSettingsActivity extends Activity {
    private SharedPreferences prefs;
    private String page="root",targetPackage="";
    private final Deque<String> history=new ArrayDeque<>();
    private final Map<String,Integer> focusByPage=new HashMap<>();
    private final Map<String,Runnable> builders=new HashMap<>();
    private final List<Row> rows=new ArrayList<>();
    private String title,description;
    private int focused;
    private boolean animatePage,firstResume=true;
    private int pageDirection=1;
    private final android.os.Handler maintenanceResults=new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService maintenance=java.util.concurrent.Executors.newSingleThreadExecutor();
    private PerformanceSnapshot performance;
    private boolean maintenanceBusy;
    private long maintenanceGeneration;
    private String maintenanceStatus="Показатели обновляются по запросу";
    private boolean settingsVisible;
    private TvInputManager observedInputs;
    private String focusedInputKey;
    private final Handler inputChanges=new Handler(Looper.getMainLooper());
    private final Runnable refreshInputs=()->{if(settingsVisible&&page.equals("inputs")&&!isFinishing()&&!isDestroyed())render();};
    private final TvInputManager.TvInputCallback inputCallback=new TvInputManager.TvInputCallback(){
        @Override public void onInputAdded(String id){inputsChanged();}
        @Override public void onInputRemoved(String id){inputsChanged();}
        @Override public void onInputUpdated(String id){inputsChanged();}
        @Override public void onInputStateChanged(String id,int state){inputsChanged();}
        @Override public void onTvInputInfoUpdated(TvInputInfo info){inputsChanged();}
    };
    private static final int WHITE=0xffedf2f8,MUTED=0xffaab6c2;
    private static final class Row {
        String title,summary,font,previewPack,key;int glyph;Drawable icon;Boolean toggle,checked;Runnable action;
        Row(String t,String s,int g,Runnable a){title=t;summary=s;glyph=g;action=a;}
    }
    @Override public void onCreate(Bundle state){super.onCreate(state);prefs=PhotoBackdrop.prefs(this);page=getIntent().getStringExtra("page");if(page==null)page="root";targetPackage=getIntent().getStringExtra("package");if(targetPackage==null)targetPackage="";render();if(page.equals("performance"))requestPerformance(false);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color,int weight){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(TclTypography.face(this,"system",weight));return t;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private Row row(String name,String summary,int icon,Runnable action){Row r=new Row(name,summary,icon,action);rows.add(r);return r;}
    private void category(String name,String summary,int icon,String route){row(name,summary,icon,()->open(route));}
    private void toggle(String name,String summary,int icon,String key,boolean initial){Row r=row(name,summary,icon,()->{prefs.edit().putBoolean(key,!prefs.getBoolean(key,initial)).apply();render();});r.toggle=prefs.getBoolean(key,initial);}
    private String seconds(int n){return n<60?n+" сек":n/60+" мин";}
    private void open(String route){focusByPage.put(page,focused);history.push(page);page=route;animatePage=true;pageDirection=1;render();if(page.equals("performance"))requestPerformance(false);}
    private void choice(String heading,String key,int fallback,int[] values,String[] labels){
        String route="choice:"+key;
        builders.put(route,()->{title=heading;description="Выберите подходящее значение";for(int i=0;i<values.length;i++){final int value=values[i];Row r=row(labels[i],"",SettingsGlyph.SETTINGS,()->{prefs.edit().putInt(key,value).apply();onBackPressed();});r.checked=prefs.getInt(key,fallback)==value;}});open(route);
    }
    private void iconSize(){choice("Размер значков","dock_icon_scale",100,new int[]{70,85,100,115,130},new String[]{"Маленькие · 70%","Компактные · 85%","Стандартные · 100%","Крупные · 115%","Очень крупные · 130%"});}
    private void fonts(String key,String heading){
        String route="font:"+key;
        builders.put(route,()->{title=heading;description="Отдельная настройка для этого экрана. Образец ниже показывает буквы и цифры выбранного шрифта.";
            for(int i=0;i<TclTypography.KEYS.length;i++){final String family=TclTypography.KEYS[i];Row r=row(TclTypography.NAMES[i],"15:48 · Добрый вечер",11,()->{prefs.edit().putString(key,family).apply();render();});r.checked=prefs.getString(key,"system").equals(family);r.font=family;}
        });open(route);
    }
    private void buildPage(){
        rows.clear();title="Настройки";description="Оформление, приложения и скринсейвер";
        if(builders.containsKey(page)){builders.get(page).run();return;}
        switch(page){
        case "root":
            category("Главный экран","Шрифт и видимость элементов",SettingsGlyph.HOME,"home");
            category("Обои","Главный экран и скринсейвер",SettingsGlyph.PICTURE,"live");
            category("Пак иконок",IconPacks.label(this),SettingsGlyph.APPS,"icons");
            row("Размер значков",prefs.getInt("dock_icon_scale",100)+"%",SettingsGlyph.DOCK,this::iconSize);
            category("Скринсейвер","Запуск, шрифт, часы и погода",9,"saver");
            category("Приложения в доке",dockPackages().size()+" приложений",SettingsGlyph.APPS,"dock");
            category("Входы HDMI / AV","Входы этого устройства и системные настройки",SettingsGlyph.INPUT,"inputs");
            category("Мини-плеер",MediaSourcePrefs.summary(this),SettingsGlyph.MUSIC,"media");
            category("Производительность",PerformancePrefs.economy(this)?"Экономный режим включён":"Режим, память и собственный кэш",SettingsGlyph.SETTINGS,"performance");
            row("Город погоды",WeatherLocation.summary(this),10,()->startActivity(new Intent(this,WeatherCityPickerActivity.class)));
            row("Проверка обновлений","GitHub · TV Home",SettingsGlyph.SETTINGS,()->startActivity(new Intent(this,UpdatesActivity.class)));
            category("О приложении","TV Home · "+BuildConfig.VERSION_NAME,SettingsGlyph.SETTINGS,"about");
            row("VPN",VpnStatus.connected(this)?"Подключён · любой VPN-провайдер":"Нет VPN-подключения",SettingsGlyph.LOCK,null);
            row("Системные настройки","Настройки телевизора",SettingsGlyph.SETTINGS,()->system(Settings.ACTION_SETTINGS));
            row("Домашнее приложение",PublicHomeDefaults.summary(this),SettingsGlyph.HOME,()->startActivity(new Intent(this,PublicSetupActivity.class)));break;
        case "home":title="Главный экран";description="Внешний вид и элементы главного экрана";
            category("Пак иконок",IconPacks.label(this),SettingsGlyph.APPS,"icons");
            row("Размер значков",prefs.getInt("dock_icon_scale",100)+"%",SettingsGlyph.DOCK,this::iconSize);
            row("Шрифт главного экрана",TclTypography.label(prefs.getString("main_font","system")),11,()->fonts("main_font","Шрифт главного экрана"));
            toggle("Док приложений","Показывать приложения в нижнем доке",SettingsGlyph.DOCK,"app_dock",true);
            toggle("Нижняя панель","Быстрый доступ к приложениям и настройкам",SettingsGlyph.PANEL,"utility_bar",false);
            toggle("Мини-плеер","Текущий трек и управление воспроизведением",SettingsGlyph.MUSIC,"player",true);
            category("Приложения в доке","Добавить или убрать приложения",SettingsGlyph.APPS,"dock");break;
        case "performance":buildPerformancePage();break;
        case "saver":title="Скринсейвер";description="Часы, погода и оформление заставки";
            toggle("Включить скринсейвер","Запускать после бездействия на главном экране",9,"saver_enabled",true);
            row("Шрифт скринсейвера",TclTypography.label(prefs.getString("saver_font","system")),11,()->fonts("saver_font","Шрифт скринсейвера"));
            row("Начинать через",prefs.getInt("saver_delay",5)+" мин",9,()->choice("Задержка запуска","saver_delay",5,new int[]{1,2,5,10,15,30},new String[]{"1 минута","2 минуты","5 минут","10 минут","15 минут","30 минут"}));
            toggle("Часы и дата","Показывать текущее время и дату",9,"saver_clock",true);
            toggle("Погода","",10,"saver_weather",true);
            toggle("Музыка","Показывать текущий трек только во время воспроизведения",SettingsGlyph.MUSIC,"saver_music",true);
            row("Затемнение",prefs.getInt("saver_dim",25)+"%",10,()->choice("Затемнение","saver_dim",25,new int[]{0,15,25,40,60,80},new String[]{"Без затемнения","15%","25%","40%","60%","80%"}));
            row("Предпросмотр","Посмотреть скринсейвер сейчас",9,()->startActivity(new Intent(this,AmbientActivity.class)));
            row("Системный скринсейвер","Настройки заставки Android TV",SettingsGlyph.SETTINGS,()->system(Settings.ACTION_DREAM_SETTINGS));break;
        case "live":title="Обои";description="Фоны главного экрана и скринсейвера выбираются независимо. Дополнительные фотографии можно загрузить из выбранного источника.";
            category("Главный экран",ordinaryWallpaperTitle(false),SettingsGlyph.HOME,"home-wallpapers");
            category("Скринсейвер",liveSummary(true),9,"live-saver");
            row("Источники обоев",WallpaperSources.summary(this),SettingsGlyph.PICTURE,()->startActivity(new Intent(this,WallpaperSourcesActivity.class)));break;
        case "home-wallpapers":case "live-home":case "wallpaper-type:home":buildHomeWallpaperPage();break;
        case "live-saver":buildLivePage(true);break;
        case "icons":title="Пак иконок";description="Выберите оформление. В образцах — приложения вашего дока. Если логотипа нет в паке, используется оригинальная иконка приложения.";
            for(IconPacks.Pack pack:IconPacks.ALL){
                Row r=row(pack.name,pack.description,SettingsGlyph.APPS,()->{prefs.edit().putString("icon_pack",pack.id).apply();render();});
                r.checked=IconPacks.selected(this).equals(pack.id);r.previewPack=pack.id;
                List<String> preview=dockPackages();r.icon=IconPacks.icon(this,preview.isEmpty()?getPackageName():preview.get(0),pack.id);
            }break;
        case "dock":title="Приложения в доке";description="Отметьте до 9 приложений. Чтобы изменить порядок, удерживайте OK на значке в доке.";
            for(String pkg:apps()){List<String> selected=dockPackages();Row r=row(label(pkg),selected.contains(pkg)?"Добавлено в док":"",SettingsGlyph.APPS,()->{List<String> updated=dockPackages();if(updated.contains(pkg))updated.remove(pkg);else if(updated.size()<9)updated.add(pkg);else{toast("В док можно добавить до 9 приложений");return;}saveDock(updated);render();});r.icon=BrandAssets.icon(this,pkg);r.checked=selected.contains(pkg);}break;
        case "app":title=label(targetPackage);description="Приложение в доке";
            row("Открыть","",SettingsGlyph.APPS,()->launch(targetPackage));
            row("Переместить влево","",SettingsGlyph.DOCK,()->move(-1));
            row("Переместить вправо","",SettingsGlyph.DOCK,()->move(1));
            row("Убрать из дока","Приложение останется установленным",SettingsGlyph.DOCK,()->{List<String> d=dockPackages();d.remove(targetPackage);saveDock(d);finish();});
            row("О приложении","Системная информация",SettingsGlyph.SETTINGS,()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+targetPackage)));}catch(Exception e){toast("Информация недоступна");}});break;
        case "apps":title="Приложения";description="Все приложения на телевизоре";for(String pkg:apps()){Row r=row(label(pkg),"",SettingsGlyph.APPS,()->launch(pkg));r.icon=BrandAssets.icon(this,pkg);}break;
        case "spotify":case "media":title="Мини-плеер";description="Выберите приложение, которое передаёт системе текущий трек и поддерживает управление воспроизведением.";
            row("Источник музыки",MediaSourcePrefs.summary(this),SettingsGlyph.MUSIC,()->startActivity(new Intent(this,MediaSourcePickerActivity.class)));
            row("Доступ к музыке","Разрешить управление выбранным медиаплеером",SettingsGlyph.LOCK,()->PublicSetupActivity.mediaAccess(this));
            row("Эквалайзер",VisualizationAccess.summary(this),SettingsGlyph.MUSIC,()->VisualizationAccess.request(this));break;
        case "about":title="TV Home";description="Предварительная версия "+BuildConfig.VERSION_NAME+" для Android TV / Google TV";
            row("Проверка обновлений","GitHub · TV Home",SettingsGlyph.SETTINGS,()->startActivity(new Intent(this,UpdatesActivity.class)));
            row("Подготовка приложения","Домашний экран, музыка и погода",SettingsGlyph.SETTINGS,()->startActivity(new Intent(this,PublicSetupActivity.class)));
            row("Лицензии и авторы","Код, шрифты, значки и фотографии",SettingsGlyph.LOCK,()->startActivity(new Intent(this,PublicNoticesActivity.class)));
            row("Конфиденциальность","Что хранится на телевизоре и какие запросы отправляются",SettingsGlyph.LOCK,()->startActivity(new Intent(this,PublicNoticesActivity.class).putExtra("document","privacy")));break;
        case "inputs":buildInputsPage();break;
        }
    }
    private void buildInputsPage(){
        title="Входы HDMI / AV";
        description="Выберите вход этого устройства. Входы подключённого телевизора управляются на самом телевизоре.";
        boolean unavailable=false;int count=0;
        try{
            TvInputManager manager=(TvInputManager)getSystemService(TV_INPUT_SERVICE);
            List<TvInputInfo> inputs=manager==null?null:manager.getTvInputList();
            Set<String> seen=new HashSet<>();
            if(inputs!=null)for(TvInputInfo input:inputs){
                if(input==null||!input.isPassthroughInput())continue;
                String id=input.getId();if(id==null||id.isEmpty()||!seen.add(id))continue;
                String name="Вход HDMI / AV";
                try{
                    CharSequence custom=input.loadCustomLabel(this),label=custom==null||custom.toString().trim().isEmpty()?input.loadLabel(this):custom;
                    if(label!=null&&!label.toString().trim().isEmpty())name=label.toString();
                }catch(RuntimeException removedPackage){/* A stale provider must not hide the remaining inputs. */}
                String status="Состояние недоступно";
                try{
                    switch(manager.getInputState(id)){
                        case TvInputManager.INPUT_STATE_CONNECTED:status="Подключён";break;
                        case TvInputManager.INPUT_STATE_CONNECTED_STANDBY:status="Устройство в режиме ожидания";break;
                        case TvInputManager.INPUT_STATE_DISCONNECTED:status="Не подключён";break;
                    }
                }catch(RuntimeException unavailableState){ }
                Row port=row(name,status,SettingsGlyph.INPUT,()->{
                    try{startActivity(new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUriForPassthroughInput(id)));}
                    catch(RuntimeException unavailableViewer){toast("Не удалось открыть вход. Попробуйте системные настройки.");}
                });port.key="input:"+id;count++;
            }
        }catch(RuntimeException unavailableService){unavailable=true;}
        if(count==0){
            description=unavailable?"Не удалось прочитать входы устройства. Попробуйте обновить список или открыть системные настройки."
                :"Android не предоставил список HDMI / AV. Если это ТВ-приставка, выбирайте вход подключённого телевизора его пультом или через меню самого телевизора.";
            row(unavailable?"Не удалось получить входы":"Список входов недоступен","Входы могут быть доступны в меню самого телевизора",SettingsGlyph.INPUT,null);
        }
        Row refresh=row("Обновить список","Повторить поиск доступных входов",SettingsGlyph.INPUT,()->{focusedInputKey="inputs-refresh";render();});refresh.key="inputs-refresh";
        Row system=row("Системные настройки","Настройки этого устройства",SettingsGlyph.SETTINGS,()->system(Settings.ACTION_SETTINGS));system.key="inputs-system";
    }
    private void inputsChanged(){
        if(!settingsVisible||!page.equals("inputs"))return;
        inputChanges.removeCallbacks(refreshInputs);inputChanges.postDelayed(refreshInputs,100);
    }
    private void observeInputs(){
        if(!settingsVisible||!page.equals("inputs")){stopObservingInputs();return;}
        if(observedInputs!=null)return;
        try{
            TvInputManager manager=(TvInputManager)getSystemService(TV_INPUT_SERVICE);
            if(manager!=null){manager.registerCallback(inputCallback,inputChanges);observedInputs=manager;}
        }catch(RuntimeException unavailableService){/* Manual refresh and system settings remain available. */}
    }
    private void stopObservingInputs(){
        inputChanges.removeCallbacks(refreshInputs);
        if(observedInputs!=null){try{observedInputs.unregisterCallback(inputCallback);}catch(RuntimeException unavailableService){ }observedInputs=null;}
    }
    private String measured(long value){return PerformanceSnapshot.size(this,value);}
    private void buildPerformancePage(){
        title="Производительность";
        description="Экономный режим: обои до 720p, без автосмены, эффектов, эквалайзера и волны прогресса. Музыка и погода работают. Очистка сохраняет обои и настройки. Показатели приблизительные, обновляются по запросу.";
        Row mode=row("Экономный режим","Статичный фон, без эффектов и эквалайзера",SettingsGlyph.SETTINGS,()->{
            PerformancePrefs.setEconomy(this,!PerformancePrefs.economy(this));
            maintenanceStatus=PerformancePrefs.economy(this)?"Экономный режим включён. Ваше оформление сохранено.":"Обычный режим: прежнее оформление восстановлено.";
            render();requestPerformance(false);
        });mode.toggle=PerformancePrefs.economy(this);
        if(performance!=null){
            row("ОЗУ устройства","Доступно "+measured(performance.availableRam)+" из "+measured(performance.totalRam)+(performance.lowMemory?" · Android сообщает о нехватке":""),SettingsGlyph.SETTINGS,null);
            row("Память TV Home","Примерно "+measured(performance.appPss),SettingsGlyph.HOME,null);
            row("Свободное место",measured(performance.availableStorage)+" из "+measured(performance.totalStorage),SettingsGlyph.SETTINGS,null);
            row("Собственный кэш","Изображения в памяти: "+measured(performance.imageCacheBytes)+" · временные файлы: "+(performance.cacheIncomplete?"не менее ":"")+measured(performance.cacheBytes),SettingsGlyph.PICTURE,null);
        }else{
            // Keep action positions stable while the first asynchronous snapshot is being read.
            // Otherwise a focused cache button can become a non-focusable statistic row.
            String waiting=maintenanceBusy?"Читаем показатели…":"Обновите показатели";
            row("ОЗУ устройства",waiting,SettingsGlyph.SETTINGS,null);
            row("Память TV Home",waiting,SettingsGlyph.HOME,null);
            row("Свободное место",waiting,SettingsGlyph.SETTINGS,null);
            row("Собственный кэш",waiting,SettingsGlyph.PICTURE,null);
        }
        row("Обновить показатели",maintenanceStatus,SettingsGlyph.SETTINGS,()->requestPerformance(false));
        row("Очистить кэш TV Home","Изображения и временные файлы; обои и настройки сохранятся",SettingsGlyph.PICTURE,()->requestPerformance(true));
        row("Приложения телевизора","Закрытие и удаление — в системных настройках Android",SettingsGlyph.APPS,()->system(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        row("Память телевизора","Управление местом в системных настройках",SettingsGlyph.SETTINGS,()->system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
    }
    private void requestPerformance(boolean clear){
        if(maintenanceBusy)return;
        maintenanceBusy=true;long token=++maintenanceGeneration;
        Context application=getApplicationContext();
        if(clear){PerformancePrefs.clearImageCaches();maintenanceStatus="Очищаем собственный кэш…";}
        else maintenanceStatus="Читаем показатели…";
        if(page.equals("performance"))render();
        maintenance.execute(()->{
            PerformanceSnapshot snapshot=null;String message;
            try{
                OwnCache.Result removed=clear?OwnCache.clear(application.getCacheDir()):null;
                snapshot=PerformanceSnapshot.read(application);
                message=clear?"Кэши изображений сброшены; удалено "+PerformanceSnapshot.size(application,removed.bytes)+(removed.incomplete?". Часть файлов осталась.":" временных файлов."):"Снимок обновлён. Постоянного мониторинга нет.";
            }catch(Exception failure){message="Не удалось прочитать или очистить кэш. Можно повторить.";}
            final PerformanceSnapshot ready=snapshot;final String status=message;
            maintenanceResults.post(()->{if(isDestroyed()||token!=maintenanceGeneration)return;maintenanceBusy=false;performance=ready;maintenanceStatus=status;if(page.equals("performance"))render();});
        });
    }
    private String ordinaryWallpaperTitle(boolean ambient){
        org.json.JSONArray photos=PhotoBackdrop.catalog(this,ambient);
        int selected=Math.max(0,Math.min(photos.length()-1,prefs.getInt(PhotoBackdrop.selectionKey(ambient),0)));
        org.json.JSONObject photo=photos.optJSONObject(selected);
        return photo==null?"Выбрать фотографию":photo.optString("name","Выбрать фотографию");
    }
    private String liveSummary(boolean ambient){
        if(!ambient)return ordinaryWallpaperTitle(false);
        return LiveWallpapers.enabled(this,ambient)
            ? "Живые · "+LiveWallpapers.title(this,LiveWallpapers.selected(this,ambient))
            : "Обычные · "+ordinaryWallpaperTitle(ambient);
    }
    private void wallpaperType(boolean ambient){
        if(!ambient){open("home-wallpapers");return;}
        String route=ambient?"wallpaper-type:saver":"wallpaper-type:home";
        builders.put(route,()->{
            title="Тип обоев";
            description="Для каждого типа сохраняется свой фон. Настройка относится только к выбранному экрану.";
            boolean live=LiveWallpapers.enabled(this,ambient);
            Row ordinary=row("Обычные","18 фотографий",SettingsGlyph.PICTURE,()->{
                LiveWallpapers.setEnabled(this,ambient,false);onBackPressed();
            });
            ordinary.checked=!live;
            Row animated=row("Живые",LiveWallpapers.count(this)+" сцен · отдельная коллекция",SettingsGlyph.PICTURE,()->{
                LiveWallpapers.setEnabled(this,ambient,true);onBackPressed();
            });
            animated.checked=live;
        });
        focusByPage.put(route,LiveWallpapers.enabled(this,ambient)?1:0);
        open(route);
    }
    private void buildHomeWallpaperPage(){
        title="Обои главного экрана";description="Выберите фотографию и настройте её автоматическую смену.";
        row("Выбрать обои",ordinaryWallpaperTitle(false)+" · "+PhotoBackdrop.catalog(this,false).length()+" фото",SettingsGlyph.PICTURE,
            ()->startActivity(new Intent(this,WallpaperPickerActivity.class).putExtra(WallpaperPickerActivity.EXTRA_AMBIENT,false)));
        row("Смена обоев",prefs.getInt("home_rotation",0)==0?"Не менять автоматически":seconds(prefs.getInt("home_rotation",0)),SettingsGlyph.PICTURE,()->choice("Смена фона","home_rotation",0,new int[]{0,300,900,1800},new String[]{"Не менять автоматически","Каждые 5 минут","Каждые 15 минут","Каждые 30 минут"}));
    }
    private void buildLivePage(boolean ambient){
        if(!ambient){buildHomeWallpaperPage();return;}
        title="Обои скринсейвера";description="Фотографии, интервал смены и эффект перехода. Главный экран и скринсейвер сохраняют свои обои отдельно.";
        row("Выбрать обои",ordinaryWallpaperTitle(true)+" · "+PhotoBackdrop.catalog(this,true).length()+" фото",SettingsGlyph.PICTURE,
            ()->startActivity(new Intent(this,WallpaperPickerActivity.class).putExtra(WallpaperPickerActivity.EXTRA_AMBIENT,true)));
        row("Смена обычных обоев",prefs.getInt("saver_rotation",60)==0?"Не менять автоматически":seconds(prefs.getInt("saver_rotation",60)),SettingsGlyph.PICTURE,()->choice("Смена обоев","saver_rotation",60,new int[]{0,30,60,180,300,600},new String[]{"Не менять автоматически","30 секунд","1 минута","3 минуты","5 минут","10 минут"}));
        toggle("Эффект рассыпания","При смене обоев скринсейвера",SettingsGlyph.PICTURE,DustTransitionView.PREFERENCE,true);
        row("Предпросмотр","Посмотреть скринсейвер сейчас",9,()->startActivity(new Intent(this,AmbientActivity.class)));
    }
    private void render(){
        focused=focusByPage.getOrDefault(page,0);buildPage();
        if(page.equals("inputs")){
            int selected=-1;
            if(focusedInputKey!=null)for(int i=0;i<rows.size();i++)if(focusedInputKey.equals(rows.get(i).key)){selected=i;break;}
            if(selected<0&&focusedInputKey!=null)for(int i=0;i<rows.size();i++)if("inputs-refresh".equals(rows.get(i).key)){selected=i;break;}
            if(selected<0)for(int i=0;i<rows.size();i++)if(rows.get(i).action!=null){selected=i;break;}
            focused=Math.max(0,selected);focusByPage.put(page,focused);
        }
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.HORIZONTAL);root.setBackgroundColor(0xff101419);root.setPadding(dp(48),dp(30),dp(42),dp(30));root.setClipChildren(false);
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.VERTICAL);heading.setPadding(dp(8),dp(38),dp(36),0);root.addView(heading,new LinearLayout.LayoutParams(dp(300),-1));
        TextView back=text("‹  Настройки",13,MUTED,400);back.setPadding(0,0,0,dp(22));heading.addView(back);back.setOnClickListener(v->onBackPressed());
        TextView name=text(title,page.equals("performance")?24:32,WHITE,500);heading.addView(name,new LinearLayout.LayoutParams(-1,-2));
        TextView caption=text(description,14,MUTED,400);caption.setLineSpacing(dp(4),1);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(18);heading.addView(caption,cp);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setClipChildren(false);scroll.setVerticalScrollBarEnabled(false);root.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(dp(6),dp(6),dp(6),dp(6));list.setClipChildren(false);scroll.addView(list);
        View focusView=null;
        for(int i=0;i<rows.size();i++){Row r=rows.get(i);final int index=i;
            LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(18),dp(10),dp(18),dp(10));item.setFocusable(r.action!=null);item.setClickable(r.action!=null);item.setBackground(shape(0,14));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(r.previewPack==null?68:116));lp.topMargin=dp(3);lp.bottomMargin=dp(3);list.addView(item,lp);
            ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setImageDrawable(r.icon==null?new SettingsGlyph(r.glyph):r.icon);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(24),dp(24));ip.rightMargin=dp(18);item.addView(icon,ip);
            LinearLayout labels=new LinearLayout(this);labels.setOrientation(LinearLayout.VERTICAL);item.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView primary=text(r.title,17,WHITE,500);primary.setSingleLine();primary.setEllipsize(android.text.TextUtils.TruncateAt.END);labels.addView(primary);
            TextView secondary=text(r.summary,12,MUTED,400);secondary.setSingleLine();secondary.setEllipsize(android.text.TextUtils.TruncateAt.END);if(r.font!=null){secondary.setTypeface(TclTypography.face(this,r.font,400));TclTypography.variation(secondary,r.font,400);}if(!r.summary.isEmpty()){LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(3);labels.addView(secondary,sp);}
            if(r.previewPack!=null){
                LinearLayout preview=new LinearLayout(this);preview.setGravity(Gravity.CENTER_VERTICAL);preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(34));pp.topMargin=dp(8);labels.addView(preview,pp);
                List<String> sample=dockPackages();if(sample.isEmpty())sample=PublicApps.defaultDockPackages(this);
                for(int j=0;j<Math.min(6,sample.size());j++){
                    String pkg=sample.get(j);ImageView app=new ImageView(this);app.setScaleType(ImageView.ScaleType.FIT_CENTER);app.setImageDrawable(new AppTileDrawable(pkg,IconPacks.icon(this,pkg,r.previewPack),r.previewPack.equals("original")));
                    LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(32),dp(32));ap.rightMargin=dp(10);preview.addView(app,ap);
                }
            }
            TextView arrow=null;
            if(r.toggle!=null||r.checked!=null){View indicator=new PreferenceIndicator(this,r.toggle,r.checked);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(42),dp(26));rp.leftMargin=dp(12);item.addView(indicator,rp);}
            else if(r.action!=null){arrow=text("›",24,MUTED,400);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(22),-2);ap.leftMargin=dp(12);item.addView(arrow,ap);}
            final TextView trailing=arrow;
            item.setOnFocusChangeListener((v,f)->{animateFocus(item,f,primary,secondary,r.icon==null?icon:null,trailing);if(f){focused=index;focusByPage.put(page,index);if(page.equals("inputs"))focusedInputKey=r.key;if(r.previewPack!=null)caption.setText(r.summary+"\n\n"+IconPacks.coverage(this,r.previewPack,dockPackages())+"\n\nЕсли значка нет в паке, используется оригинальная иконка приложения.");}});
            if(r.action!=null)item.setOnClickListener(v->{focused=index;focusByPage.put(page,index);if(page.equals("inputs"))focusedInputKey=r.key;r.action.run();});if(i==focused&&r.action!=null)focusView=item;
        }
        setContentView(root);
        if(animatePage&&!PerformancePrefs.economy(this)){scroll.setAlpha(0);scroll.setTranslationX(dp(10)*pageDirection);scroll.animate().alpha(1).translationX(0).setDuration(170).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();}animatePage=false;
        View selected=focusView;if(selected!=null)selected.post(selected::requestFocus);
        observeInputs();
    }
    private void animateFocus(LinearLayout row,boolean focused,TextView title,TextView summary,ImageView icon,TextView arrow){
        Object prior=row.getTag();if(prior instanceof android.animation.ValueAnimator)((android.animation.ValueAnimator)prior).cancel();
        GradientDrawable background=(GradientDrawable)row.getBackground();int from=background.getColor()==null?0:background.getColor().getDefaultColor();int to=focused?0xffdce8ee:0;
        if(PerformancePrefs.economy(this)){background.setColor(to);title.setTextColor(focused?0xff121b22:WHITE);summary.setTextColor(focused?0xff3e505d:MUTED);if(icon!=null)icon.setColorFilter(focused?0xff16232e:WHITE);if(arrow!=null)arrow.setTextColor(focused?0xff253945:MUTED);row.animate().cancel();row.setTranslationX(focused?dp(2):0);row.setTag(null);return;}
        int titleFrom=title.getCurrentTextColor(),summaryFrom=summary.getCurrentTextColor();
        android.animation.ArgbEvaluator blend=new android.animation.ArgbEvaluator();android.animation.ValueAnimator motion=android.animation.ValueAnimator.ofFloat(0,1);motion.setDuration(140);
        motion.addUpdateListener(value->{float f=(float)value.getAnimatedValue();background.setColor((int)blend.evaluate(f,from,to));title.setTextColor((int)blend.evaluate(f,titleFrom,focused?0xff121b22:WHITE));summary.setTextColor((int)blend.evaluate(f,summaryFrom,focused?0xff3e505d:MUTED));if(icon!=null)icon.setColorFilter((int)blend.evaluate(f,titleFrom,focused?0xff16232e:WHITE));if(arrow!=null)arrow.setTextColor((int)blend.evaluate(f,summaryFrom,focused?0xff253945:MUTED));});
        row.setTag(motion);motion.start();row.animate().translationX(focused?dp(2):0).setDuration(140).start();
    }
    private static final class PreferenceIndicator extends View {
        private final Boolean toggle,checked;private final Paint p=new Paint(3);
        PreferenceIndicator(Context c,Boolean toggle,Boolean checked){super(c);this.toggle=toggle;this.checked=checked;}
        @Override protected void onDraw(Canvas canvas){float d=getResources().getDisplayMetrics().density;canvas.save();canvas.translate((getWidth()-40*d)/2,(getHeight()-24*d)/2);canvas.scale(d,d);
            if(toggle!=null){p.setColor(toggle?0xff4ba898:0xff667581);canvas.drawRoundRect(1,2,39,22,10,10,p);p.setColor(0xfff1f7fa);canvas.drawCircle(toggle?29:11,12,7,p);}
            else{p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xff54b7a4);canvas.drawCircle(20,12,9,p);p.setStyle(Paint.Style.FILL);if(Boolean.TRUE.equals(checked))canvas.drawCircle(20,12,5,p);}canvas.restore();}
    }
    private List<String> dockPackages(){String value=prefs.getString("dock",PublicApps.defaultDock(this));List<String> list=new ArrayList<>();for(String pkg:value.split(","))if(!pkg.isEmpty()&&!list.contains(pkg))list.add(pkg);return list;}
    private void saveDock(List<String> list){prefs.edit().putString("dock",String.join(",",list)).apply();}
    private void move(int step){List<String> list=dockPackages();int at=list.indexOf(targetPackage),next=at+step;if(at>=0&&next>=0&&next<list.size()){Collections.swap(list,at,next);saveDock(list);}finish();}
    private String label(String pkg){try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}}
    private List<String> apps(){Set<String> found=new HashSet<>();for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER})for(ResolveInfo info:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0))if(!info.activityInfo.packageName.equals(getPackageName()))found.add(info.activityInfo.packageName);List<String> list=new ArrayList<>(found);list.sort((a,b)->label(a).compareToIgnoreCase(label(b)));return list;}
    private void launch(String pkg){if(AppOpener.open(this,pkg))finish();else toast("Приложение недоступно");}
    private void system(String action){try{startActivity(new Intent(action));}catch(Exception e){toast("Этот раздел недоступен на телевизоре");}}
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
    @Override public void onBackPressed(){if(history.isEmpty())finish();else{page=history.pop();animatePage=true;pageDirection=-1;render();}}
    @Override public void finish(){setResult(RESULT_OK);super.finish();overridePendingTransition(PerformancePrefs.economy(this)?0:R.anim.tcl_page_enter,PerformancePrefs.economy(this)?0:R.anim.tcl_page_exit);}
    @Override protected void onStart(){super.onStart();settingsVisible=true;observeInputs();}
    @Override protected void onStop(){settingsVisible=false;stopObservingInputs();super.onStop();}
    @Override protected void onResume(){super.onResume();if(firstResume){firstResume=false;return;}render();if(page.equals("performance"))requestPerformance(false);}
    @Override protected void onDestroy(){stopObservingInputs();maintenanceGeneration++;maintenance.shutdownNow();maintenanceResults.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(VisualizationAccess.result(this,request,results))render();}
}
