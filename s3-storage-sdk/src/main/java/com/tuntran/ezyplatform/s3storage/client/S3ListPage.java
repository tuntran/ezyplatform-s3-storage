package com.tuntran.ezyplatform.s3storage.client;

import lombok.Getter;

import java.util.List;

@Getter
public class S3ListPage {

    private final List<S3ObjectSummary> objects;
    private final boolean truncated;
    private final String nextContinuationToken;

    public S3ListPage(
        List<S3ObjectSummary> objects,
        boolean truncated,
        String nextContinuationToken
    ) {
        this.objects = objects;
        this.truncated = truncated;
        this.nextContinuationToken = nextContinuationToken;
    }
}
