package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;
import org.youngmonkeys.ezyplatform.entity.MediaStatus;
import org.youngmonkeys.ezyplatform.manager.MediaStatusManager;

import static java.util.Collections.singletonList;
import static org.youngmonkeys.ezyplatform.constant.CommonConstants.SETTING_NAME_WEB_ADDITIONAL_PUBLIC_MEDIA_STATUSES;

@EzySingleton
public class AdminS3StorageMediaAccess extends S3StorageMediaAccess {

    public AdminS3StorageMediaAccess(
        AdminMediaService mediaService,
        AdminSettingService settingService
    ) {
        super(
            mediaService,
            new MediaStatusManager(
                settingService,
                SETTING_NAME_WEB_ADDITIONAL_PUBLIC_MEDIA_STATUSES,
                singletonList(MediaStatus.ADDED.toString())
            )::isPublicStatus
        );
    }
}
