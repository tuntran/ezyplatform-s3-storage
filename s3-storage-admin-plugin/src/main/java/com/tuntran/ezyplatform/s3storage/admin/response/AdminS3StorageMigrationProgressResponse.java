package com.tuntran.ezyplatform.s3storage.admin.response;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class AdminS3StorageMigrationProgressResponse {
    private String state;
    private boolean running;
    private boolean interrupted;
    private long total;
    private long processed;
    private long migrated;
    private long skipped;
    private long missing;
    private long failed;
    private long startedAt;
    private long finishedAt;
    private long lastMediaId;
    private List<String> recentErrors;
}
