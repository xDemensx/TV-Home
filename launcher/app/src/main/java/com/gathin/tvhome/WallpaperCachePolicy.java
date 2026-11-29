package com.gathin.tvhome;

import java.util.*;

/** Limits image payloads independently of Android and protects the two active wallpapers. */
final class WallpaperCachePolicy {
    static final long MAX_BYTES=100L*1024*1024;
    static final long MAX_IMAGE_BYTES=16L*1024*1024;
    static final long DOWNLOAD_RESERVE=MAX_IMAGE_BYTES+256*1024;
    static final int MAX_FILES=64;
    static final class Entry {
        final String key;final long bytes,lastUsed;
        Entry(String key,long bytes,long lastUsed){this.key=key;this.bytes=Math.max(0,bytes);this.lastUsed=lastUsed;}
    }
    static List<String> victims(List<Entry> entries,Set<String> protectedKeys,long reserve,int reservedFiles) {
        long allowed=Math.max(0,MAX_BYTES-Math.max(0,reserve)),total=0;int files=entries.size();
        for(Entry e:entries)total+=e.bytes;
        List<Entry> ordered=new ArrayList<>(entries);ordered.sort(Comparator.comparingLong(e->e.lastUsed));List<String> victims=new ArrayList<>();
        for(Entry e:ordered){if(total<=allowed&&files<=MAX_FILES-reservedFiles)break;if(protectedKeys.contains(e.key))continue;victims.add(e.key);total-=e.bytes;files--;}
        if(total>allowed||files>MAX_FILES-reservedFiles)throw new IllegalStateException("Недостаточно места в кэше");
        return victims;
    }
}
