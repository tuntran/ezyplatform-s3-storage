package com.tuntran.ezyplatform.s3storage.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.DEFAULT_PRESIGN_EXPIRY_SECONDS;
import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;

@Getter
@Setter
@EqualsAndHashCode
@JsonIgnoreProperties(ignoreUnknown = true)
public class S3StorageSettings {

    private String endpoint = "";
    private String region = "";
    private String bucket = "";
    private String accessKey = "";
    @JsonIgnore
    private String secretKey;
    private boolean pathStyle = true;
    private String prefix = "";
    private int presignExpirySeconds = DEFAULT_PRESIGN_EXPIRY_SECONDS;
    private String publicBaseUrl = "";
    private boolean enabled;

    public boolean hasConnectionInfo() {
        return isNotBlank(endpoint)
            && isNotBlank(bucket)
            && isNotBlank(accessKey)
            && isNotBlank(secretKey);
    }

    public S3StorageSettings copy() {
        S3StorageSettings answer = new S3StorageSettings();
        answer.endpoint = endpoint;
        answer.region = region;
        answer.bucket = bucket;
        answer.accessKey = accessKey;
        answer.secretKey = secretKey;
        answer.pathStyle = pathStyle;
        answer.prefix = prefix;
        answer.presignExpirySeconds = presignExpirySeconds;
        answer.publicBaseUrl = publicBaseUrl;
        answer.enabled = enabled;
        return answer;
    }
}
