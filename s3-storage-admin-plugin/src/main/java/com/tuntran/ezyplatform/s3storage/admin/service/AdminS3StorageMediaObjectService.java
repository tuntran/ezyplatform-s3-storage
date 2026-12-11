package com.tuntran.ezyplatform.s3storage.admin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.admin.repo.AdminUniqueDataRepository;
import org.youngmonkeys.ezyplatform.admin.service.AdminUniqueDataService;

@EzySingleton
public class AdminS3StorageMediaObjectService extends S3StorageMediaObjectService {

    public AdminS3StorageMediaObjectService(
        AdminUniqueDataService uniqueDataService,
        AdminUniqueDataRepository uniqueDataRepository,
        ObjectMapper objectMapper
    ) {
        super(uniqueDataService, uniqueDataRepository, objectMapper);
    }
}
