package com.tuntran.ezyplatform.s3storage.admin.event;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaUpdatedEventHandler;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

@EzySingleton
public class AdminS3StorageMediaUpdatedEventHandler extends S3StorageMediaUpdatedEventHandler {

    public AdminS3StorageMediaUpdatedEventHandler(
        AdminS3StorageMediaVisibilityService mediaVisibilityService
    ) {
        super(mediaVisibilityService);
    }
}
