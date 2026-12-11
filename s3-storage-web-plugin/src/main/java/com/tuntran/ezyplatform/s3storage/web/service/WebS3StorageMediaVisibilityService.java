package com.tuntran.ezyplatform.s3storage.web.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.service.WebMediaService;

@EzySingleton
public class WebS3StorageMediaVisibilityService extends S3StorageMediaVisibilityService {

    public WebS3StorageMediaVisibilityService(
        WebS3StorageSettingService s3StorageSettingService,
        WebS3StorageMediaObjectService mediaObjectService,
        WebMediaService mediaService,
        WebS3StorageMediaAccess mediaAccess,
        WebS3StorageMediaPendingService pendingService
    ) {
        super(
            s3StorageSettingService,
            mediaObjectService,
            mediaService,
            mediaAccess,
            pendingService
        );
    }
}
