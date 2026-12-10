package com.tuntran.ezyplatform.s3storage.web.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.manager.WebMediaStatusManager;
import org.youngmonkeys.ezyplatform.web.service.WebMediaService;

@EzySingleton
public class WebS3StorageMediaAccess extends S3StorageMediaAccess {

    public WebS3StorageMediaAccess(
        WebMediaService mediaService,
        WebMediaStatusManager mediaStatusManager
    ) {
        super(mediaService, mediaStatusManager::isPublicStatus);
    }
}
