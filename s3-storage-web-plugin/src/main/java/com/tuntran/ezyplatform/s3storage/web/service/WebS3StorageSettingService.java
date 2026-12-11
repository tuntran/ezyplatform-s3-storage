package com.tuntran.ezyplatform.s3storage.web.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.service.WebSettingService;

@EzySingleton
public class WebS3StorageSettingService extends S3StorageSettingService {

    public WebS3StorageSettingService(WebSettingService settingService) {
        super(settingService);
    }
}
