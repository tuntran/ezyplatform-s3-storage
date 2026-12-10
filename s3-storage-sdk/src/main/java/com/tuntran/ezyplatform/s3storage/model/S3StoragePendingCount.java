package com.tuntran.ezyplatform.s3storage.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class S3StoragePendingCount {

    private final int media;
    private final int staleObjects;
    private final int failing;
    private final boolean mediaCapped;
    private final boolean staleObjectsCapped;
}
