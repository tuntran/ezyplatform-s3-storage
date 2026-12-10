package com.tuntran.ezyplatform.s3storage.admin.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class AdminSaveS3StorageSettingsRequest {
    private String endpoint;
    private String region;
    private String bucket;
    private String accessKey;
    private String secretKey;
    private boolean pathStyle;
    private String prefix;
    private String presignExpirySeconds;
    private String publicBaseUrl;
}
