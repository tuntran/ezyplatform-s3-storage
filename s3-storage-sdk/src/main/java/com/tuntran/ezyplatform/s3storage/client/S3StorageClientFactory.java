package com.tuntran.ezyplatform.s3storage.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import com.tvd12.ezyhttp.client.HttpClient;

import java.util.concurrent.TimeUnit;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3StorageClientFactory {

    public static final long CONNECT_TIMEOUT_MILLIS = TimeUnit.SECONDS.toMillis(10);
    public static final long WRITE_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(5);
    public static final long READ_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(5);

    private final ObjectMapper objectMapper;

    public S3StorageClientFactory() {
        this(new ObjectMapper());
    }

    public S3StorageClientFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public S3StorageClient create(S3StorageSettings settings) {
        validate(settings);
        S3StorageSettings copy = settings.copy();
        String region = isBlank(copy.getRegion()) ? "" : copy.getRegion().trim();
        S3HttpClient httpClient = new S3HttpClient(
            HttpClient.builder()
                .connectTimeout((int) CONNECT_TIMEOUT_MILLIS)
                .readTimeout((int) READ_TIMEOUT_MILLIS)
                .build(),
            new S3Endpoint(copy),
            new S3Signer(copy.getAccessKey().trim(), copy.getSecretKey()),
            region,
            (int) CONNECT_TIMEOUT_MILLIS,
            (int) READ_TIMEOUT_MILLIS
        );
        return new S3StorageClient(httpClient, copy, objectMapper);
    }

    public static void validate(S3StorageSettings settings) {
        if (settings == null) {
            throw new S3StorageException("s3 storage settings are missing");
        }
        try {
            S3StorageUrls.parseHttpUrl(settings.getEndpoint());
        } catch (IllegalArgumentException e) {
            throw new S3StorageException("invalid endpoint: " + e.getMessage(), e);
        }
        if (isBlank(settings.getBucket())) {
            throw new S3StorageException("bucket is required");
        }
        if (isBlank(settings.getAccessKey())) {
            throw new S3StorageException("access key is required");
        }
        if (isBlank(settings.getSecretKey())) {
            throw new S3StorageException("secret key is required");
        }
    }
}
