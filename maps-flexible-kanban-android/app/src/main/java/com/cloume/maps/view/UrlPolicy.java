package com.cloume.maps.view;

import java.net.URI;

final class UrlPolicy {
    static boolean sameOrigin(String configured, String current) {
        try {
            URI a = new URI(configured), b = new URI(current);
            String scheme = a.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)))
                return false;
            return scheme.equalsIgnoreCase(b.getScheme())
                    && a.getHost() != null
                    && a.getHost().equalsIgnoreCase(b.getHost())
                    && port(a) == port(b);
        } catch (Exception invalid) {
            return false;
        }
    }

    static String origin(String url) {
        try {
            URI uri = new URI(url);
            if (!sameOrigin(url, url)) return null;
            return new URI(uri.getScheme(), null, uri.getHost(), port(uri), null, null, null)
                    .toString();
        } catch (Exception invalid) {
            return null;
        }
    }

    static boolean acceptsBridge(
            String configured, String current, String source, boolean mainFrame) {
        return mainFrame && sameOrigin(configured, current) && sameOrigin(configured, source);
    }

    private static int port(URI uri) {
        return uri.getPort() >= 0
                ? uri.getPort()
                : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
    }
}
