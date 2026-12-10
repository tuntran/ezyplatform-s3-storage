package com.tuntran.ezyplatform.s3storage.admin.converter;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationProgress;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StoragePublicReadStatus;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageConnectionResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageMigrationProgressResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePendingResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageSettingsResponse;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingCount;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

import java.util.ArrayList;

@EzySingleton
public class AdminS3StorageModelToResponseConverter {

    public AdminS3StorageMigrationProgressResponse toResponse(
        S3StorageMigrationProgress progress
    ) {
        return AdminS3StorageMigrationProgressResponse.builder()
            .state(progress.getState().toString())
            .running(progress.isRunning())
            .interrupted(progress.isInterrupted())
            .total(progress.getTotal())
            .processed(progress.getProcessed())
            .migrated(progress.getMigrated())
            .skipped(progress.getSkipped())
            .missing(progress.getMissing())
            .failed(progress.getFailed())
            .startedAt(progress.getStartedAt())
            .finishedAt(progress.getFinishedAt())
            .lastMediaId(progress.getLastMediaId())
            .recentErrors(new ArrayList<>(progress.getRecentErrors()))
            .build();
    }

    public AdminS3StoragePendingResponse toResponse(S3StoragePendingCount count) {
        return AdminS3StoragePendingResponse.builder()
            .pendingMedia(count.getMedia())
            .pendingObjects(count.getStaleObjects())
            .failing(count.getFailing())
            .mediaCapped(count.isMediaCapped())
            .objectsCapped(count.isStaleObjectsCapped())
            .build();
    }

    public AdminS3StorageSettingsResponse toResponse(
        S3StorageSettings settings,
        boolean active
    ) {
        return AdminS3StorageSettingsResponse.builder()
            .endpoint(settings.getEndpoint())
            .region(settings.getRegion())
            .bucket(settings.getBucket())
            .accessKey(settings.getAccessKey())
            .secretKeySet(settings.getSecretKey() != null && !settings.getSecretKey().isEmpty())
            .pathStyle(settings.isPathStyle())
            .prefix(settings.getPrefix())
            .presignExpirySeconds(settings.getPresignExpirySeconds())
            .publicBaseUrl(settings.getPublicBaseUrl())
            .complete(settings.hasConnectionInfo())
            .active(active)
            .build();
    }

    public AdminS3StorageConnectionResponse toConnectionSuccessResponse() {
        return AdminS3StorageConnectionResponse.builder()
            .success(true)
            .build();
    }

    public AdminS3StorageConnectionResponse toConnectionFailureResponse(
        S3StorageFailure failure
    ) {
        return AdminS3StorageConnectionResponse.builder()
            .success(false)
            .reason(failure.getReason())
            .detail(failure.getDetail())
            .build();
    }

    public AdminS3StoragePublicReadResponse toPublicReadResponse(
        S3StoragePublicReadStatus status,
        String publicPrefix,
        S3StorageFailure failure
    ) {
        return AdminS3StoragePublicReadResponse.builder()
            .status(status.toString())
            .publicPrefix(publicPrefix)
            .reason(failure == null ? null : failure.getReason())
            .detail(failure == null ? null : failure.getDetail())
            .build();
    }
}
