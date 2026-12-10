package com.tuntran.ezyplatform.s3storage.admin.event;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaRemovedEventHandler;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

@EzySingleton
public class AdminS3StorageMediaRemovedEventHandler extends S3StorageMediaRemovedEventHandler {

    public AdminS3StorageMediaRemovedEventHandler(
        AdminS3StorageMediaVisibilityService mediaVisibilityService
    ) {
        super(mediaVisibilityService);
    }
}
