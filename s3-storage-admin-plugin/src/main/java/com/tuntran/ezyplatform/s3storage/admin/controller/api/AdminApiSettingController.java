package com.tuntran.ezyplatform.s3storage.admin.controller.api;

import com.tuntran.ezyplatform.s3storage.admin.model.AdminS3StorageSettings;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.admin.validator.AdminS3StorageSettingsValidator;
import com.tvd12.ezyfox.annotation.EzyFeature;
import com.tvd12.ezyhttp.core.response.ResponseEntity;
import com.tvd12.ezyhttp.server.core.annotation.Api;
import com.tvd12.ezyhttp.server.core.annotation.Authenticated;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.annotation.DoPut;
import com.tvd12.ezyhttp.server.core.annotation.RequestBody;
import lombok.AllArgsConstructor;

@Api
@Authenticated
@Controller("/api/v1")
@EzyFeature("settings_management")
@AllArgsConstructor
public class AdminApiSettingController {

    private final AdminS3StorageSettingService settingService;
    private final AdminS3StorageSettingsValidator settingsValidator;

    @DoGet("/settings")
    public AdminS3StorageSettings settingsGet() {
        return settingService.getSettings();
    }

    @DoPut("/settings")
    public ResponseEntity settingsPut(
        @RequestBody AdminS3StorageSettings request
    ) {
        settingsValidator.validate(request);
        settingService.saveSettings(request);
        return ResponseEntity.noContent();
    }
}
