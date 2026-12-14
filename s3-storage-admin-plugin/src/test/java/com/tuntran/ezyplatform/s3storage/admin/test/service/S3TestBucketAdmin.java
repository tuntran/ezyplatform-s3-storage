package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3HttpClient;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3ObjectSummary;
import com.tuntran.ezyplatform.s3storage.client.S3Request;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.core.constant.HttpMethod;

import java.io.IOException;

public class S3TestBucketAdmin {

    private static final String REGION = "us-east-1";
    private static final int TIMEOUT_MILLIS = 30000;

    private final S3HttpClient httpClient;
    private final S3StorageClient client;

    public S3TestBucketAdmin(
        String endpoint,
        String accessKey,
        String secretKey,
        String bucket
    ) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(endpoint);
        settings.setRegion(REGION);
        settings.setBucket(bucket);
        settings.setAccessKey(accessKey);
        settings.setSecretKey(secretKey);
        settings.setPathStyle(true);
        httpClient = new S3HttpClient(
            HttpClient.builder()
                .connectTimeout(TIMEOUT_MILLIS)
                .readTimeout(TIMEOUT_MILLIS)
                .build(),
            new S3Endpoint(settings),
            new S3Signer(accessKey, secretKey),
            REGION,
            TIMEOUT_MILLIS,
            TIMEOUT_MILLIS
        );
        client = new S3StorageClient(httpClient, settings, new ObjectMapper());
    }

    public void makeBucket() throws Exception {
        httpClient.execute(new S3Request(HttpMethod.PUT, null).body(new byte[0]));
    }

    public boolean bucketExists() throws Exception {
        try {
            httpClient.execute(new S3Request(HttpMethod.HEAD, null));
            return true;
        } catch (S3ErrorResponseException e) {
            if ("NoSuchBucket".equals(e.getCode())) {
                return false;
            }
            throw e;
        }
    }

    public void setBucketPolicy(String policy) {
        client.setBucketPolicy(policy);
    }

    public void removeBucketWithObjects() throws Exception {
        if (!bucketExists()) {
            return;
        }
        for (S3ObjectSummary object : client.listObjects("")) {
            client.removeObject(object.getKey());
        }
        httpClient.execute(new S3Request(HttpMethod.DELETE, null));
    }
}
