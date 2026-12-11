package com.tuntran.ezyplatform.s3storage.web.event;

import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaUpdatedEventHandler;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaVisibilityService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

@EzySingleton
public class WebS3StorageMediaUpdatedEventHandler extends S3StorageMediaUpdatedEventHandler {

    public WebS3StorageMediaUpdatedEventHandler(
        WebS3StorageMediaVisibilityService mediaVisibilityService
    ) {
        super(mediaVisibilityService);
    }
}
