package com.tuntran.ezyplatform.s3storage.constant;

public final class S3StorageConstants {

    public static final String UP_DOWN_LOADER_NAME = "s3-storage";
    public static final String SETTING_NAME_SETTINGS = "s3_storage_settings";
    public static final String SETTING_NAME_SECRET_KEY = "s3_storage_secret_key";
    public static final String SETTING_NAME_PREVIOUS_UP_DOWN_LOADER_NAME =
        "s3_storage_previous_media_up_down_loader_name";
    public static final String PUBLIC_FOLDER = "public";
    public static final String PRIVATE_FOLDER = "private";
    public static final String PUBLIC_READ_POLICY_SID = "S3StoragePublicRead";
    public static final String PROBE_OBJECT_NAME_PREFIX = ".s3-storage-probe-";
    public static final int DEFAULT_PRESIGN_EXPIRY_SECONDS = 3600;
    public static final int MAX_PRESIGN_EXPIRY_SECONDS = 7 * 24 * 3600;
    public static final long SETTINGS_REFRESH_PERIOD_MILLIS = 5000L;

    private S3StorageConstants() {}
}
