package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LiveSceneSelectionTest {
    private static List<String> legacy() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 20; i++) ids.add(LiveSceneSelection.legacyId(i));
        return ids;
    }

    @Test public void everyExistingPreferenceStillSelectsItsOriginalHdSceneAfterAppending() {
        List<String> ids = legacy();
        ids.addAll(Arrays.asList("uhd-01", "uhd-02", "harry-01"));
        for (int old = 0; old < 20; old++) {
            int selected = LiveSceneSelection.resolve(ids, null, old);
            assertEquals(old, selected);
            assertEquals(LiveSceneSelection.legacyId(old), ids.get(selected));
        }
    }

    @Test public void storedStableIdOverridesAnObsoleteIntegerPosition() {
        List<String> ids = new ArrayList<>(Arrays.asList("harry-01", "uhd-02", "uhd-01"));
        ids.addAll(legacy());
        assertEquals("uhd-02", ids.get(LiveSceneSelection.resolve(ids, "uhd-02", 4)));
        assertEquals("harry-01", ids.get(LiveSceneSelection.resolve(ids, "harry-01", 15)));
    }

    @Test public void legacyMigrationFindsTheOriginalSceneEvenIfCatalogIsReordered() {
        List<String> ids = legacy();
        Collections.reverse(ids);
        ids.add(0, "uhd-01");
        assertEquals("hd-05", ids.get(LiveSceneSelection.resolve(ids, null, 4)));
        assertEquals("hd-16", ids.get(LiveSceneSelection.resolve(ids, null, 15)));
    }

    @Test public void selectionSurvivesFutureCatalogInsertionAndSorting() {
        List<String> first = legacy(); first.add("uhd-01"); first.add("harry-01");
        String selectedId = first.get(LiveSceneSelection.resolve(first, "uhd-01", 20));
        List<String> changed = new ArrayList<>(first); changed.add("uhd-02"); Collections.sort(changed);
        assertEquals("uhd-01", changed.get(LiveSceneSelection.resolve(changed, selectedId, 20)));
    }

    @Test public void unknownSceneTemporarilyFallsBackWithoutChangingTheStoredIdentity() {
        String stored = "uhd-03";
        List<String> ids = legacy();
        assertEquals("hd-05", ids.get(LiveSceneSelection.resolve(ids, stored, 4)));
        assertEquals("uhd-03", stored);
        ids.add("uhd-03");
        assertEquals("uhd-03", ids.get(LiveSceneSelection.resolve(ids, stored, 4)));
    }

    @Test public void staleGlobalIndexDoesNotTurnIntoAnUnrelatedUhdOrLastHdScene() {
        List<String> ids = new ArrayList<>(Arrays.asList("uhd-01", "harry-01")); ids.addAll(legacy());
        for (int invalid : new int[]{-1, 20, 100, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            assertEquals("hd-01", ids.get(LiveSceneSelection.resolve(ids, "uhd-99", invalid)));
        }
    }

    @Test public void invalidIdUsesThePreviouslyChosenOrdinaryLiveScene() {
        List<String> ids = legacy(); ids.add("uhd-01");
        for (String invalid : Arrays.asList("", "not-an-id", "uhd-00", "../uhd-01", "hd-21", " uhd-01")) {
            assertEquals("hd-16", ids.get(LiveSceneSelection.resolve(ids, invalid, 15)));
        }
    }

    @Test public void missingLegacyEntryUsesTheFirstAvailableScene() {
        assertEquals(0, LiveSceneSelection.resolve(Arrays.asList("uhd-01", "harry-01"), null, 4));
    }

    @Test public void emptyCatalogHasNoSelectableIndex() {
        assertEquals(-1, LiveSceneSelection.resolve(Collections.emptyList(), "hd-05", 4));
        assertEquals(-1, LiveSceneSelection.resolve(null, null, 0));
    }

    @Test public void homeAndSaverHaveDifferentStableAndLegacyStorageKeys() {
        assertEquals("live_home_video_id", LiveSceneSelection.idKey(false));
        assertEquals("live_saver_video_id", LiveSceneSelection.idKey(true));
        assertEquals("live_home_video_index", LiveSceneSelection.legacyIndexKey(false));
        assertEquals("live_saver_video_index", LiveSceneSelection.legacyIndexKey(true));
        assertNotEquals(LiveSceneSelection.idKey(false), LiveSceneSelection.idKey(true));
    }

    @Test public void addingMacosDoesNotChangeAnyOfTheExistingThirtyThreeSelections() {
        List<String> original = legacy();
        for (int number = 1; number <= 12; number++) {
            original.add("uhd-" + (number < 10 ? "0" : "") + number);
        }
        original.add("harry-01");
        List<String> expanded = new ArrayList<>(original);
        for (int number = 1; number <= 8; number++) expanded.add("macos-0" + number);
        for (int old = 0; old < original.size(); old++) {
            assertEquals(old, LiveSceneSelection.resolve(expanded, original.get(old), old));
        }
        for (int old = 0; old < 20; old++) {
            assertEquals(old, LiveSceneSelection.resolve(expanded, null, old));
        }
    }

    @Test public void macosSelectionUsesItsIdentityAfterCatalogReordering() {
        List<String> ids = legacy();
        ids.addAll(Arrays.asList("uhd-01", "harry-01", "macos-01", "macos-02"));
        int stalePosition = ids.indexOf("macos-02");
        Collections.reverse(ids);
        assertEquals("macos-02", ids.get(LiveSceneSelection.resolve(ids, "macos-02", stalePosition)));
    }

    @Test public void temporarilyUnavailableMacosSceneCanRestoreItsStoredSelection() {
        String storedId = "macos-08";
        List<String> ids = legacy();
        assertEquals("hd-01", ids.get(LiveSceneSelection.resolve(ids, storedId, 40)));
        ids.add("macos-08");
        assertEquals("macos-08", ids.get(LiveSceneSelection.resolve(ids, storedId, 40)));
    }

    @Test public void canonicalSceneIdsAcceptAllFourNamespaces() {
        for (String valid : Arrays.asList("hd-01", "hd-09", "hd-10", "hd-20", "uhd-01", "uhd-100", "harry-01", "harry-12", "macos-01", "macos-08", "macos-100")) {
            assertTrue(valid, LiveSceneSelection.validId(valid));
        }
    }

    @Test public void malformedOrNoncanonicalIdsCannotBecomePersistentSelections() {
        for (String invalid : Arrays.asList("hd-00", "hd-21", "hd-1", "uhd-1", "uhd-001", "UHD-01", "harry-00", "macos-00", "macos-1", "macos-001", "MacOS-01", "../macos-01", "other-01", "harry--1", "uhd-99999999999999999999999", "", "https://example.com/video.mp4")) {
            assertFalse(invalid, LiveSceneSelection.validId(invalid));
        }
        assertFalse(LiveSceneSelection.validId(null));
    }

    @Test public void pruningScenesKeepsEveryRetainedStableSelection(){
        List<String> original=legacy();
        for(int i=1;i<=12;i++)original.add("uhd-"+(i<10?"0":"")+i);
        original.add("harry-01");
        for(int i=1;i<=13;i++)original.add("macos-"+(i<10?"0":"")+i);
        List<String> retained=new ArrayList<>(original);
        retained.removeAll(Arrays.asList("hd-01","hd-07","hd-08","hd-09","hd-11","hd-13","hd-14","hd-16","hd-17","hd-18","hd-19","hd-20",
            "uhd-03","uhd-05","uhd-06","uhd-07","uhd-11","macos-07"));
        assertEquals(28,retained.size());
        for(String id:retained)assertEquals(id,retained.get(LiveSceneSelection.resolve(retained,id,original.indexOf(id))));
        assertEquals(15,LiveSceneSelection.resolve(retained,"harry-01",32));
    }

    @Test public void removingAnEarlierHdSceneDoesNotRenumberLegacyIdentity(){
        List<String> retained=Arrays.asList("hd-02","hd-03","hd-04","hd-05","hd-06","hd-10","hd-12","hd-15","harry-01");
        assertEquals("hd-03",retained.get(LiveSceneSelection.resolve(retained,null,2)));
        assertEquals("hd-15",retained.get(LiveSceneSelection.resolve(retained,null,14)));
    }

    @Test public void deletedStableIdIsNotRewrittenAndCanReturnLater(){
        String storedId="macos-07";
        List<String> retained=new ArrayList<>(Arrays.asList("hd-02","harry-01","macos-08"));
        assertEquals("hd-02",retained.get(LiveSceneSelection.resolve(retained,storedId,39)));
        retained.add(storedId);
        assertEquals(storedId,retained.get(LiveSceneSelection.resolve(retained,storedId,39)));
    }

    @Test public void explicitHdAndHarryRowsAreAcceptedWithoutAllowingUhdProxies(){
        assertTrue(LiveSceneSelection.dimensionsAllowed("hd-02",1920,1080));
        assertFalse(LiveSceneSelection.dimensionsAllowed("hd-02",1280,720));
        assertTrue(LiveSceneSelection.dimensionsAllowed("harry-01",1920,1080));
        assertTrue(LiveSceneSelection.dimensionsAllowed("uhd-02",3840,2160));
        assertTrue(LiveSceneSelection.dimensionsAllowed("macos-08",3840,2160));
        assertFalse(LiveSceneSelection.dimensionsAllowed("uhd-02",1920,1080));
        assertFalse(LiveSceneSelection.dimensionsAllowed("macos-08",1920,1080));
        assertFalse(LiveSceneSelection.dimensionsAllowed("harry-01",0,2160));
        assertFalse(LiveSceneSelection.dimensionsAllowed("hd-21",1920,1080));
    }
}
