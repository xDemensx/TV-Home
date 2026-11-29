package com.gathin.tvhome;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.util.AtomicFile;
import android.util.LruCache;
import org.json.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Public GitHub sources, offline catalog metadata and bounded private selected-image cache. */
final class WallpaperSources {
    interface Downloaded { void ready(JSONObject entry); void failed(String message); }
    interface Thumbnail { void ready(Bitmap bitmap); }
    private static WallpaperSources instance;
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicLong generation=new AtomicLong();
    private final List<Runnable> listeners=new ArrayList<>();
    private final File directory;
    private final LruCache<String,Bitmap> thumbnails=new LruCache<String,Bitmap>(2*1024*1024){@Override protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}};
    private volatile GitHubWallpaperSource source;
    private volatile List<RemoteWallpaperCatalog.Item> items=Collections.emptyList();
    private volatile Set<String> cached=Collections.emptySet();
    private volatile String status="",license="";
    private volatile long cacheBytes;
    private boolean loading;

    static synchronized WallpaperSources get(Context c){if(instance==null)instance=new WallpaperSources(c.getApplicationContext());return instance;}
    private WallpaperSources(Context c){
        context=c;prefs=c.getSharedPreferences("wallpaper_sources",Context.MODE_PRIVATE);directory=new File(c.getFilesDir(),"wallpaper-cache");
        try{String url=prefs.getString("repository","");if(!url.isEmpty())source=GitHubWallpaperSource.parse(url,prefs.getString("branch",""),prefs.getString("folder",""));}catch(IllegalArgumentException ignored){}
        long token=generation.get();GitHubWallpaperSource selected=source;
        worker.execute(()->{scan();if(selected!=null)loadCatalog(selected,token);main.post(this::notifyChanged);});
    }
    static String summary(Context c){WallpaperSources s=get(c);GitHubWallpaperSource source=s.source;return source==null?"Встроенные · 9 обоев":"GitHub · "+source.owner+"/"+source.repo;}
    static String selectedTitle(Context c,boolean ambient){JSONObject selected=selectedEntry(c,ambient);return selected==null?"":selected.optString("name","");}
    GitHubWallpaperSource source(){return source;}
    List<RemoteWallpaperCatalog.Item> items(){return items;}
    String status(){return status;}
    String license(){return license;}
    long cacheBytes(){return cacheBytes;}
    boolean loading(){return loading;}
    boolean isCached(String key){return cached.contains(key);}
    void subscribe(Runnable listener){if(!listeners.contains(listener))listeners.add(listener);listener.run();}
    void unsubscribe(Runnable listener){listeners.remove(listener);}
    private void notifyChanged(){for(Runnable listener:new ArrayList<>(listeners))listener.run();}

    List<GitHubWallpaperSource> saved(){
        List<GitHubWallpaperSource> saved=new ArrayList<>();
        try{JSONArray values=new JSONArray(prefs.getString("saved","[]"));for(int i=0;i<Math.min(8,values.length());i++){JSONObject value=values.getJSONObject(i);saved.add(GitHubWallpaperSource.parse(value.getString("repository"),value.optString("branch"),value.optString("folder")));}}catch(Exception ignored){}
        return saved;
    }
    private void remember(GitHubWallpaperSource source){
        List<GitHubWallpaperSource> saved=saved();saved.removeIf(item->item.fingerprint().equals(source.fingerprint()));saved.add(0,source);JSONArray values=new JSONArray();
        try{for(int i=0;i<Math.min(8,saved.size());i++){GitHubWallpaperSource item=saved.get(i);values.put(new JSONObject().put("repository",item.repositoryUrl()).put("branch",item.ref).put("folder",item.folder));}}catch(JSONException impossible){throw new IllegalStateException(impossible);}
        prefs.edit().putString("saved",values.toString()).apply();
    }
    void configure(String repository,String branch,String folder){
        GitHubWallpaperSource next=GitHubWallpaperSource.parse(repository,branch,folder);generation.incrementAndGet();source=next;items=Collections.emptyList();license="";remember(next);
        prefs.edit().putString("repository",next.repositoryUrl()).putString("branch",next.ref).putString("folder",next.folder).apply();refresh();
    }
    void useBuiltIn(){generation.incrementAndGet();source=null;items=Collections.emptyList();license="";status="";loading=false;prefs.edit().remove("repository").remove("branch").remove("folder").apply();notifyChanged();}
    void refresh(){
        GitHubWallpaperSource selected=source;if(selected==null)return;long token=generation.incrementAndGet();loading=true;status="Загрузка списка…";notifyChanged();
        worker.execute(()->{
            try{if(items.isEmpty())loadCatalog(selected,token);RemoteWallpaperCatalog.Result result=RemoteWallpaperCatalog.fetch(selected,()->token==generation.get());if(token!=generation.get())return;saveCatalog(selected,result);
                main.post(()->{if(token!=generation.get())return;items=result.items;license=result.license;loading=false;status=items.isEmpty()?"В этой папке нет подходящих изображений":"Найдено: "+items.size()+" · изображения загружаются при выборе";notifyChanged();});
            }catch(Exception|OutOfMemoryError failure){main.post(()->{if(token!=generation.get())return;loading=false;status=message(failure);notifyChanged();});}
        });
    }
    void download(RemoteWallpaperCatalog.Item item,Downloaded callback){
        final long token=generation.get();GitHubWallpaperSource selected=source;
        if(selected==null||!items.contains(item)){callback.failed("Источник изменился");return;}
        worker.execute(()->{
            try{
                File image=imageFile(context,item.key),thumb=thumbFile(context,item.key);
                if(!image.isFile())fetchImage(item,token,image,thumb);
                else if(!thumb.isFile())makeThumbnail(image,thumb);
                if(token!=generation.get())throw new IOException("Источник изменился");
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(image.getPath(),bounds);
                if(!WallpaperSize.accepted(bounds.outWidth,bounds.outHeight))throw new IOException("Нужно статичное изображение не больше 4К");
                image.setLastModified(System.currentTimeMillis());JSONObject entry=new JSONObject().put("id","downloaded-"+item.key).put("name",item.path).put("group","downloaded").put("local_key",item.key).put("width",bounds.outWidth).put("height",bounds.outHeight).put("credit",item.credit()).put("source_page",selected.repositoryUrl());
                scan();main.post(()->{if(token!=generation.get()){callback.failed("Источник изменился");return;}callback.ready(entry);notifyChanged();});
            }catch(Exception|OutOfMemoryError failure){main.post(()->callback.failed(token==generation.get()?message(failure):"Источник изменился"));}
        });
    }
    void thumbnail(String key,Thumbnail callback){
        Bitmap ready=thumbnails.get(key);if(ready!=null){callback.ready(ready);return;}
        if(!cached.contains(key))return;
        worker.execute(()->{Bitmap value=null;try{value=BitmapFactory.decodeFile(thumbFile(context,key).getPath());if(value!=null)thumbnails.put(key,value);}catch(RuntimeException|OutOfMemoryError ignored){}final Bitmap bitmap=value;main.post(()->callback.ready(bitmap));});
    }
    void clearCache(){
        generation.incrementAndGet();loading=false;clearRemoteSelections(context);PhotoBackdrop.invalidateCache();thumbnails.evictAll();status="Кэш очищается…";notifyChanged();
        worker.execute(()->{File[] all=directory.listFiles();if(all!=null)for(File file:all)if(file.getName().matches("[0-9a-f]{64}\\.(?:image|thumb)(?:\\.part)?"))file.delete();scan();main.post(()->{status="Кэш очищен";notifyChanged();});});
    }

    private void fetchImage(RemoteWallpaperCatalog.Item item,long token,File image,File thumb) throws Exception {
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Не удалось создать кэш");
        prune(WallpaperCachePolicy.DOWNLOAD_RESERVE,1);
        File temporary=new File(directory,item.key+".image.part");HttpURLConnection connection=null;
        try{
            connection=RemoteWallpaperCatalog.connect(item.url());if(connection.getContentLengthLong()>WallpaperCachePolicy.MAX_IMAGE_BYTES)throw new IOException("Изображение больше 16 МБ");
            MessageDigest digest=MessageDigest.getInstance("SHA-1");digest.update(("blob "+item.bytes+"\0").getBytes(StandardCharsets.UTF_8));long total=0;
            try(InputStream input=connection.getInputStream();FileOutputStream output=new FileOutputStream(temporary)){
                byte[] buffer=new byte[16384];int n;while((n=input.read(buffer))!=-1){if(token!=generation.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Источник изменился");total+=n;if(total>WallpaperCachePolicy.MAX_IMAGE_BYTES)throw new IOException("Изображение больше 16 МБ");if(total>item.bytes)throw new IOException("Файл изменился или использует Git LFS");digest.update(buffer,0,n);output.write(buffer,0,n);}output.getFD().sync();
            }
            if(total!=item.bytes||!hex(digest.digest()).equals(item.blob))throw new IOException("Файл изменился: обновите список");
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(temporary.getPath(),bounds);
            if(!WallpaperSize.accepted(bounds.outWidth,bounds.outHeight))throw new IOException("Нужно статичное изображение не больше 4К");
            if(token!=generation.get())throw new InterruptedIOException("Источник изменился");
            if(!temporary.renameTo(image))throw new IOException("Не удалось сохранить изображение");makeThumbnail(image,thumb);
            prune(0,0);
        }finally{if(connection!=null)connection.disconnect();temporary.delete();}
    }
    private void makeThumbnail(File image,File output) throws IOException {
        if(output.isFile())return;BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeFile(image.getPath(),options);if(!WallpaperSize.accepted(options.outWidth,options.outHeight))throw new IOException("Неподдерживаемое изображение");
        options.inJustDecodeBounds=false;options.inScaled=false;options.inPreferredConfig=Bitmap.Config.RGB_565;options.inSampleSize=1;while(options.outWidth/options.inSampleSize>640||options.outHeight/options.inSampleSize>360)options.inSampleSize*=2;
        Bitmap bitmap=BitmapFactory.decodeFile(image.getPath(),options);if(bitmap==null)throw new IOException("Не удалось прочитать изображение");Bitmap resized=null;File temporary=new File(output.getPath()+".part");
        try{double scale=Math.min(1,Math.min(320.0/bitmap.getWidth(),180.0/bitmap.getHeight()));resized=Bitmap.createScaledBitmap(bitmap,Math.max(1,(int)(bitmap.getWidth()*scale)),Math.max(1,(int)(bitmap.getHeight()*scale)),true);
            try(FileOutputStream stream=new FileOutputStream(temporary)){if(!resized.compress(Bitmap.CompressFormat.JPEG,82,stream))throw new IOException("Не удалось создать миниатюру");stream.getFD().sync();}
            if(temporary.length()>256*1024||!temporary.renameTo(output))throw new IOException("Не удалось сохранить миниатюру");
        }finally{temporary.delete();if(resized!=null&&resized!=bitmap)resized.recycle();bitmap.recycle();}
    }
    private void prune(long reserve,int reservedFiles) throws IOException {
        List<WallpaperCachePolicy.Entry> entries=new ArrayList<>();File[] all=directory.listFiles();if(all==null)return;
        for(File file:all){String name=file.getName();if(name.matches("[0-9a-f]{64}\\.thumb")&&!imageFile(context,name.substring(0,64)).isFile()){file.delete();continue;}if(name.endsWith(".part")){file.delete();continue;}if(name.matches("[0-9a-f]{64}\\.image")){String key=name.substring(0,64);entries.add(new WallpaperCachePolicy.Entry(key,file.length()+thumbFile(context,key).length(),file.lastModified()));}}
        Set<String> protectedKeys=new HashSet<>();for(boolean ambient:new boolean[]{false,true}){JSONObject entry=selectedEntry(context,ambient);if(entry!=null)protectedKeys.add(entry.optString("local_key"));}
        try{for(String key:WallpaperCachePolicy.victims(entries,protectedKeys,reserve,reservedFiles)){File image=imageFile(context,key);if(image.exists()&&!image.delete())throw new IOException("Не удалось освободить кэш");thumbFile(context,key).delete();}}
        catch(IllegalStateException failure){throw new IOException(failure.getMessage());}
    }
    private void scan(){
        Set<String> keys=new HashSet<>();long bytes=0;File[] all=directory.listFiles();if(all!=null)for(File f:all){if(f.getName().matches("[0-9a-f]{64}\\.(?:image|thumb)"))bytes+=f.length();if(f.getName().matches("[0-9a-f]{64}\\.image"))keys.add(f.getName().substring(0,64));}
        cached=Collections.unmodifiableSet(keys);cacheBytes=bytes;
    }
    private AtomicFile catalogFile(GitHubWallpaperSource source){return new AtomicFile(new File(new File(context.getFilesDir(),"wallpaper-sources"),source.fingerprint()+".json"));}
    private void loadCatalog(GitHubWallpaperSource selected,long token){
        try(FileInputStream in=catalogFile(selected).openRead()){
            if(in.getChannel().size()>512*1024)return;ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>512*1024)return;bytes.write(buffer,0,n);}JSONObject json=new JSONObject(bytes.toString("UTF-8"));
            if(!selected.fingerprint().equals(json.optString("source")))return;JSONArray values=json.getJSONArray("items");if(values.length()>RemoteWallpaperCatalog.MAX_IMAGES)return;List<RemoteWallpaperCatalog.Item> found=new ArrayList<>();for(int i=0;i<values.length();i++){RemoteWallpaperCatalog.Item item=RemoteWallpaperCatalog.Item.fromJson(values.getJSONObject(i));if(!item.owner.equalsIgnoreCase(selected.owner)||!item.repo.equalsIgnoreCase(selected.repo))return;found.add(item);}String notice=json.optString("license","");if(notice.length()>80)return;
            main.post(()->{if(token!=generation.get())return;items=Collections.unmodifiableList(found);license=notice;status=found.isEmpty()?"Список пока пуст":"Сохранённый список · "+found.size();notifyChanged();});
        }catch(Exception ignored){}
    }
    private void saveCatalog(GitHubWallpaperSource selected,RemoteWallpaperCatalog.Result result) throws Exception {
        File catalogs=new File(context.getFilesDir(),"wallpaper-sources");if(!catalogs.isDirectory()&&!catalogs.mkdirs())return;AtomicFile catalogFile=catalogFile(selected);JSONArray values=new JSONArray();for(RemoteWallpaperCatalog.Item item:result.items)values.put(item.json());byte[] bytes=new JSONObject().put("source",selected.fingerprint()).put("license",result.license).put("items",values).toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>512*1024)return;
        FileOutputStream out=null;try{out=catalogFile.startWrite();out.write(bytes);catalogFile.finishWrite(out);out=null;}finally{if(out!=null)catalogFile.failWrite(out);}
        Set<String> keep=new HashSet<>();for(GitHubWallpaperSource item:saved())keep.add(item.fingerprint());File[] stored=catalogs.listFiles();if(stored!=null)for(File file:stored){String name=file.getName();if(name.matches("[0-9a-f]{64}\\.json(?:\\.bak|\\.new)?")&&!keep.contains(name.substring(0,64)))file.delete();}
    }
    private static String selectionKey(boolean ambient){return ambient?"wallpaper_remote_saver":"wallpaper_remote_home";}
    static JSONObject selectedEntry(Context c,boolean ambient){
        String encoded=PhotoBackdrop.prefs(c).getString(selectionKey(ambient),"");if(encoded.isEmpty()||encoded.length()>4096)return null;
        try{JSONObject entry=new JSONObject(encoded);if(GitHubWallpaperSource.cacheKey(entry.optString("local_key"))&&WallpaperSize.accepted(entry.optInt("width"),entry.optInt("height")))return entry;}catch(Exception ignored){}return null;
    }
    static String selectionSignature(Context c,boolean ambient){JSONObject entry=selectedEntry(c,ambient);return entry==null?"":entry.optString("local_key");}
    static void selectRemote(Context c,boolean ambient,JSONObject entry){
        if(!GitHubWallpaperSource.cacheKey(entry.optString("local_key")))return;SharedPreferences.Editor edit=PhotoBackdrop.prefs(c).edit().putString(selectionKey(ambient),entry.toString()).putInt(PhotoBackdrop.selectionKey(ambient),9);if(!ambient)edit.putString("background_mode","photo");edit.apply();
    }
    static void selectBuiltIn(Context c,boolean ambient,int index){
        SharedPreferences.Editor edit=PhotoBackdrop.prefs(c).edit().remove(selectionKey(ambient)).putInt(PhotoBackdrop.selectionKey(ambient),Math.max(0,Math.min(8,index)));if(!ambient)edit.putString("background_mode","photo");edit.apply();
    }
    private static void clearRemoteSelections(Context c){SharedPreferences.Editor edit=PhotoBackdrop.prefs(c).edit();for(boolean ambient:new boolean[]{false,true})if(selectedEntry(c,ambient)!=null)edit.remove(selectionKey(ambient)).putInt(PhotoBackdrop.selectionKey(ambient),0);edit.apply();}
    static File imageFile(Context c,String key){if(!GitHubWallpaperSource.cacheKey(key))throw new IllegalArgumentException("Некорректный файл");return new File(new File(c.getFilesDir(),"wallpaper-cache"),key+".image");}
    static File thumbFile(Context c,String key){if(!GitHubWallpaperSource.cacheKey(key))throw new IllegalArgumentException("Некорректный файл");return new File(new File(c.getFilesDir(),"wallpaper-cache"),key+".thumb");}
    private static String hex(byte[] bytes){StringBuilder result=new StringBuilder();for(byte b:bytes)result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();}
    private static String message(Throwable failure){if(failure instanceof OutOfMemoryError)return "Недостаточно памяти для изображения";if(failure instanceof java.net.UnknownHostException||failure instanceof java.net.SocketTimeoutException||failure instanceof javax.net.ssl.SSLException)return "Нет соединения с GitHub. Попробуйте позже.";String text=failure.getMessage();return failure instanceof IOException&&text!=null&&text.length()<120?text:"Не удалось загрузить. Проверьте подключение и адрес репозитория.";}
}
