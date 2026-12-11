package com.tuntran.ezyplatform.s3storage.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tuntran.ezyplatform.s3storage.util.S3StoragePolicies;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import io.minio.GetBucketPolicyArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DEFAULT_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MIN_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PROBE_OBJECT_NAME_PREFIX;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3StorageClient extends EzyLoggable implements AutoCloseable {

    public static final String HEADER_CACHE_CONTROL = "Cache-Control";
    public static final String HEADER_CONTENT_TYPE = "Content-Type";
    public static final String HEADER_COPY_SOURCE = "x-amz-copy-source";
    public static final String HEADER_METADATA_DIRECTIVE = "x-amz-metadata-directive";
    public static final String PROBE_CONTENT_TYPE = "text/plain";
    public static final String PROBE_CACHE_CONTROL = "no-store";
    public static final int ANONYMOUS_READ_TIMEOUT_MILLIS = 10000;
    public static final int MAX_PROBE_BODY_LENGTH = 1024;
    private static final Set<String> NOT_FOUND_CODES = new HashSet<>(
        Arrays.asList("NoSuchKey", "NoSuchObject", "NotFound", "ResourceNotFound")
    );

    public static final long MAX_SINGLE_PUT_BYTES = 5L * 1024 * 1024 * 1024;

    private final S3HttpClient httpClient;
    private final MinioClient minioClient;
    private final S3StorageSettings settings;
    private final ObjectMapper objectMapper;
    private final String bucket;
    private final String prefix;

    public S3StorageClient(
        S3HttpClient httpClient,
        MinioClient minioClient,
        S3StorageSettings settings,
        ObjectMapper objectMapper
    ) {
        this.httpClient = httpClient;
        this.minioClient = minioClient;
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
        try {
            return minioClient.getPresignedObjectUrl(
                GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucket)
                    .object(key)
                    .expiry(normalizeExpirySeconds(expirySeconds))
                    .build()
            );
        } catch (Exception e) {
            throw newException("presign object", key, e);
        }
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
        return isAnonymouslyReadable(S3StorageObjectKeys.publicKeyPrefix(prefix), false);
    }

    public boolean isPrivatePrefixReadable() {
        return isAnonymouslyReadable(
            S3StorageObjectKeys.visibilityPrefix(prefix, false) + "/",
            true
        );
    }

    private boolean isAnonymouslyReadable(String keyPrefix, boolean alsoProbeOrigin) {
        String probeKey = keyPrefix + newProbeName();
        byte[] content = probeKey.getBytes(StandardCharsets.UTF_8);
        putObject(content, probeKey, PROBE_CONTENT_TYPE, PROBE_CACHE_CONTROL);
        try {
            if (Arrays.equals(content, anonymousGet(publicUrl(probeKey)))) {
                return true;
            }
            return alsoProbeOrigin
                && !isBlank(settings.getPublicBaseUrl())
                && Arrays.equals(content, anonymousGet(originUrl(probeKey)));
        } finally {
            removeObjectQuietly(probeKey);
        }
    }

    public void makePublicPrefixReadable() {
        String policy = S3StoragePolicies.mergePublicReadStatement(
            objectMapper,
            getBucketPolicy(),
            bucket,
            S3StorageObjectKeys.publicKeyPrefix(prefix)
        );
        try {
            minioClient.setBucketPolicy(
                SetBucketPolicyArgs.builder()
                    .bucket(bucket)
                    .config(policy)
                    .build()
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
            return minioClient.getBucketPolicy(
                GetBucketPolicyArgs.builder()
                    .bucket(bucket)
                    .build()
            );
        } catch (ErrorResponseException e) {
            if ("NoSuchBucketPolicy".equals(e.errorResponse().code())) {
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
        try {
            minioClient.close();
        } catch (Exception e) {
            logger.info("close s3 client error", e);
        }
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

    private byte[] anonymousGet(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(ANONYMOUS_READ_TIMEOUT_MILLIS);
            connection.setReadTimeout(ANONYMOUS_READ_TIMEOUT_MILLIS);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream inputStream = connection.getInputStream()) {
                return readAtMost(inputStream);
            }
        } catch (IOException e) {
            logger.info("anonymous get: {} error: {}", url, e.getMessage());
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static byte[] readAtMost(InputStream inputStream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] buffer = new byte[256];
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, read);
            if (outputStream.size() > MAX_PROBE_BODY_LENGTH) {
                break;
            }
        }
        return outputStream.toByteArray();
    }

    private void removeObjectQuietly(String key) {
        try {
            removeObject(key);
        } catch (S3StorageException e) {
            logger.warn("remove probe object: {} error", key, e);
        }
    }

    private static S3Request withHeaders(
        S3Request request,
        String contentType,
        String cacheControl
    ) {
        if (!isBlank(contentType)) {
            request.header(HEADER_CONTENT_TYPE, contentType);
        }
        if (!isBlank(cacheControl)) {
            request.header(HEADER_CACHE_CONTROL, cacheControl);
        }
        return request;
    }

    private static String unquote(String etag) {
        if (etag == null) {
            return null;
        }
        String answer = etag.trim();
        if (answer.length() >= 2 && answer.startsWith("\"") && answer.endsWith("\"")) {
            return answer.substring(1, answer.length() - 1);
        }
        return answer;
    }

    private static String newProbeName() {
        return PROBE_OBJECT_NAME_PREFIX + UUID.randomUUID() + ".txt";
    }

    private S3StorageException newException(String action, String key, Exception e) {
        return new S3StorageException(
            "can not " + action + ": " + key + " in bucket: " + bucket + ", " + describe(e),
            e
        );
    }

    private static String describe(Exception e) {
        if (e instanceof S3ErrorResponseException) {
            S3ErrorResponseException error = (S3ErrorResponseException) e;
            return error.getCode() + ": " + error.getMessage();
        }
        if (e instanceof ErrorResponseException) {
            ErrorResponseException error = (ErrorResponseException) e;
            return error.errorResponse().code() + ": " + error.errorResponse().message();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
