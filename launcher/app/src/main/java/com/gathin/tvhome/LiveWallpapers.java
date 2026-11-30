package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** An offline scene catalog; ordinary photographs and their choices remain independent. */
final class LiveWallpapers {
    private static volatile Catalog cached;

    private static final class Scene {
        final String id, name, video, thumb, poster, group;
        final int width, height;
        Scene(String id, String name, String video, String thumb, String poster,
                int width, int height, String group) {
            this.id = id; this.name = name; this.video = video; this.thumb = thumb;
            this.poster = poster; this.width = width; this.height = height; this.group = group;
        }
        boolean uhd() { return width >= 3840 && height >= 2160; }
    }

    private static final class Catalog {
        final List<Scene> scenes;
        final List<String> ids;
        Catalog(List<Scene> scenes) {
            this.scenes = Collections.unmodifiableList(new ArrayList<>(scenes));
            List<String> ids = new ArrayList<>();
            for (Scene scene : scenes) ids.add(scene.id);
            this.ids = Collections.unmodifiableList(ids);
        }
    }

    private static Catalog catalog(Context context) {
        Catalog current = cached;
        if (current != null) return current;
        synchronized (LiveWallpapers.class) {
            if (cached == null) cached = loadCatalog(context);
            return cached;
        }
    }

    private static Catalog loadCatalog(Context context) {
        List<Scene> scenes = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        try (InputStream in = context.getAssets().open("live-catalog.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) bytes.write(buffer, 0, count);
            JSONArray entries = new JSONArray(bytes.toString("UTF-8"));
            // The manifest lists the complete collection. Omitted IDs stay deleted, including HD.
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null) continue;
                String id = entry.optString("id", "");
                if (!LiveSceneSelection.validId(id) || ids.contains(id)) continue;
                String name = entry.optString("name", "").trim();
                String video = entry.optString("video_asset", "");
                String thumb = entry.optString("thumb_asset", "");
                String poster = entry.optString("poster_asset", "");
                int width = entry.optInt("width", 0), height = entry.optInt("height", 0);
                if (name.isEmpty() || !LiveSceneSelection.dimensionsAllowed(id,width,height)
                        || !assetPath(video) || !assetPath(thumb) || !assetPath(poster)) continue;
                String group = id.startsWith("hd-") ? "hd" : id.startsWith("harry-") ? "harry"
                    : id.startsWith("macos-") ? "macos" : "4k";
                Scene scene = new Scene(id, name, video, thumb, poster, width, height, group);
                if (!available(context, scene)) continue;
                scenes.add(scene); ids.add(id);
            }
        } catch (Exception failure) {
            // The public beta has an authoritative empty video catalog and no implicit scene fallback.
            Log.w("DMLauncherCatalog", "Video catalog unavailable", failure);
            scenes.clear();
        }
        return new Catalog(scenes);
    }

    private static boolean assetPath(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.indexOf('\\') >= 0 || path.contains("://")) return false;
        for (String part : path.split("/")) if (part.equals(".") || part.equals("..")) return false;
        return true;
    }

    private static boolean available(Context context, Scene scene) {
        try (AssetFileDescriptor video = context.getAssets().openFd(scene.video);
                InputStream thumb = context.getAssets().open(scene.thumb);
                InputStream poster = context.getAssets().open(scene.poster)) {
            return video.getLength() > 0 && thumb.read() != -1 && poster.read() != -1;
        } catch (Exception ignored) { return false; }
    }

    private static String prefix(boolean ambient) { return ambient ? "live_saver_" : "live_home_"; }
    private static SharedPreferences preferences(Context context) {
        SharedPreferences prefs = PhotoBackdrop.prefs(context);
        // Keep the existing one-time migration from the rejected photo-motion collection.
        // Loading or expanding a video catalog never resets already migrated mode flags.
        if (!prefs.getBoolean("live_video_catalog_v1", false)) {
            prefs.edit().putBoolean("live_home_enabled", false).putBoolean("live_saver_enabled", false)
                .putBoolean("live_video_catalog_v1", true).apply();
        }
        return prefs;
    }

    private static Scene scene(Context context, int index) {
        List<Scene> scenes = catalog(context).scenes;
        if(scenes.isEmpty())return null;
        return scenes.get(Math.max(0, Math.min(scenes.size() - 1, index)));
    }
    static int count(Context context) { return catalog(context).scenes.size(); }
    static String title(Context context, int index) { Scene scene=scene(context,index);return scene==null?"Нет доступных сцен":scene.name; }
    static String asset(Context context, int index) { Scene scene=scene(context,index);return scene==null?"":scene.video; }
    static String thumb(Context context, int index) { Scene scene=scene(context,index);return scene==null?"":scene.thumb; }
    static String poster(Context context, int index) { Scene scene=scene(context,index);return scene==null?"":scene.poster; }
    static String quality(Context context, int index) { Scene scene=scene(context,index);return scene==null?"":scene.uhd()?"4K":"Full HD"; }
    static boolean is4k(Context context, int index) { Scene scene=scene(context,index);return scene!=null&&scene.uhd(); }
    static boolean isHarry(Context context, int index) { Scene scene=scene(context,index);return scene!=null&&scene.group.equals("harry"); }
    static boolean isMacos(Context context, int index) { Scene scene=scene(context,index);return scene!=null&&scene.group.equals("macos"); }
    static String category(Context context, int index) { Scene scene=scene(context,index);return scene==null?"":scene.group; }
    static boolean enabled(Context context, boolean ambient) {
        return count(context)>0&&preferences(context).getBoolean(prefix(ambient) + "enabled", false);
    }
    static int selected(Context context, boolean ambient) {
        Catalog catalog = catalog(context);
        if(catalog.ids.isEmpty())return -1;
        SharedPreferences prefs = preferences(context);
        String key = LiveSceneSelection.idKey(ambient);
        String storedId = prefs.getString(key, null);
        int selected = LiveSceneSelection.resolve(catalog.ids, storedId,
            prefs.getInt(LiveSceneSelection.legacyIndexKey(ambient), 0));
        if (!prefs.contains(key)) {
            prefs.edit().putString(key, catalog.ids.get(selected)).apply();
        }
        return selected;
    }
    static void select(Context context, boolean ambient, int index) {
        Catalog catalog = catalog(context);
        if(catalog.ids.isEmpty())return;
        SharedPreferences prefs = preferences(context);
        int selected = Math.max(0, Math.min(catalog.scenes.size() - 1, index));
        prefs.edit().putString(LiveSceneSelection.idKey(ambient), catalog.ids.get(selected))
            .putInt(LiveSceneSelection.legacyIndexKey(ambient), selected)
            .putBoolean(prefix(ambient) + "enabled", true).apply();
    }
    static void setEnabled(Context context, boolean ambient, boolean enabled) {
        preferences(context).edit().putBoolean(prefix(ambient) + "enabled", enabled).apply();
    }
    static String signature(Context context, boolean ambient) {
        if(count(context)==0)return "video2:false:";
        return "video2:" + enabled(context, ambient) + ":" + catalog(context).ids.get(selected(context, ambient));
    }
}
