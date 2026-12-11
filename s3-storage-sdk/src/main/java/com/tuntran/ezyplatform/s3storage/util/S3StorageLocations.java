package com.tuntran.ezyplatform.s3storage.util;

import java.util.Locale;

public final class S3StorageLocations {

    private S3StorageLocations() {}

    public static String locationOf(String endpoint, String bucket) {
        return normalizeLocation(stripTrailingSlashes(endpoint.trim()) + "/" + bucket);
    }

    public static String normalizeLocation(String location) {
        String value = location.trim();
        int schemeEnd = value.indexOf("://");
        if (schemeEnd < 0) {
            return stripTrailingSlashes(value);
        }
        String scheme = value.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
        String rest = value.substring(schemeEnd + 3);
        int slash = rest.indexOf('/');
        String authority = (slash < 0 ? rest : rest.substring(0, slash)).toLowerCase(Locale.ROOT);
        String path = slash < 0 ? "" : rest.substring(slash);
        String defaultPort = "https".equals(scheme) ? ":443" : "http".equals(scheme) ? ":80" : null;
        if (defaultPort != null && authority.endsWith(defaultPort)) {
            authority = authority.substring(0, authority.length() - defaultPort.length());
        }
        return stripTrailingSlashes(scheme + "://" + authority + path);
    }

    private static String stripTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            --end;
        }
        return value.substring(0, end);
    }
}
