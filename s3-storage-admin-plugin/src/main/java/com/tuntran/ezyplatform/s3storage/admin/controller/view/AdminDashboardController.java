package com.tuntran.ezyplatform.s3storage.admin.controller.view;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tvd12.ezyfox.annotation.EzyFeature;
import com.tvd12.ezyhttp.server.core.annotation.Authenticated;
import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.view.View;
import lombok.AllArgsConstructor;

@Controller
@Authenticated
@EzyFeature("s3-storage")
@AllArgsConstructor
public class AdminDashboardController {

    private final AdminS3StorageSettingService settingService;

    @DoGet("/dashboard")
    public View dashboardGet() {
        return View.builder()
            .template("s3-storage/dashboard")
            .addVariable("settings", settingService.getSettings())
            .addVariable("webUrl", settingService.getWebUrl())
            .addVariable("websocketUrl", settingService.getWebsocketUrl())
            .build();
    }
}
