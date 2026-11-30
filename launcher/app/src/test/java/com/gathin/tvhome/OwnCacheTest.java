package com.gathin.tvhome;

import org.junit.Test;
import java.nio.file.*;
import java.io.IOException;
import static org.junit.Assert.*;

public class OwnCacheTest {
    @Test public void inspectDoesNotDeleteAndClearKeepsRootAndUserFiles() throws Exception {
        Path app=Files.createTempDirectory("own-cache");Path cache=Files.createDirectories(app.resolve("cache/nested"));
        Files.write(cache.resolve("a.tmp"),new byte[13]);Files.write(app.resolve("cache/b.tmp"),new byte[7]);
        Path wallpaper=Files.createDirectories(app.resolve("files/wallpaper-cache")).resolve("selected.image");Files.write(wallpaper,new byte[31]);
        Path prefs=Files.createDirectories(app.resolve("shared_prefs")).resolve("choices.xml");Files.write(prefs,new byte[5]);
        OwnCache.Result before=OwnCache.inspect(app.resolve("cache").toFile());assertEquals(20,before.bytes);assertEquals(2,before.files);assertFalse(before.incomplete);assertTrue(Files.exists(cache.resolve("a.tmp")));
        OwnCache.Result removed=OwnCache.clear(app.resolve("cache").toFile());assertEquals(20,removed.bytes);assertEquals(2,removed.files);assertFalse(removed.incomplete);
        assertTrue(Files.isDirectory(app.resolve("cache")));assertEquals(0,Files.list(app.resolve("cache")).count());
        assertEquals(31,Files.size(wallpaper));assertEquals(5,Files.size(prefs));
    }
    @Test public void linksAreDeletedWithoutFollowingTheirTargets() throws Exception {
        Path app=Files.createTempDirectory("own-cache-link"),cache=Files.createDirectories(app.resolve("cache")),outside=Files.createDirectories(app.resolve("files"));
        Files.write(outside.resolve("selected.image"),new byte[42]);
        Files.createSymbolicLink(cache.resolve("directory-link"),outside);Files.createSymbolicLink(cache.resolve("file-link"),outside.resolve("selected.image"));
        OwnCache.Result result=OwnCache.clear(cache.toFile());assertEquals(0,result.bytes);assertFalse(result.incomplete);assertEquals(42,Files.size(outside.resolve("selected.image")));assertEquals(0,Files.list(cache).count());
    }
    @Test(expected=IOException.class) public void aLinkedCacheRootIsRefused() throws Exception {
        Path root=Files.createTempDirectory("cache-root-link"),target=Files.createDirectories(root.resolve("files"));Files.createSymbolicLink(root.resolve("cache"),target);OwnCache.clear(root.resolve("cache").toFile());
    }
    @Test public void missingCacheIsAnEmptyResult() throws Exception {
        Path root=Files.createTempDirectory("missing-cache");OwnCache.Result result=OwnCache.clear(root.resolve("missing").toFile());assertEquals(0,result.bytes);assertFalse(result.incomplete);assertFalse(Files.exists(root.resolve("missing")));
    }
    @Test public void cancellationDoesNotDeleteFiles() throws Exception {
        Path cache=Files.createTempDirectory("cancel-cache");Files.write(cache.resolve("keep.tmp"),new byte[9]);
        try{Thread.currentThread().interrupt();OwnCache.Result result=OwnCache.clear(cache.toFile());assertTrue(result.incomplete);assertTrue(Files.exists(cache.resolve("keep.tmp")));}finally{Thread.interrupted();}
    }
}
