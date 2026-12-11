package com.tuntran.ezyplatform.s3storage.admin.controller.view;

import com.tuntran.ezyplatform.s3storage.admin.controller.service.AdminS3StorageSettingControllerService;
import com.tvd12.ezyfox.annotation.EzyFeature;
import com.tvd12.ezyhttp.server.core.annotation.Authenticated;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.view.View;
import lombok.AllArgsConstructor;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MIN_PRESIGN_EXPIRY_SECONDS;

@Controller
@Authenticated
@EzyFeature("settings_management")
@AllArgsConstructor
public class AdminSettingsController {

    private final AdminS3StorageSettingControllerService settingControllerService;

    @DoGet("/settings")
    public View settingsGet() {
        return View.builder()
            .template("s3-storage/settings")
            .addVariable("settings", settingControllerService.getSettings())
            .addVariable("minPresignExpirySeconds", MIN_PRESIGN_EXPIRY_SECONDS)
            .addVariable("maxPresignExpirySeconds", MAX_PRESIGN_EXPIRY_SECONDS)
            .build();
    }
}
