package com.tuntran.ezyplatform.s3storage.admin.controller.api;

import com.tuntran.ezyplatform.s3storage.admin.controller.service.AdminS3StorageSettingControllerService;
import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageConnectionResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePendingResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageSettingsResponse;
import com.tvd12.ezyfox.annotation.EzyFeature;
import com.tvd12.ezyhttp.server.core.annotation.Api;
import com.tvd12.ezyhttp.server.core.annotation.Authenticated;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.annotation.DoPost;
import com.tvd12.ezyhttp.server.core.annotation.DoPut;
import com.tvd12.ezyhttp.server.core.annotation.RequestBody;
import lombok.AllArgsConstructor;

@Api
@Authenticated
@Controller("/api/v1")
@EzyFeature("settings_management")
@AllArgsConstructor
public class AdminApiS3StorageSettingController {

    private final AdminS3StorageSettingControllerService settingControllerService;

    @DoGet("/settings")
    public AdminS3StorageSettingsResponse settingsGet() {
        return settingControllerService.getSettings();
    }

    @DoPut("/settings")
    public AdminS3StorageSettingsResponse settingsPut(
        @RequestBody AdminSaveS3StorageSettingsRequest request
    ) {
        return settingControllerService.saveSettings(request);
    }

    @DoPost("/settings/test-connection")
    public AdminS3StorageConnectionResponse settingsTestConnectionPost(
        @RequestBody AdminSaveS3StorageSettingsRequest request
    ) {
        return settingControllerService.testConnection(request);
    }

    @DoGet("/settings/public-read")
    public AdminS3StoragePublicReadResponse settingsPublicReadGet() {
        return settingControllerService.checkPublicRead();
    }

    @DoGet("/settings/pending")
    public AdminS3StoragePendingResponse settingsPendingGet() {
        return settingControllerService.getPending();
    }

    @DoPost("/settings/public-read")
    public AdminS3StoragePublicReadResponse settingsPublicReadPost() {
        return settingControllerService.makePublicReadable();
    }

    @DoPost("/settings/enable")
    public AdminS3StorageSettingsResponse settingsEnablePost() {
        return settingControllerService.enable();
    }

    @DoPost("/settings/disable")
    public AdminS3StorageSettingsResponse settingsDisablePost() {
        return settingControllerService.disable();
    }
}
