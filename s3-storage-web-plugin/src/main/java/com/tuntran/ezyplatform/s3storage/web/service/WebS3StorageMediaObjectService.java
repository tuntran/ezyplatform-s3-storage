package com.tuntran.ezyplatform.s3storage.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import org.youngmonkeys.ezyplatform.web.repo.WebUniqueDataRepository;
import org.youngmonkeys.ezyplatform.web.service.WebUniqueDataService;

@EzySingleton
public class WebS3StorageMediaObjectService extends S3StorageMediaObjectService {

    public WebS3StorageMediaObjectService(
        WebUniqueDataService uniqueDataService,
        WebUniqueDataRepository uniqueDataRepository,
        ObjectMapper objectMapper
    ) {
        super(uniqueDataService, uniqueDataRepository, objectMapper);
    }
}
