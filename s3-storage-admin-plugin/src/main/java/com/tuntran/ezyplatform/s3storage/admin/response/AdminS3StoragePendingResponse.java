package com.tuntran.ezyplatform.s3storage.admin.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminS3StoragePendingResponse {
    private int pendingMedia;
    private int pendingObjects;
    private int failing;
    private boolean mediaCapped;
    private boolean objectsCapped;
}
