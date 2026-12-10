package com.tuntran.ezyplatform.s3storage.web.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaPendingService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.repo.WebUniqueDataRepository;
import org.youngmonkeys.ezyplatform.web.service.WebUniqueDataService;

@EzySingleton
public class WebS3StorageMediaPendingService extends S3StorageMediaPendingService {

    public WebS3StorageMediaPendingService(
        WebUniqueDataService uniqueDataService,
        WebUniqueDataRepository uniqueDataRepository
    ) {
        super(uniqueDataService, uniqueDataRepository);
    }
}
