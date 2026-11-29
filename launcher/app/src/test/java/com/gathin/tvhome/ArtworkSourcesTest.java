package com.gathin.tvhome;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkSourcesTest {
    private static final String IMAGE = "ab67616d0000b273a2936a258ab6a7f67d7f2c2d";
    private static final String PATH = "/image/" + IMAGE;
    private static final String ORIGINAL = "https://i.scdn.co" + PATH;

    private static void unchanged(String address) {
        assertEquals(Collections.singletonList(address), ArtworkSources.candidates(address));
    }

    @Test public void exactSpotifyImageTriesBothAlternateCdnsBeforeTheOriginal() {
        assertEquals(Arrays.asList("https://image-cdn-fa.spotifycdn.com" + PATH,
                "https://image-cdn-ak.spotifycdn.com" + PATH, ORIGINAL),
                ArtworkSources.candidates(ORIGINAL));
    }

    @Test public void preservesTheExactIdentifierAndOriginalAddress() {
        String path = "/image/" + IMAGE.toUpperCase(java.util.Locale.ROOT);
        String original = "HTTPS://I.SCDN.CO" + path;
        assertEquals(Arrays.asList("https://image-cdn-fa.spotifycdn.com" + path,
                "https://image-cdn-ak.spotifycdn.com" + path, original),
                ArtworkSources.candidates(original));
    }

    @Test public void otherProvidersAndAlreadyAlternateOriginsAreUnchanged() {
        unchanged("https://example.com" + PATH);
        unchanged("https://image-cdn-fa.spotifycdn.com" + PATH);
        unchanged("https://image-cdn-ak.spotifycdn.com" + PATH);
        unchanged("content://music/album/42");
        unchanged("android.resource://example/drawable/cover");
    }

    @Test public void hostLookalikesCannotSelectSpotifyAlternates() {
        unchanged("https://i.scdn.co.example.com" + PATH);
        unchanged("https://evil-i.scdn.co" + PATH);
        unchanged("https://i.scdn.co." + PATH);
        unchanged("https://i%2escdn.co" + PATH);
    }

    @Test public void nonHttpsSchemesAreUnchanged() {
        unchanged("http://i.scdn.co" + PATH);
        unchanged("ftp://i.scdn.co" + PATH);
        unchanged("//i.scdn.co" + PATH);
    }

    @Test public void explicitPortsAndUserInformationAreUnchanged() {
        unchanged("https://i.scdn.co:443" + PATH);
        unchanged("https://i.scdn.co:8443" + PATH);
        unchanged("https://i.scdn.co:" + PATH);
        unchanged("https://user@i.scdn.co" + PATH);
        unchanged("https://i.scdn.co@other.example" + PATH);
        unchanged("https://user:password@i.scdn.co" + PATH);
    }

    @Test public void queriesAndFragmentsArePreservedWithoutRewriting() {
        unchanged(ORIGINAL + "?token=secret");
        unchanged(ORIGINAL + "?");
        unchanged(ORIGINAL + "#cover");
        unchanged(ORIGINAL + "#");
    }

    @Test public void onlyTheExactFortyHexDigitImagePathIsRewritten() {
        unchanged("https://i.scdn.co/image/" + IMAGE.substring(1));
        unchanged("https://i.scdn.co/image/" + IMAGE + "0");
        unchanged("https://i.scdn.co/image/" + IMAGE.substring(1) + "z");
        unchanged(ORIGINAL + "/");
        unchanged("https://i.scdn.co/other/" + IMAGE);
        unchanged("https://i.scdn.co/image/%61" + IMAGE.substring(1));
    }

    @Test public void malformedAndEmptyAddressesAreReturnedVerbatim() {
        unchanged("https://i.scdn.co/image/bad%escape");
        unchanged("https://i.scdn.co/image/a cover");
        unchanged("not a URI");
        unchanged("");
        unchanged(null);
    }
}
