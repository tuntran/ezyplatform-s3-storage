package com.tuntran.ezyplatform.s3storage.test.client.remote;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;

import java.util.List;

public final class S3ExternalE2ECleanup {

    private final int recorded;
    private final int deleted;
    private final int failed;
    private final int leftover;

    private S3ExternalE2ECleanup(int recorded, int deleted, int failed, int leftover) {
        this.recorded = recorded;
        this.deleted = deleted;
        this.failed = failed;
        this.leftover = leftover;
    }

    public static S3ExternalE2ECleanup run(
        GuardedS3HttpClient httpClient,
        S3StorageClient client,
        String runPrefix
    ) {
        List<String> keys = httpClient.writtenKeys();
        int deleted = 0;
        int failed = 0;
        for (String key : keys) {
            try {
                client.removeObject(key);
                ++deleted;
            } catch (RuntimeException e) {
                ++failed;
            }
        }
        int leftover;
        try {
            leftover = client.listObjects(runPrefix + "/").size();
        } catch (RuntimeException e) {
            leftover = -1;
        }
        return new S3ExternalE2ECleanup(keys.size(), deleted, failed, leftover);
    }

    public boolean isClean() {
        return failed == 0 && leftover == 0;
    }

    public String describe() {
        return "recorded keys=" + recorded + " deleted=" + deleted + " failed=" + failed
            + " leftover after cleanup=" + leftover;
    }
}
