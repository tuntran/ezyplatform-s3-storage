package com.tuntran.ezyplatform.s3storage.admin.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminS3StoragePublicReadResponse {
    private String status;
    private String publicPrefix;
    private String reason;
    private String detail;
}
