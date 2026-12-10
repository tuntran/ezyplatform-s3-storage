package com.tuntran.ezyplatform.s3storage.admin.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminS3StorageSettingsResponse {
    private String endpoint;
    private String region;
    private String bucket;
    private String accessKey;
    private boolean secretKeySet;
    private boolean pathStyle;
    private String prefix;
    private int presignExpirySeconds;
    private String publicBaseUrl;
    private boolean complete;
    private boolean active;
}
