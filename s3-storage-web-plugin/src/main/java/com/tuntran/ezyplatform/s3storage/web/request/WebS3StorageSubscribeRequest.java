package com.tuntran.ezyplatform.s3storage.web.request;

import lombok.Data;

@Data
public class WebS3StorageSubscribeRequest {
    private String email;
    private String source;
}
