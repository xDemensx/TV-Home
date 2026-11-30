package com.gathin.tvhome;

import android.content.Context;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** User-initiated checks/downloads owned by the process; no Home-resume checks or auto-install. */
final class AppUpdates {
    @android.annotation.SuppressLint("StaticFieldLeak") // Only the application context is retained.
    private static AppUpdates instance;
    static synchronized AppUpdates get(Context context){if(instance==null)instance=new AppUpdates(context.getApplicationContext());return instance;}
    final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final List<Runnable> listeners=new ArrayList<>();
    private final UpdateHttp http=new UpdateHttp();
    private Future<?> work;
    private volatile long generation;
    private boolean busy;
    private String status="Нажмите «Проверить обновления».";
    private String notesHint="Нажмите «Проверить обновления», чтобы прочитать изменения.";
    private UpdatePolicy.Release release,notesRelease;
    private File ready;
    private AppUpdates(Context context){this.context=context;}
    void subscribe(Runnable changed){if(!listeners.contains(changed))listeners.add(changed);}
    void unsubscribe(Runnable changed){listeners.remove(changed);}
    boolean busy(){return busy;}
    String status(){return status;}
    UpdatePolicy.Release release(){return release;}
    UpdatePolicy.Release notesRelease(){return notesRelease;}
    String notesHint(){return notesHint;}
    boolean ready(){return ready!=null&&ready.isFile();}
    private void changed(){for(Runnable listener:new ArrayList<>(listeners))listener.run();}
    private void post(long ticket,Runnable action){main.post(()->{if(ticket==generation)action.run();});}
    void cancel(){generation++;if(work!=null)work.cancel(true);busy=false;status="Операция отменена. Можно повторить проверку.";if(notesRelease==null)notesHint="Проверка отменена. Повторите проверку, чтобы прочитать изменения.";changed();}
    void check(){
        if(busy)return;long ticket=++generation;busy=true;ready=null;release=null;notesRelease=null;notesHint="Загружаем описание…";status="Проверяем GitHub Releases…";changed();
        work=worker.submit(()->{
            try{
                JSONArray values=new JSONArray(http.releases(()->ticket==generation));List<UpdatePolicy.Release> releases=new ArrayList<>();
                for(int i=0;i<Math.min(30,values.length());i++){
                    JSONObject value=values.optJSONObject(i);if(value==null)continue;String tag=value.optString("tag_name","");if(UpdatePolicy.version(tag)==null)continue;
                    List<UpdatePolicy.Asset> assets=new ArrayList<>();JSONArray list=value.optJSONArray("assets");
                    if(list!=null)for(int n=0;n<Math.min(100,list.length());n++){
                        JSONObject item=list.optJSONObject(n);if(item==null||!"uploaded".equals(item.optString("state")))continue;
                        assets.add(new UpdatePolicy.Asset(item.optString("name",""),item.optString("browser_download_url",""),item.optString("digest",""),item.optLong("size",0)));
                    }
                    releases.add(new UpdatePolicy.Release(tag,value.optBoolean("draft"),value.optBoolean("prerelease"),assets,value.isNull("body")?"":value.optString("body","")));
                }
                UpdatePolicy.Release found=UpdatePolicy.newest(releases,BuildConfig.VERSION_NAME);
                UpdatePolicy.Release description=found!=null?found:UpdatePolicy.installedRelease(releases,BuildConfig.VERSION_NAME);
                String result=found==null?(releases.isEmpty()?(values.length()==0?"В репозитории пока нет опубликованных выпусков DM Launcher.":"Не удалось определить версию выпуска. Проверьте страницу проекта."):"Установлена актуальная версия. Новых обновлений нет.")
                    :found.apk()==null?"Найден выпуск "+found.tag+", но проверяемый APK ещё не прикреплён.":"Доступна новая версия "+found.tag+(found.prerelease?" · бета-выпуск":"")+".";
                post(ticket,()->{release=found;notesRelease=description;notesHint=description==null?"Для установленной версии описание пока не опубликовано.":description.notes.isEmpty()?"Описание изменений для этого выпуска пока не добавлено.":"";busy=false;status=result;changed();});
            }catch(Exception failure){failed(ticket,failure);}
        });
    }
    void download(){
        if(busy||release==null||!UpdatePolicy.newer(release.tag,BuildConfig.VERSION_NAME)||release.apk()==null)return;
        UpdatePolicy.Release selected=release;UpdatePolicy.Asset asset=selected.apk();long ticket=++generation;busy=true;ready=null;status="Скачивание APK · 0%";changed();
        work=worker.submit(()->{
            File part=null;
            try{
                File folder=folder(context);if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Не удалось создать папку обновления");
                File target=file(context,asset.sha256);File[] old=folder.listFiles();if(old!=null)for(File item:old)if(!item.equals(target))item.delete();
                if(!target.isFile()){
                    part=new File(folder,asset.sha256+".part");
                    final int[] posted={-1};final long[] postedAt={0};
                    http.download(asset,part,()->ticket==generation,count->{int percent=(int)(count*100/asset.size);long now=System.nanoTime();if(percent==posted[0]||(percent!=100&&now-postedAt[0]<250_000_000L))return;posted[0]=percent;postedAt[0]=now;post(ticket,()->{status="Скачивание APK · "+percent+"%";changed();});});
                    post(ticket,()->{status="Проверяем APK и подпись…";changed();});
                    UpdateApkVerifier.verify(context,part,selected,asset);UpdateHttp.cancelled(()->ticket==generation);
                    if(!part.renameTo(target))throw new IOException("Не удалось сохранить обновление");
                }
                UpdateApkVerifier.verify(context,target,selected,asset);UpdateHttp.cancelled(()->ticket==generation);
                post(ticket,()->{ready=target;busy=false;status="APK скачан. Версия, контрольная сумма и подпись проверены.";changed();});
            }catch(Exception failure){if(part!=null)part.delete();File target=file(context,asset.sha256);target.delete();failed(ticket,failure);}
        });
    }
    void prepareInstall(Consumer<File> verified){
        if(busy||!ready()||release==null||!UpdatePolicy.newer(release.tag,BuildConfig.VERSION_NAME)||release.apk()==null)return;
        File target=ready;UpdatePolicy.Release selected=release;long ticket=++generation;busy=true;status="Проверяем файл перед установкой…";changed();
        work=worker.submit(()->{try{UpdateApkVerifier.verify(context,target,selected,selected.apk());post(ticket,()->{busy=false;status="Установку подтверждает системный установщик Android.";changed();verified.accept(target);});}catch(Exception failure){target.delete();post(ticket,()->ready=null);failed(ticket,failure);}});
    }
    void installError(){status="Системный установщик недоступен. APK можно установить вручную из GitHub Releases.";changed();}
    private void failed(long ticket,Exception failure){
        String detail=failure.getMessage();
        String message=failure instanceof IOException&&detail!=null&&detail.length()<=180&&detail.matches("(?s).*[А-Яа-я].*")?detail:"Не удалось проверить обновление. Попробуйте ещё раз.";
        if(failure instanceof java.net.SocketTimeoutException||failure instanceof java.net.UnknownHostException||failure instanceof javax.net.ssl.SSLException)message="Нет соединения с GitHub. Проверьте интернет и повторите.";
        final String visible=message;post(ticket,()->{busy=false;status=visible;if(notesRelease==null)notesHint="Не удалось загрузить описание. Повторите проверку.";changed();});
    }
    static File folder(Context context){return new File(context.getFilesDir(),"app-updates");}
    static File file(Context context,String digest){if(!digest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException();return new File(folder(context),digest+".apk");}
}
