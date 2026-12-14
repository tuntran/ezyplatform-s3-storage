package com.tuntran.ezyplatform.s3storage.client;

import lombok.Getter;

@Getter
public class S3ErrorResponseException extends Exception {
    private static final long serialVersionUID = 6841126730345087321L;

    private final int statusCode;
    private final String code;
    private final String requestId;
    private final String resource;
    private final String bucketRegion;

    public S3ErrorResponseException(
        int statusCode,
        String code,
        String message,
        String requestId,
        String resource,
        String bucketRegion
    ) {
        super(message);
        this.statusCode = statusCode;
        this.code = code;
        this.requestId = requestId;
        this.resource = resource;
        this.bucketRegion = bucketRegion;
    }
}
