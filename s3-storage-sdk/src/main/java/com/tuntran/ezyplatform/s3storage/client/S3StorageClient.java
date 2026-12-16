package com.tuntran.ezyplatform.s3storage.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StoragePublicReadMemo.Outcome;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tuntran.ezyplatform.s3storage.util.S3StoragePolicies;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.constant.HttpMethod;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DEFAULT_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_READ_RETRY_TTL_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_READ_RESULT_TTL_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MIN_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.client.S3ClientUtils.anonymousRead;
import static com.tuntran.ezyplatform.s3storage.client.S3ClientUtils.describe;
import static com.tuntran.ezyplatform.s3storage.client.S3ClientUtils.newProbeName;
import static com.tuntran.ezyplatform.s3storage.client.S3ClientUtils.unquote;
import static com.tuntran.ezyplatform.s3storage.client.S3ClientUtils.withHeaders;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3StorageClient extends EzyLoggable implements AutoCloseable {

    public static final String HEADER_CACHE_CONTROL = "Cache-Control";
    public static final String HEADER_CONTENT_TYPE = "Content-Type";
    public static final String HEADER_COPY_SOURCE = "x-amz-copy-source";
    public static final String HEADER_METADATA_DIRECTIVE = "x-amz-metadata-directive";
    public static final String PROBE_CONTENT_TYPE = "text/plain";
    public static final String PROBE_CACHE_CONTROL = "no-store";
    public static final int ANONYMOUS_READ_TIMEOUT_MILLIS = 10000;
    public static final int BACKGROUND_PROBE_TIMEOUT_MILLIS = 3000;
    public static final int MAX_PROBE_BODY_LENGTH = 1024;
    private static final Set<String> NOT_FOUND_CODES = new HashSet<>(
        Arrays.asList("NoSuchKey", "NoSuchObject", "NotFound", "ResourceNotFound")
    );

    public static final int LIST_MAX_KEYS = 1000;
    public static final long MAX_SINGLE_PUT_BYTES = 5L * 1024 * 1024 * 1024;

    private final S3HttpClient httpClient;
    private final S3StorageSettings settings;
    private final ObjectMapper objectMapper;
    private final String bucket;
    private final String prefix;
    private final S3StoragePublicReadMemo publicReadMemo;

    public S3StorageClient(
        S3HttpClient httpClient,
        S3StorageSettings settings,
        ObjectMapper objectMapper
    ) {
        this(httpClient, settings, objectMapper, System::currentTimeMillis);
    }

    public S3StorageClient(
        S3HttpClient httpClient,
        S3StorageSettings settings,
        ObjectMapper objectMapper,
        LongSupplier clock
    ) {
        this.publicReadMemo = new S3StoragePublicReadMemo(
            clock,
            PUBLIC_READ_RESULT_TTL_MILLIS,
            PUBLIC_READ_RETRY_TTL_MILLIS
        );
        this.httpClient = httpClient;
        this.settings = settings;
        this.objectMapper = objectMapper;
        this.bucket = settings.getBucket().trim();
        this.prefix = S3StorageObjectKeys.normalizePath(settings.getPrefix());
    }

    public String getBucket() {
        return bucket;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getLocation() {
        return S3StorageLocations.locationOf(settings.getEndpoint(), bucket);
    }

    public void putObject(
        File file,
        String key,
        String contentType,
        String cacheControl
    ) {
        if (file.length() > MAX_SINGLE_PUT_BYTES) {
            throw new S3StorageException(
                "object is too large for a single put: " + key + " in bucket: " + bucket
            );
        }
        try {
            httpClient.execute(
                withHeaders(new S3Request(HttpMethod.PUT, key), contentType, cacheControl)
                    .body(file)
            );
        } catch (Exception e) {
            throw newException("put object", key, e);
        }
    }

    public void putObject(
        byte[] bytes,
        String key,
        String contentType,
        String cacheControl
    ) {
        try {
            httpClient.execute(
                withHeaders(new S3Request(HttpMethod.PUT, key), contentType, cacheControl)
                    .body(bytes)
            );
        } catch (Exception e) {
            throw newException("put object", key, e);
        }
    }

    public void copyObject(
        String sourceKey,
        String targetKey,
        String contentType,
        String cacheControl
    ) {
        String actualContentType = contentType;
        if (isBlank(actualContentType)) {
            S3StorageObjectInfo source = statObject(sourceKey);
            if (source == null) {
                throw new S3StorageException("source object not found: " + sourceKey);
            }
            actualContentType = source.getContentType();
        }
        try {
            httpClient.execute(
                withHeaders(
                    new S3Request(HttpMethod.PUT, targetKey)
                        .header(
                            HEADER_COPY_SOURCE,
                            "/" + S3StorageUrls.encodeSegment(bucket)
                                + "/" + S3StorageUrls.encodeKey(sourceKey)
                        )
                        .header(HEADER_METADATA_DIRECTIVE, "REPLACE")
                        .checkErrorBody(true),
                    actualContentType,
                    cacheControl
                )
            );
        } catch (Exception e) {
            throw newException("copy object to: " + targetKey + " from", sourceKey, e);
        }
    }

    public void removeObject(String key) {
        try {
            httpClient.execute(new S3Request(HttpMethod.DELETE, key));
        } catch (Exception e) {
            throw newException("remove object", key, e);
        }
    }

    public S3StorageObjectInfo statObject(String key) {
        try {
            S3Response response = httpClient.execute(new S3Request(HttpMethod.HEAD, key));
            String length = response.getHeader("Content-Length");
            return S3StorageObjectInfo.builder()
                .key(key)
                .size(isBlank(length) ? 0 : Long.parseLong(length.trim()))
                .contentType(response.getHeader(HEADER_CONTENT_TYPE))
                .cacheControl(response.getHeader(HEADER_CACHE_CONTROL))
                .etag(unquote(response.getHeader("ETag")))
                .build();
        } catch (S3ErrorResponseException e) {
            if (NOT_FOUND_CODES.contains(e.getCode())) {
                return null;
            }
            throw newException("stat object", key, e);
        } catch (Exception e) {
            throw newException("stat object", key, e);
        }
    }

    public boolean exists(String key) {
        return statObject(key) != null;
    }

    public String presignedGetUrl(String key) {
        return presignedGetUrl(key, settings.getPresignExpirySeconds());
    }

    public String presignedGetUrl(String key, int expirySeconds) {
        return presign(HttpMethod.GET, "presign object", key, expirySeconds);
    }

    public String presignedPutUrl(String key, int expirySeconds) {
        return presign(HttpMethod.PUT, "presign put object", key, expirySeconds);
    }

    private String presign(HttpMethod method, String action, String key, int expirySeconds) {
        try {
            String query = httpClient.presign(
                method,
                key,
                new Date(),
                normalizeExpirySeconds(expirySeconds)
            );
            return httpClient.getEndpoint().url(key, query);
        } catch (Exception e) {
            throw newException(action, key, e);
        }
    }

    public void getObject(String key, OutputStream outputStream) {
        try {
            httpClient.download(key, outputStream);
        } catch (Exception e) {
            throw newException("get object", key, e);
        }
    }

    public List<S3ObjectSummary> listObjects(String keyPrefix) {
        return listObjects(keyPrefix, LIST_MAX_KEYS);
    }

    public List<S3ObjectSummary> listObjects(String keyPrefix, int pageSize) {
        List<S3ObjectSummary> answer = new ArrayList<>();
        String token = null;
        try {
            do {
                S3Request request = new S3Request(HttpMethod.GET, null)
                    .query("list-type", "2")
                    .query("prefix", keyPrefix == null ? "" : keyPrefix)
                    .query("max-keys", String.valueOf(pageSize));
                if (token != null) {
                    request.query("continuation-token", token);
                }
                S3ListPage page = S3Xml.parseListObjects(httpClient.execute(request).getBody());
                answer.addAll(page.getObjects());
                token = page.isTruncated() ? page.getNextContinuationToken() : null;
            } while (token != null);
        } catch (Exception e) {
            throw new S3StorageException(
                "can not list objects: " + keyPrefix + " in bucket: " + bucket
                    + ", " + describe(e),
                e
            );
        }
        return answer;
    }

    private String originUrl(String key) {
        return S3StorageUrls.buildPublicUrl(
            settings.getEndpoint(),
            bucket,
            settings.isPathStyle(),
            null,
            key
        );
    }

    public String publicUrl(String key) {
        return S3StorageUrls.buildPublicUrl(
            settings.getEndpoint(),
            bucket,
            settings.isPathStyle(),
            settings.getPublicBaseUrl(),
            key
        );
    }

    public void testConnection() {
        boolean bucketExists = true;
        try {
            httpClient.execute(new S3Request(HttpMethod.HEAD, null));
        } catch (S3ErrorResponseException e) {
            if ("NoSuchBucket".equals(e.getCode())) {
                bucketExists = false;
            } else {
                throw new S3StorageException(
                    "can not connect to bucket: " + bucket + ", " + describe(e),
                    e
                );
            }
        } catch (Exception e) {
            throw new S3StorageException(
                "can not connect to bucket: " + bucket + ", " + describe(e),
                e
            );
        }
        if (!bucketExists) {
            throw new S3StorageException("bucket not found: " + bucket);
        }
        String probeKey = S3StorageObjectKeys.join(prefix, newProbeName());
        putObject(
            probeKey.getBytes(StandardCharsets.UTF_8),
            probeKey,
            PROBE_CONTENT_TYPE,
            PROBE_CACHE_CONTROL
        );
        removeObject(probeKey);
    }

    public boolean isPublicPrefixReadable() {
        Outcome outcome = probeAnonymousRead(
            S3StorageObjectKeys.publicKeyPrefix(prefix),
            false,
            ANONYMOUS_READ_TIMEOUT_MILLIS,
            0
        );
        if (outcome != Outcome.UNKNOWN) {
            publicReadMemo.record(outcome == Outcome.READABLE);
        }
        return outcome == Outcome.READABLE;
    }

    public boolean canServePublicUrl() {
        Outcome outcome = publicReadMemo.get(
            () -> probeAnonymousRead(
                S3StorageObjectKeys.publicKeyPrefix(prefix),
                false,
                BACKGROUND_PROBE_TIMEOUT_MILLIS,
                BACKGROUND_PROBE_TIMEOUT_MILLIS
            )
        );
        if (outcome == Outcome.UNKNOWN) {
            return !isBlank(settings.getPublicBaseUrl());
        }
        return outcome == Outcome.READABLE;
    }

    public boolean isPrivatePrefixReadable() {
        return probeAnonymousRead(
            S3StorageObjectKeys.visibilityPrefix(prefix, false) + "/",
            true,
            ANONYMOUS_READ_TIMEOUT_MILLIS,
            0
        ) == Outcome.READABLE;
    }

    private Outcome probeAnonymousRead(
        String keyPrefix,
        boolean alsoProbeOrigin,
        int readTimeoutMillis,
        int requestTimeoutMillis
    ) {
        String probeKey = keyPrefix + newProbeName();
        byte[] content = probeKey.getBytes(StandardCharsets.UTF_8);
        try {
            executeProbeRequest(
                withHeaders(
                    new S3Request(HttpMethod.PUT, probeKey),
                    PROBE_CONTENT_TYPE,
                    PROBE_CACHE_CONTROL
                ).body(content),
                requestTimeoutMillis,
                "put object",
                probeKey
            );
            Outcome outcome = anonymousRead(publicUrl(probeKey), content, readTimeoutMillis);
            if (outcome != Outcome.READABLE
                && alsoProbeOrigin
                && !isBlank(settings.getPublicBaseUrl())
                && anonymousRead(originUrl(probeKey), content, readTimeoutMillis)
                == Outcome.READABLE
            ) {
                return Outcome.READABLE;
            }
            return outcome;
        } finally {
            try {
                executeProbeRequest(
                    new S3Request(HttpMethod.DELETE, probeKey),
                    requestTimeoutMillis,
                    "remove object",
                    probeKey
                );
            } catch (S3StorageException e) {
                logger.warn("remove probe object: {} error", probeKey, e);
            }
        }
    }

    private void executeProbeRequest(
        S3Request request,
        int timeoutMillis,
        String action,
        String key
    ) {
        try {
            httpClient.execute(request.timeoutMillis(timeoutMillis));
        } catch (Exception e) {
            throw newException(action, key, e);
        }
    }

    public void makePublicPrefixReadable() {
        setBucketPolicy(
            S3StoragePolicies.mergePublicReadStatement(
                objectMapper,
                getBucketPolicy(),
                bucket,
                S3StorageObjectKeys.publicKeyPrefix(prefix)
            )
        );
    }

    public void setBucketPolicy(String policy) {
        try {
            httpClient.execute(
                new S3Request(HttpMethod.PUT, null)
                    .query("policy", "")
                    .header(HEADER_CONTENT_TYPE, "application/json")
                    .body(policy.getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception e) {
            throw new S3StorageException(
                "can not set policy of bucket: " + bucket + ", " + describe(e),
                e
            );
        }
    }

    public String getBucketPolicy() {
        try {
            return httpClient.execute(
                new S3Request(HttpMethod.GET, null).query("policy", "")
            ).getBody();
        } catch (S3ErrorResponseException e) {
            if ("NoSuchBucketPolicy".equals(e.getCode())) {
                return "";
            }
            throw new S3StorageException(
                "can not get policy of bucket: " + bucket + ", " + describe(e),
                e
            );
        } catch (Exception e) {
            throw new S3StorageException(
                "can not get policy of bucket: " + bucket + ", " + describe(e),
                e
            );
        }
    }

    @Override
    public void close() {
        publicReadMemo.close();
    }

    public static int normalizeExpirySeconds(int expirySeconds) {
        if (expirySeconds <= 0) {
            return DEFAULT_PRESIGN_EXPIRY_SECONDS;
        }
        return Math.max(
            MIN_PRESIGN_EXPIRY_SECONDS,
            Math.min(expirySeconds, MAX_PRESIGN_EXPIRY_SECONDS)
        );
    }

    private S3StorageException newException(String action, String key, Exception e) {
        return new S3StorageException(
            "can not " + action + ": " + key + " in bucket: " + bucket + ", " + describe(e),
            e
        );
    }
}
