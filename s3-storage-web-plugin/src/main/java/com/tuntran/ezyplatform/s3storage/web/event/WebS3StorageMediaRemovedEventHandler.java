package com.tuntran.ezyplatform.s3storage.web.event;

import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaRemovedEventHandler;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaVisibilityService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;

@EzySingleton
public class WebS3StorageMediaRemovedEventHandler extends S3StorageMediaRemovedEventHandler {

    public WebS3StorageMediaRemovedEventHandler(
        WebS3StorageMediaVisibilityService mediaVisibilityService
    ) {
        super(mediaVisibilityService);
    }
}
