package com.tuntran.ezyplatform.s3storage.admin.converter;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationProgress;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageMigrationProgressResponse;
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
}
