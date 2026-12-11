package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaPendingService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.repo.AdminUniqueDataRepository;
import org.youngmonkeys.ezyplatform.admin.service.AdminUniqueDataService;

@EzySingleton
public class AdminS3StorageMediaPendingService extends S3StorageMediaPendingService {

    public AdminS3StorageMediaPendingService(
        AdminUniqueDataService uniqueDataService,
        AdminUniqueDataRepository uniqueDataRepository
    ) {
        super(uniqueDataService, uniqueDataRepository);
    }
}
