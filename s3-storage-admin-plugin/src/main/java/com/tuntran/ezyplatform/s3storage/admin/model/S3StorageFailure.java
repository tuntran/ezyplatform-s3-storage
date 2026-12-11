package com.tuntran.ezyplatform.s3storage.admin.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class S3StorageFailure {

    public static final String REASON_ACCESS_DENIED = "accessDenied";
    public static final String REASON_BUCKET_NOT_FOUND = "bucketNotFound";
    public static final String REASON_FAILED = "failed";
    public static final String REASON_INVALID_CREDENTIALS = "invalidCredentials";
    public static final String REASON_INVALID_SETTINGS = "invalidSettings";
    public static final String REASON_NOT_SUPPORTED = "notSupported";
    public static final String REASON_PRIVATE_EXPOSED = "privateExposed";
    public static final String REASON_S3_ERROR = "s3Error";
    public static final String REASON_SETTINGS_INCOMPLETE = "settingsIncomplete";
    public static final String REASON_UNREACHABLE = "unreachable";

    private final String reason;
    private final String detail;
}
