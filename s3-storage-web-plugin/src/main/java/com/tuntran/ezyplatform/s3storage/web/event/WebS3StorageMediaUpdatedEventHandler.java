package com.tuntran.ezyplatform.s3storage.web.event;

import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaUpdatedEventHandler;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageSettingService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.service.WebMediaService;

@EzySingleton
public class WebS3StorageMediaUpdatedEventHandler extends S3StorageMediaUpdatedEventHandler {

    public WebS3StorageMediaUpdatedEventHandler(
        WebS3StorageSettingService s3StorageSettingService,
        WebS3StorageMediaObjectService mediaObjectService,
        WebMediaService mediaService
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
