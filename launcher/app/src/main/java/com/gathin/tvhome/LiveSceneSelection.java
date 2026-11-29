package com.gathin.tvhome;

import java.util.List;

/** Stable scene identity across catalog appends/reordering; no Android or preference side effects. */
final class LiveSceneSelection {
    static final int LEGACY_COUNT = 20;
    private LiveSceneSelection() {}

    static String idKey(boolean ambient) {
        return (ambient ? "live_saver_" : "live_home_") + "video_id";
    }

    static String legacyIndexKey(boolean ambient) {
        return (ambient ? "live_saver_" : "live_home_") + "video_index";
    }

    static String legacyId(int index) {
        int number = (index >= 0 && index < LEGACY_COUNT ? index : 0) + 1;
        return "hd-" + (number < 10 ? "0" : "") + number;
    }

    static boolean validId(String id) {
        if (id == null || !id.matches("(?:hd|uhd|harry|macos)-(?:0[1-9]|[1-9][0-9]+)")) return false;
        int separator = id.indexOf('-');
        try {
            int number = Integer.parseInt(id.substring(separator + 1));
            return number > 0 && (!id.startsWith("hd-") || number <= LEGACY_COUNT);
        } catch (NumberFormatException ignored) { return false; }
    }

    /** Declared HD rows retain their native Full HD size; UHD namespaces cannot hide an HD proxy. */
    static boolean dimensionsAllowed(String id,int width,int height){
        if(!validId(id)||width<=0||height<=0)return false;
        if(id.startsWith("hd-"))return width==1920&&height==1080;
        return id.startsWith("harry-")||width>=3840&&height>=2160;
    }

    /** Missing future IDs are not changed: a later catalog can restore that exact selection. */
    static int resolve(List<String> ids, String storedId, int legacyIndex) {
        if (ids == null || ids.isEmpty()) return -1;
        if (validId(storedId)) {
            int found = ids.indexOf(storedId);
            if (found >= 0) return found;
        }
        int migrated = ids.indexOf(legacyId(legacyIndex));
        return migrated >= 0 ? migrated : 0;
    }
}
