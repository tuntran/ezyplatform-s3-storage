package com.tuntran.ezyplatform.s3storage.admin.converter;

import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@EzySingleton
public class AdminS3StorageRequestToModelConverter {

    public S3StorageSettings toSettings(AdminSaveS3StorageSettingsRequest request) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(trimToEmpty(request.getEndpoint()));
        settings.setRegion(trimToEmpty(request.getRegion()));
        settings.setBucket(trimToEmpty(request.getBucket()));
        settings.setAccessKey(trimToEmpty(request.getAccessKey()));
        settings.setSecretKey(isBlank(request.getSecretKey()) ? null : request.getSecretKey());
        settings.setPathStyle(request.isPathStyle());
        settings.setPrefix(S3StorageObjectKeys.normalizePath(request.getPrefix()));
        settings.setPresignExpirySeconds(
            Integer.parseInt(request.getPresignExpirySeconds().trim())
        );
        settings.setPublicBaseUrl(trimToEmpty(request.getPublicBaseUrl()));
        return settings;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
