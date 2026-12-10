package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.admin.model.AdminS3StorageSettings;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import lombok.AllArgsConstructor;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;

import static com.tuntran.ezyplatform.s3storage.admin.model.AdminS3StorageSettings.SETTING_NAME;

@EzySingleton
@AllArgsConstructor
public class AdminS3StorageSettingService {

    private final AdminSettingService settingService;

    public AdminS3StorageSettings getSettings() {
        return settingService.getObjectValue(
            SETTING_NAME,
            AdminS3StorageSettings.class,
            new AdminS3StorageSettings()
        );
    }

    public void saveSettings(AdminS3StorageSettings settings) {
        settingService.setObjectValue(SETTING_NAME, settings);
        settingService.setLastUpdateTime(SETTING_NAME);
    }

    public String getWebUrl() {
        return settingService.getWebUrl();
    }

    public String getWebsocketUrl() {
        return settingService.getWebsocketUrl();
    }
}
