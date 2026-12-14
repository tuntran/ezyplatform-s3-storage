package com.tuntran.ezyplatform.s3storage.client;

import lombok.Getter;

@Getter
public class S3ObjectSummary {

    private final String key;
    private final long size;

    public S3ObjectSummary(String key, long size) {
        this.key = key;
        this.size = size;
    }
}
