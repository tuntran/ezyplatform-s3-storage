package com.tuntran.ezyplatform.s3storage.web.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaUpDownloader;
import com.tvd12.ezyfox.bean.EzySingletonFactory;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import org.youngmonkeys.ezyplatform.web.controller.service.WebMediaControllerService;
import org.youngmonkeys.ezyplatform.web.event.WebEventHandlerManager;
import org.youngmonkeys.ezyplatform.web.manager.WebFileSystemManager;
import org.youngmonkeys.ezyplatform.web.service.WebMediaService;
import org.youngmonkeys.ezyplatform.web.service.WebSettingService;

@EzySingleton
public class WebS3StorageMediaUpDownloader extends S3StorageMediaUpDownloader {

    public WebS3StorageMediaUpDownloader(
        WebS3StorageSettingService s3StorageSettingService,
        WebS3StorageMediaObjectService mediaObjectService,
        WebS3StorageMediaVisibilityService mediaVisibilityService,
        WebS3StorageMediaAccess mediaAccess,
        WebSettingService settingService,
        WebMediaService mediaService,
        WebFileSystemManager fileSystemManager,
        WebEventHandlerManager eventHandlerManager,
        ObjectMapper objectMapper,
        EzyInputStreamLoader inputStreamLoader,
        ResourceDownloadManager resourceDownloadManager,
        EzySingletonFactory singletonFactory
    ) {
        super(
            new Dependencies(
                s3StorageSettingService,
                mediaObjectService,
                mediaVisibilityService,
                mediaAccess,
                settingService,
                mediaService,
                fileSystemManager,
                eventHandlerManager,
                objectMapper,
                inputStreamLoader,
                resourceDownloadManager,
                () -> singletonFactory.getSingletonCast(
                    WebMediaControllerService.class
                )
            )
        );
    }
}
