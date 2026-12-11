package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;

@EzySingleton
public class AdminS3StorageMediaVisibilityService extends S3StorageMediaVisibilityService {

    public AdminS3StorageMediaVisibilityService(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaObjectService mediaObjectService,
        AdminMediaService mediaService,
        AdminS3StorageMediaAccess mediaAccess,
        AdminS3StorageMediaPendingService pendingService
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
