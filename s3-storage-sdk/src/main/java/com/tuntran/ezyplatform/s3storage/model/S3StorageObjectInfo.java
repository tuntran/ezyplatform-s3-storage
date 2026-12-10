package com.tuntran.ezyplatform.s3storage.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class S3StorageObjectInfo {
    private final String key;
    private final long size;
    private final String contentType;
    private final String cacheControl;
    private final String etag;
}
