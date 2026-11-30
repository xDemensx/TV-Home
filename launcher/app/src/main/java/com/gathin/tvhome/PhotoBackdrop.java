package com.gathin.tvhome;
import android.content.*;import android.graphics.*;import android.os.*;import android.view.*;import android.widget.*;
import org.json.*;import java.io.*;import java.util.concurrent.*;
/** Local photographs with a bounded warm cache and an immediate cold-start preview. */
final class PhotoBackdrop extends SceneBackdrop {
    static final String HOME_SELECTION="wallpaper_index",SAVER_SELECTION="saver_wallpaper_index";
    private static final android.util.LruCache<String,Bitmap> CACHE=new android.util.LruCache<String,Bitmap>(24*1024){
        @Override protected int sizeOf(String key,Bitmap bitmap){return Math.max(1,bitmap.getAllocationByteCount()/1024);}
    };
    // Keep the last Home frame independently of screensaver rotation cache eviction.
    private static Bitmap homeFrame;private static String homeKey="",homeConfigurationKey="";private static int homeSelection=-1,homeIndex;
    private static final java.util.concurrent.atomic.AtomicLong CACHE_GENERATION=new java.util.concurrent.atomic.AtomicLong();
    private final Context context;private final ImageView image;private final DustTransitionView dust;private final boolean ambient,economy;private final int targetWidth,targetHeight;
    private final Handler handler=new Handler(Looper.getMainLooper());private final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private final long interval;private String configuredSignature="";private int index,configuredIndex,displayed=-1;private boolean active,closed,loading,fullFrame;private long generation;
    static JSONArray catalog(Context c){try(InputStream in=c.getAssets().open("wallpapers.json")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);return new JSONArray(out.toString("UTF-8"));}catch(Exception e){return new JSONArray();}}
    static JSONArray catalog(Context c,boolean ambient){JSONArray all=catalog(c);JSONObject selected=WallpaperSources.selectedEntry(c,ambient);if(selected!=null)all.put(selected);return all;}
    static void invalidateCache(){CACHE_GENERATION.incrementAndGet();CACHE.evictAll();homeFrame=null;homeKey="";homeConfigurationKey="";homeSelection=-1;}
    static long cachedBytes(){return CACHE.size()*1024L;}
    private static boolean assetPath(String path){
        if(path.isEmpty()||path.startsWith("/")||path.contains("://")||path.indexOf('\\')>=0)return false;
        for(String part:path.split("/"))if(part.equals(".")||part.equals(".."))return false;
        return true;
    }
    static String imageAsset(Context c,boolean ambient,int index){
        JSONObject entry=catalog(c,ambient).optJSONObject(index);
        return entry==null?"wallpapers/"+id(index)+".webp":entry.optString("image_asset","wallpapers/"+id(index)+".webp");
    }
    static String thumbAsset(Context c,boolean ambient,int index){
        JSONObject entry=catalog(c,ambient).optJSONObject(index);
        return entry==null?"wallpaper-thumbs/"+id(index)+".webp":entry.optString("thumb_asset","wallpaper-thumbs/"+id(index)+".webp");
    }
    static SharedPreferences prefs(Context c){
        SharedPreferences p=c.getSharedPreferences("tcl_home",Context.MODE_PRIVATE);
        // Snapshot the former shared choice once, before either picker can change it.
        // Home retains its existing key; the saver must never follow later Home changes.
        if(!p.contains(SAVER_SELECTION))p.edit().putInt(SAVER_SELECTION,p.getInt(HOME_SELECTION,0)).apply();
        return p;
    }
    static String selectionKey(boolean ambient){return ambient?SAVER_SELECTION:HOME_SELECTION;}
    static String id(int index){return String.format(java.util.Locale.ROOT,"%02d",index+1);}
    private int bounded(int value){return Math.max(0,Math.min(catalog(context,ambient).length()-1,value));}
    private String key(int value){JSONObject entry=catalog(context,ambient).optJSONObject(value);String local=entry==null?"":entry.optString("local_key");return WallpaperFrameKey.of(local.isEmpty()?"asset:"+imageAsset(context,ambient,value):"remote:"+local,economy,targetWidth,targetHeight);}
    PhotoBackdrop(Context c,FrameLayout root,boolean ambient){
        context=c;this.ambient=ambient;economy=PerformancePrefs.economy(c);
        int screenWidth=c.getResources().getDisplayMetrics().widthPixels,screenHeight=c.getResources().getDisplayMetrics().heightPixels;
        float scale=economy?Math.min(1f,Math.min(1280f/Math.max(1,screenWidth),720f/Math.max(1,screenHeight))):1f;
        targetWidth=Math.max(1,Math.round(screenWidth*scale));targetHeight=Math.max(1,Math.round(screenHeight*scale));
        SharedPreferences p=prefs(c);index=bounded(p.getInt(selectionKey(ambient),0));configuredIndex=index;configuredSignature=WallpaperSources.selectionSignature(c,ambient);
        if(!ambient&&homeFrame!=null&&homeSelection==configuredIndex&&homeConfigurationKey.equals(key(configuredIndex))&&homeKey.equals(key(homeIndex)))index=homeIndex;
        interval=economy?0:(ambient?p.getInt("saver_rotation",60):p.getInt("home_rotation",0))*1000L;
        image=new ImageView(c);image.setScaleType(ImageView.ScaleType.CENTER_CROP);root.addView(image,0,new FrameLayout.LayoutParams(-1,-1));
        dust=ambient&&!economy?new DustTransitionView(c):null;if(dust!=null)root.addView(dust,1,new FrameLayout.LayoutParams(-1,-1));
        Bitmap ready=!ambient&&homeKey.equals(key(index))?homeFrame:CACHE.get(key(index));
        if(ready!=null)show(ready,index);else preview(index);
    }
    private void preview(int selected){
        // Private thumbnails are made off-thread during download; the cold preview stays small.
        JSONObject entry=catalog(context,ambient).optJSONObject(selected);String local=entry==null?"":entry.optString("local_key");
        try(InputStream in=local.isEmpty()?context.getAssets().open(thumbAsset(context,ambient,selected)):new FileInputStream(WallpaperSources.thumbFile(context,local))){
            Bitmap bitmap=BitmapFactory.decodeStream(in);if(bitmap!=null){image.setImageBitmap(bitmap);image.setAlpha(1f);displayed=selected;fullFrame=false;}
        }catch(Exception ignored){try(InputStream in=context.getAssets().open("wallpaper-thumbs/01.webp")){image.setImageBitmap(BitmapFactory.decodeStream(in));}catch(Exception noPreview){}}
    }
    private void show(Bitmap bitmap,int selected){
        Bitmap previous=image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable?((android.graphics.drawable.BitmapDrawable)image.getDrawable()).getBitmap():null;
        boolean transition=dust!=null&&active&&fullFrame&&displayed!=selected&&previous!=bitmap&&prefs(context).getBoolean(DustTransitionView.PREFERENCE,true);
        if(dust!=null)dust.cancel();
        image.setImageBitmap(bitmap);image.setAlpha(1f);displayed=selected;fullFrame=true;
        if(transition)dust.begin(previous);
        if(!ambient){homeFrame=bitmap;homeKey=key(selected);homeConfigurationKey=key(configuredIndex);homeSelection=configuredIndex;homeIndex=selected;}
    }
    private final Runnable next=new Runnable(){public void run(){if(!active)return;index=(index+1)%Math.max(1,catalog(context,ambient).length());load();handler.postDelayed(this,interval);}};
    private void load(){
        if(closed||!active||loading||(displayed==index&&fullFrame))return;
        Bitmap ready=CACHE.get(key(index));if(ready!=null){show(ready,index);return;}
        loading=true;final long ticket=generation,cacheTicket=CACHE_GENERATION.get();final int selected=index;final String requestKey=key(selected);JSONObject chosen=catalog(context,ambient).optJSONObject(selected);final String local=chosen==null?"":chosen.optString("local_key");final String asset=imageAsset(context,ambient,selected);final int declaredWidth=chosen==null?3840:chosen.optInt("width",3840),declaredHeight=chosen==null?2160:chosen.optInt("height",2160);
        decoder.execute(()->{
            Bitmap bitmap=null;try(InputStream in=local.isEmpty()?context.getAssets().open(asset):new FileInputStream(WallpaperSources.imageFile(context,local))){
                BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=economy?WallpaperSize.economySampleSize(declaredWidth,declaredHeight,targetWidth,targetHeight):WallpaperSize.sampleSize(declaredWidth,declaredHeight,targetWidth,targetHeight);options.inPreferredConfig=Bitmap.Config.ARGB_8888;
                if(economy){int[] density=WallpaperSize.fitScale(declaredWidth/options.inSampleSize,declaredHeight/options.inSampleSize,targetWidth,targetHeight);if(density!=null){options.inScaled=true;options.inDensity=density[0];options.inTargetDensity=density[1];}}
                bitmap=BitmapFactory.decodeStream(in,null,options);
            }catch(Exception|OutOfMemoryError ignored){}
            final Bitmap result=bitmap;
            handler.post(()->{loading=false;if(result!=null&&cacheTicket==CACHE_GENERATION.get()){CACHE.put(requestKey,result);if(PerformancePrefs.economy(context))CACHE.trimToSize(8*1024);}if(closed||!active)return;if(ticket==generation&&selected==index&&requestKey.equals(key(index))&&result!=null)show(result,selected);else if(ticket!=generation||selected!=index||!requestKey.equals(key(index)))load();});
        });
    }
    void start(){
        if(closed||active)return;int chosen=bounded(prefs(context).getInt(selectionKey(ambient),0));
        String signature=WallpaperSources.selectionSignature(context,ambient);if(chosen!=configuredIndex||!signature.equals(configuredSignature)){configuredIndex=chosen;configuredSignature=signature;index=chosen;fullFrame=false;}
        active=true;load();if(interval>0)handler.postDelayed(next,interval);
    }
    void stop(){active=false;generation++;handler.removeCallbacks(next);if(dust!=null)dust.cancel();}
    void close(){closed=true;stop();image.animate().cancel();image.setImageDrawable(null);decoder.shutdownNow();}
}
