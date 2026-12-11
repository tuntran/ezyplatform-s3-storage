package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.SETTING_NAME_PREVIOUS_UP_DOWN_LOADER_NAME;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.UP_DOWN_LOADER_NAME;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.SETTING_NAME_MEDIA_UP_DOWN_LOADER_NAME;

@EzySingleton
public class AdminS3StorageSettingService extends S3StorageSettingService {

    public AdminS3StorageSettingService(AdminSettingService settingService) {
        super(settingService);
    }

    public boolean isUpDownLoaderActive() {
        return UP_DOWN_LOADER_NAME.equals(currentUpDownLoaderName());
    }

    public void enable() {
        S3StorageSettings settings = getSettings();
        if (!settings.hasConnectionInfo()) {
            throw new S3StorageException(
                "endpoint, bucket, access key and secret key are required"
            );
        }
        String current = currentUpDownLoaderName();
        if (!UP_DOWN_LOADER_NAME.equals(current)) {
            settingService.setTextValue(
                SETTING_NAME_PREVIOUS_UP_DOWN_LOADER_NAME,
                current
            );
            settingService.setTextValue(
                SETTING_NAME_MEDIA_UP_DOWN_LOADER_NAME,
                UP_DOWN_LOADER_NAME
            );
        }
        saveEnabled(settings, true);
    }

    public void disable() {
        if (isUpDownLoaderActive()) {
            String previous = settingService.getTextValue(
                SETTING_NAME_PREVIOUS_UP_DOWN_LOADER_NAME,
                ""
            );
            settingService.setTextValue(
                SETTING_NAME_MEDIA_UP_DOWN_LOADER_NAME,
                UP_DOWN_LOADER_NAME.equals(previous) ? "" : previous
            );
        }
        saveEnabled(getSettings(), false);
    }

    private String currentUpDownLoaderName() {
        String name = settingService.getTextValue(SETTING_NAME_MEDIA_UP_DOWN_LOADER_NAME);
        return name == null ? "" : name.trim();
    }

    private void saveEnabled(S3StorageSettings settings, boolean enabled) {
        settings.setEnabled(enabled);
        settings.setSecretKey(null);
        saveSettings(settings);
    }
}
