package com.tuntran.ezyplatform.s3storage.constant;

public final class S3StorageConstants {

    public static final String UP_DOWN_LOADER_NAME = "s3-storage";
    public static final String SETTING_NAME_SETTINGS = "s3_storage_settings";
    public static final String SETTING_NAME_SECRET_KEY = "s3_storage_secret_key";
    public static final String SETTING_NAME_PREVIOUS_UP_DOWN_LOADER_NAME =
        "s3_storage_previous_media_up_down_loader_name";
    public static final String SETTING_NAME_MIGRATION_PROGRESS =
        "s3_storage_migration_progress";
    public static final String PUBLIC_FOLDER = "public";
    public static final String PRIVATE_FOLDER = "private";
    public static final String PUBLIC_READ_POLICY_SID = "S3StoragePublicRead";
    public static final String PROBE_OBJECT_NAME_PREFIX = ".s3-storage-probe-";
    public static final int DEFAULT_PRESIGN_EXPIRY_SECONDS = 3600;
    public static final int MIN_PRESIGN_EXPIRY_SECONDS = 60;
    public static final int MAX_PRESIGN_EXPIRY_SECONDS = 7 * 24 * 3600;
    public static final long SETTINGS_REFRESH_PERIOD_MILLIS = 5000L;
    public static final String META_KEY_OBJECT_KEY = "s3_storage_object_key";
    public static final String DATA_TYPE_PENDING_MEDIA = "s3_storage_pending_media";
    public static final String UNIQUE_KEY_PENDING = "s3_storage_pending";
    public static final String DATA_TYPE_STALE_OBJECT = "s3_storage_stale_object";
    public static final String UNIQUE_KEY_STALE_OBJECT_PREFIX = "o";
    public static final long MIN_RETRY_DELAY_MILLIS = 60 * 1000L;
    public static final long MAX_RETRY_DELAY_MILLIS = 5 * 60 * 1000L;
    public static final long REQUEST_SYNC_TIMEOUT_MILLIS = 2000L;
    public static final long REQUEST_SYNC_INTERVAL_MILLIS = 30 * 1000L;
    public static final int MAX_VISIBILITY_SYNC_ROUNDS = 4;
    public static final long RETIRED_CLIENT_CLOSE_DELAY_MILLIS = 10 * 60 * 1000L;
    public static final long PUBLIC_READ_RESULT_TTL_MILLIS = 5 * 60 * 1000L;
    public static final long PUBLIC_READ_FAILURE_TTL_MILLIS = 60 * 1000L;
    public static final int MAX_OBJECT_KEY_LENGTH = 300;
    public static final String TEMP_FOLDER_NAME = "s3-storage";
    public static final String PUBLIC_OBJECT_CACHE_CONTROL = "public, max-age=31536000, immutable";
    public static final String PRIVATE_OBJECT_CACHE_CONTROL = "private, max-age=0, no-store";
    public static final String PUBLIC_REDIRECT_CACHE_CONTROL = "public, no-cache";
    public static final String PRIVATE_REDIRECT_CACHE_CONTROL = "private, no-store";

    private S3StorageConstants() {}
}
