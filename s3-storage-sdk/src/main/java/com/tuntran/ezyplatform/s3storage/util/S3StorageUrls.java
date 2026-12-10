package com.tuntran.ezyplatform.s3storage.util;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;

public final class S3StorageUrls {

    private S3StorageUrls() {}

    public static String buildPublicUrl(
        String endpoint,
        String bucket,
        boolean pathStyle,
        String publicBaseUrl,
        String key
    ) {
        String encodedKey = encodeKey(key);
        if (isNotBlank(publicBaseUrl)) {
            return trimTrailingSlashes(publicBaseUrl.trim()) + "/" + encodedKey;
        }
        URI uri = parseHttpUrl(endpoint);
        String basePath = trimTrailingSlashes(uri.getRawPath() == null ? "" : uri.getRawPath());
        String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
        if (pathStyle) {
            return uri.getScheme() + "://" + uri.getHost() + port
                + basePath + "/" + encodeSegment(bucket) + "/" + encodedKey;
        }
        return uri.getScheme() + "://" + bucket + "." + uri.getHost() + port
            + basePath + "/" + encodedKey;
    }

    public static URI parseHttpUrl(String url) {
        if (isBlank(url)) {
            throw new IllegalArgumentException("url must not be blank");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("invalid url: " + url, e);
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("url must start with http:// or https://");
        }
        if (isBlank(uri.getHost())) {
            throw new IllegalArgumentException("url must contain a host: " + url);
        }
        return uri;
    }

    public static String encodeKey(String key) {
        String[] segments = key.split("/", -1);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < segments.length; ++i) {
            if (i > 0) {
                builder.append('/');
            }
            builder.append(encodeSegment(segments[i]));
        }
        return builder.toString();
    }

    public static String encodeSegment(String segment) {
        try {
            return URLEncoder.encode(segment, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String trimTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            --end;
        }
        return value.substring(0, end);
    }
}
