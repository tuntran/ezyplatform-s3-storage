package com.tuntran.ezyplatform.s3storage.admin.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaUpDownloader;
import com.tvd12.ezyfox.bean.EzySingletonFactory;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import org.youngmonkeys.ezyplatform.admin.controller.service.AdminMediaControllerService;
import org.youngmonkeys.ezyplatform.admin.event.AdminEventHandlerManager;
import org.youngmonkeys.ezyplatform.admin.manager.AdminFileSystemManager;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;

@EzySingleton
public class AdminS3StorageMediaUpDownloader extends S3StorageMediaUpDownloader {

    public AdminS3StorageMediaUpDownloader(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaObjectService mediaObjectService,
        AdminS3StorageMediaVisibilityService mediaVisibilityService,
        AdminS3StorageMediaAccess mediaAccess,
        AdminSettingService settingService,
        AdminMediaService mediaService,
        AdminFileSystemManager fileSystemManager,
        AdminEventHandlerManager eventHandlerManager,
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
                    AdminMediaControllerService.class
                )
            )
        );
    }
}
