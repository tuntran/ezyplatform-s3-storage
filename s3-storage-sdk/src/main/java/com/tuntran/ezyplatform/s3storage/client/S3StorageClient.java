package com.tuntran.ezyplatform.s3storage.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tuntran.ezyplatform.s3storage.util.S3StoragePolicies;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import com.tvd12.ezyfox.util.EzyLoggable;
import io.minio.BucketExistsArgs;
import io.minio.CopyObjectArgs;
import io.minio.CopySource;
import io.minio.Directive;
import io.minio.GetBucketPolicyArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.SetBucketPolicyArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.UploadObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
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
    public static final String PROBE_CONTENT_TYPE = "text/plain";
    public static final String PROBE_CACHE_CONTROL = "no-store";
    public static final int ANONYMOUS_READ_TIMEOUT_MILLIS = 10000;
    public static final int MAX_PROBE_BODY_LENGTH = 1024;
    private static final Set<String> NOT_FOUND_CODES = new HashSet<>(
        Arrays.asList("NoSuchKey", "NoSuchObject", "NotFound", "ResourceNotFound")
    );

    private final MinioClient minioClient;
    private final S3StorageSettings settings;
    private final ObjectMapper objectMapper;
    private final String bucket;
    private final String prefix;

    public S3StorageClient(
        MinioClient minioClient,
        S3StorageSettings settings,
        ObjectMapper objectMapper
    ) {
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
        try {
            UploadObjectArgs.Builder builder = UploadObjectArgs.builder()
                .bucket(bucket)
                .object(key)
                .filename(file.getAbsolutePath())
                .headers(newHeaders(null, cacheControl));
            if (!isBlank(contentType)) {
                builder.contentType(contentType);
            }
            minioClient.uploadObject(builder.build());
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
            PutObjectArgs.Builder builder = PutObjectArgs.builder()
                .bucket(bucket)
                .object(key)
                .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                .headers(newHeaders(null, cacheControl));
            if (!isBlank(contentType)) {
                builder.contentType(contentType);
            }
            minioClient.putObject(builder.build());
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
            minioClient.copyObject(
                CopyObjectArgs.builder()
                    .bucket(bucket)
                    .object(targetKey)
                    .source(
                        CopySource.builder()
                            .bucket(bucket)
                            .object(sourceKey)
                            .build()
                    )
                    .headers(newHeaders(actualContentType, cacheControl))
                    .metadataDirective(Directive.REPLACE)
                    .build()
            );
        } catch (Exception e) {
            throw newException("copy object to: " + targetKey + " from", sourceKey, e);
        }
    }

    public void removeObject(String key) {
        try {
            minioClient.removeObject(
                RemoveObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .build()
            );
        } catch (Exception e) {
            throw newException("remove object", key, e);
        }
    }

    public S3StorageObjectInfo statObject(String key) {
        try {
            StatObjectResponse response = minioClient.statObject(
                StatObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .build()
            );
            return S3StorageObjectInfo.builder()
                .key(key)
                .size(response.size())
                .contentType(response.contentType())
                .cacheControl(response.headers().get(HEADER_CACHE_CONTROL))
                .etag(response.etag())
                .build();
        } catch (ErrorResponseException e) {
            if (NOT_FOUND_CODES.contains(e.errorResponse().code())) {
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
        boolean bucketExists;
        try {
            bucketExists = minioClient.bucketExists(
                BucketExistsArgs.builder()
                    .bucket(bucket)
                    .build()
            );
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

    private static Map<String, String> newHeaders(
        String contentType,
        String cacheControl
    ) {
        Map<String, String> headers = new HashMap<>();
        if (!isBlank(contentType)) {
            headers.put(HEADER_CONTENT_TYPE, contentType);
        }
        if (!isBlank(cacheControl)) {
            headers.put(HEADER_CACHE_CONTROL, cacheControl);
        }
        return headers;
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
        if (e instanceof ErrorResponseException) {
            ErrorResponseException error = (ErrorResponseException) e;
            return error.errorResponse().code() + ": " + error.errorResponse().message();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
