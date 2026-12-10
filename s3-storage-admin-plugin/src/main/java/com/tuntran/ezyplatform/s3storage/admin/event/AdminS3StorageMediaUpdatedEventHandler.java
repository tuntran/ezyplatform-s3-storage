package com.tuntran.ezyplatform.s3storage.admin.event;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaUpdatedEventHandler;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;

@EzySingleton
public class AdminS3StorageMediaUpdatedEventHandler extends S3StorageMediaUpdatedEventHandler {

    public AdminS3StorageMediaUpdatedEventHandler(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaObjectService mediaObjectService,
        AdminMediaService mediaService
    ) {
        super(
            new S3StorageMediaVisibilityService(
                s3StorageSettingService,
                mediaObjectService,
                mediaService
            )
        );
    }
}
