package com.gathin.tvhome;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Alternate Spotify CDN origins for the exact same public image identifier. */
final class ArtworkSources {
    private ArtworkSources() {}

    static List<String> candidates(String address) {
        if (address == null) return Collections.singletonList(null);
        try {
            URI uri = new URI(address);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"i.scdn.co".equalsIgnoreCase(uri.getHost())
                    || !"i.scdn.co".equalsIgnoreCase(uri.getRawAuthority())
                    || uri.getPort() != -1 || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getRawPath() == null
                    || !uri.getRawPath().matches("/image/[a-fA-F0-9]{40}")) {
                return Collections.singletonList(address);
            }
            String path = uri.getRawPath();
            return Arrays.asList("https://image-cdn-fa.spotifycdn.com" + path,
                    "https://image-cdn-ak.spotifycdn.com" + path, address);
        } catch (URISyntaxException e) {
            return Collections.singletonList(address);
        }
    }
}
