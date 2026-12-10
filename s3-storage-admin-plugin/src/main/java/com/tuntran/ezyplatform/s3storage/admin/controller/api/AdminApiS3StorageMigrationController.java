package com.tuntran.ezyplatform.s3storage.admin.controller.api;

import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageModelToResponseConverter;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageMigrationProgressResponse;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMigrationService;
import com.tvd12.ezyfox.annotation.EzyFeature;
import com.tvd12.ezyhttp.server.core.annotation.Api;
import com.tvd12.ezyhttp.server.core.annotation.Authenticated;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.annotation.DoPost;
import lombok.AllArgsConstructor;

@Api
@Authenticated
@Controller("/api/v1")
@EzyFeature("settings_management")
@AllArgsConstructor
public class AdminApiS3StorageMigrationController {

    private final AdminS3StorageMigrationService migrationService;
    private final AdminS3StorageModelToResponseConverter modelToResponseConverter;

    @DoPost("/migration/start")
    public AdminS3StorageMigrationProgressResponse migrationStartPost() {
        return modelToResponseConverter.toResponse(migrationService.start());
    }

    @DoPost("/migration/stop")
    public AdminS3StorageMigrationProgressResponse migrationStopPost() {
        return modelToResponseConverter.toResponse(migrationService.stop());
    }

    @DoGet("/migration/progress")
    public AdminS3StorageMigrationProgressResponse migrationProgressGet() {
        return modelToResponseConverter.toResponse(migrationService.getProgress());
    }
}
