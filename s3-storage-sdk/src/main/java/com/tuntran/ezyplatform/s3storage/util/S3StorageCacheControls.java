package com.tuntran.ezyplatform.s3storage.util;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PRIVATE_OBJECT_CACHE_CONTROL;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PRIVATE_REDIRECT_CACHE_CONTROL;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_OBJECT_CACHE_CONTROL;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_REDIRECT_CACHE_CONTROL;

public final class S3StorageCacheControls {

    private S3StorageCacheControls() {}

    public static String objectCacheControl(boolean publicMedia) {
        return publicMedia
            ? PUBLIC_OBJECT_CACHE_CONTROL
            : PRIVATE_OBJECT_CACHE_CONTROL;
    }

    public static String redirectCacheControl(boolean publicUrl) {
        return publicUrl
            ? PUBLIC_REDIRECT_CACHE_CONTROL
            : PRIVATE_REDIRECT_CACHE_CONTROL;
    }
}
