package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class WallpaperCachePolicyTest {
    private static final long M=1024*1024;
    @Test public void cacheEvictsOldestUnselectedImageBeforeDownload(){List<WallpaperCachePolicy.Entry> items=new ArrayList<>();for(int i=0;i<6;i++)items.add(new WallpaperCachePolicy.Entry("key"+i,16*M,i));List<String> victims=WallpaperCachePolicy.victims(items,new HashSet<>(Arrays.asList("key0","key1")),WallpaperCachePolicy.DOWNLOAD_RESERVE,1);assertEquals(Collections.singletonList("key2"),victims);}
    @Test public void homeAndSaverFilesSurviveRepositoryChanges(){List<WallpaperCachePolicy.Entry> items=Arrays.asList(new WallpaperCachePolicy.Entry("home",16*M,0),new WallpaperCachePolicy.Entry("saver",16*M,1),new WallpaperCachePolicy.Entry("old",80*M,2));assertEquals(Collections.singletonList("old"),WallpaperCachePolicy.victims(items,new HashSet<>(Arrays.asList("home","saver")),0,0));}
    @Test public void manyTinyImagesStillRespectFileCountLimit(){List<WallpaperCachePolicy.Entry> items=new ArrayList<>();for(int i=0;i<65;i++)items.add(new WallpaperCachePolicy.Entry("key"+i,1,i));assertEquals(Arrays.asList("key2","key3"),WallpaperCachePolicy.victims(items,new HashSet<>(Arrays.asList("key0","key1")),0,1));}
    @Test public void noNeedlessDeletionWhenBothBudgetsFit(){assertTrue(WallpaperCachePolicy.victims(Arrays.asList(new WallpaperCachePolicy.Entry("home",16*M,0)),Collections.singleton("home"),WallpaperCachePolicy.DOWNLOAD_RESERVE,1).isEmpty());}
    @Test public void impossibleProtectedBudgetFailsWithoutEvictingCurrentWallpaper(){try{WallpaperCachePolicy.victims(Collections.singletonList(new WallpaperCachePolicy.Entry("home",101*M,0)),Collections.singleton("home"),0,0);fail();}catch(IllegalStateException expected){}}
}
