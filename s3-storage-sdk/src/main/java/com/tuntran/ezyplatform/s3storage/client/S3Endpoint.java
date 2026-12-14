package com.tuntran.ezyplatform.s3storage.client;

import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;

import java.net.URI;
import java.util.Locale;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3Endpoint {

    private static final String AWS_GLOBAL_HOST = "s3.amazonaws.com";
    private static final String DEFAULT_REGION = "us-east-1";

    private final String scheme;
    private final String host;
    private final int port;
    private final String basePath;
    private final String bucket;
    private final boolean pathStyle;

    public S3Endpoint(S3StorageSettings settings) {
        URI uri = S3StorageUrls.parseHttpUrl(settings.getEndpoint());
        this.scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        this.port = normalizePort(scheme, uri.getPort());
        this.basePath = S3StorageUrls.trimTrailingSlashes(
            uri.getRawPath() == null ? "" : uri.getRawPath()
        );
        this.bucket = settings.getBucket().trim();
        this.host = resolveHost(uri.getHost().toLowerCase(Locale.ROOT), settings.getRegion());
        this.pathStyle = settings.isPathStyle()
            || ("https".equals(scheme) && bucket.indexOf('.') >= 0);
    }

    private static String resolveHost(String host, String region) {
        String trimmed = region == null ? "" : region.trim();
        if (AWS_GLOBAL_HOST.equals(host)
            && !isBlank(trimmed)
            && !DEFAULT_REGION.equals(trimmed)
        ) {
            return "s3." + trimmed + ".amazonaws.com";
        }
        return host;
    }

    private static int normalizePort(String scheme, int port) {
        if (port == -1
            || ("http".equals(scheme) && port == 80)
            || ("https".equals(scheme) && port == 443)
        ) {
            return -1;
        }
        return port;
    }

    public boolean isPathStyle() {
        return pathStyle;
    }

    public String hostHeader() {
        String effectiveHost = pathStyle ? host : bucket + "." + host;
        return port == -1 ? effectiveHost : effectiveHost + ":" + port;
    }

    public String canonicalUri(String key) {
        if (pathStyle) {
            String bucketPath = basePath + "/" + S3StorageUrls.encodeSegment(bucket);
            return key == null ? bucketPath : bucketPath + "/" + S3StorageUrls.encodeKey(key);
        }
        return key == null
            ? basePath + "/"
            : basePath + "/" + S3StorageUrls.encodeKey(key);
    }

    public String url(String key, String canonicalQuery) {
        String url = scheme + "://" + hostHeader() + canonicalUri(key);
        return isBlank(canonicalQuery) ? url : url + "?" + canonicalQuery;
    }
}
