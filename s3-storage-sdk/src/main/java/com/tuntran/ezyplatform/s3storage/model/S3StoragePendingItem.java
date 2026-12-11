package com.tuntran.ezyplatform.s3storage.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class S3StoragePendingItem {

    private final long id;
    private final Kind kind;
    private final long mediaId;
    private final String objectKey;
    private final String location;
    private final int attempts;
    private final long nextAttemptAt;

    public enum Kind {
        MEDIA,
        STALE_OBJECT
    }
}
