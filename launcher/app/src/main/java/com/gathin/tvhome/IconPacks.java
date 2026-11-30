package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline, attributed app artwork. Missing logos always use the original package icon. */
final class IconPacks {
    static void clearMemoryCache(){CACHE.evictAll();}
    static long cachedBytes(){return CACHE.size();}
    static final class Pack {
        final String id,name,description;
        Pack(String id,String name,String description){this.id=id;this.name=name;this.description=description;}
    }
    static final Pack[] ALL={
        new Pack("original","Оригинальные","Родные значки приложений"),
        new Pack("lawnicons","Lawnicons","Контурные значки · Apache-2.0")
    };
    private static Map<String,String> files;
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(8*1024*1024){
        @Override protected int sizeOf(String key,Bitmap bitmap){return bitmap.getAllocationByteCount();}
    };
    static String selected(Context context){
        String id=PhotoBackdrop.prefs(context).getString("icon_pack","original");
        for(Pack pack:ALL)if(pack.id.equals(id))return id;
        return "original";
    }
    static String label(Context context){String id=selected(context);for(Pack pack:ALL)if(pack.id.equals(id))return pack.name;return ALL[0].name;}
    private static String slug(String pkg){
        switch(pkg){
            case "com.google.android.youtube.tv":case "com.google.android.youtube":return "youtube";
            case "com.spotify.tv.android":case "com.spotify.music":return "spotify";
            case "ru.kinopoisk.tv":case "ru.kinopoisk":return "kinopoisk";
            case "ru.yourok.torrserve":return "torrserve";
            case "io.github.romanvht.byedpi":return "byedpi";
            case "top.rootu.lampa":return "lampa";
            case "com.android.vending":return "play_store";
            case "com.netflix.ninja":case "com.netflix.mediaclient":return "netflix";
            case "com.amazon.amazonvideo.livingroom":case "com.amazon.avod.thirdpartyclient":return "prime_video";
            case "org.videolan.vlc":return "vlc";
            case "tv.twitch.android.app":case "tv.twitch.android.viewer":return "twitch";
            case "org.localsend.localsend_app":return "localsend";
            case "com.mxtech.videoplayer.ad":case "com.mxtech.videoplayer.pro":return "mxplayer";
            case "ar.tvplayer.tv":return "tivimate";
            case "ru.start.androidmobile":case "ru.start.androidtv":return "start";
            case "com.mobisystems.fileman":return "filecommander";
            case "com.apkmirror.helper.prod":return "apkmirror";
            case "com.ottplay.ottplay":return "ottplay";
            default:return "";
        }
    }
    private static Map<String,String> files(Context context){
        if(files==null){
            files=new HashMap<>();
            try(InputStream in=context.getAssets().open("icon-packs/manifest.json")){
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                JSONArray catalog=new JSONArray(out.toString("UTF-8"));
                for(int i=0;i<catalog.length();i++){JSONObject item=catalog.getJSONObject(i);files.put(item.getString("pack")+"/"+item.getString("slug"),item.getString("asset"));}
            }catch(Exception ignored){}
        }
        return files;
    }
    static boolean covered(Context context,String pkg,String pack){return pack.equals("original")||files(context).containsKey(pack+"/"+slug(pkg));}
    static String coverage(Context context,String pack,List<String> packages){
        if(pack.equals("original"))return "Все приложения — оригинальные логотипы";
        int count=0;for(String pkg:packages)if(covered(context,pkg,pack))count++;
        return "В доке: "+count+" из "+packages.size()+" · остальные — оригинальные";
    }
    static Drawable icon(Context context,String pkg,String pack){
        if(pack.equals("original")&&pkg.equals("com.google.android.youtube.tv"))return context.getDrawable(R.drawable.brand_youtube);
        String file=files(context).get(pack+"/"+slug(pkg));
        if(!pack.equals("original")&&file!=null){
            Bitmap bitmap=CACHE.get(file);
            if(bitmap==null)try(InputStream in=context.getAssets().open(file)){
                BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;
                options.inSampleSize=context.getResources().getDisplayMetrics().widthPixels>1920?1:2;
                bitmap=BitmapFactory.decodeStream(in,null,options);if(bitmap!=null)CACHE.put(file,bitmap);
            }catch(Exception ignored){}
            if(bitmap!=null){BitmapDrawable drawable=new BitmapDrawable(context.getResources(),bitmap);drawable.setFilterBitmap(true);if(pack.equals("lawnicons"))drawable.setTint(0xffeff6fa);return drawable;}
        }
        try{return context.getPackageManager().getApplicationIcon(pkg);}catch(Exception e){return context.getPackageManager().getDefaultActivityIcon();}
    }
}
