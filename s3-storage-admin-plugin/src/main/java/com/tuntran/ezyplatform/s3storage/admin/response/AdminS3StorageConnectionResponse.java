package com.tuntran.ezyplatform.s3storage.admin.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminS3StorageConnectionResponse {
    private boolean success;
    private String reason;
    private String detail;
}
