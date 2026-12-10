package com.tuntran.ezyplatform.s3storage.admin.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class S3StorageMigrationProgress {

    public static final int MAX_RECENT_ERRORS = 10;
    public static final int MAX_ERROR_LENGTH = 200;

    private S3StorageMigrationState state = S3StorageMigrationState.NOT_STARTED;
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
    private List<String> recentErrors = new ArrayList<>();

    public static S3StorageMigrationProgress start(long total, long now) {
        S3StorageMigrationProgress answer = new S3StorageMigrationProgress();
        answer.state = S3StorageMigrationState.RUNNING;
        answer.total = Math.max(total, 0L);
        answer.startedAt = now;
        return answer;
    }

    @JsonIgnore
    public boolean isRunning() {
        return state == S3StorageMigrationState.RUNNING;
    }

    public void addResult(long mediaId, S3StorageMigrationResult result) {
        if (result == S3StorageMigrationResult.MIGRATED) {
            ++migrated;
        } else if (result == S3StorageMigrationResult.MISSING) {
            ++missing;
        } else {
            ++skipped;
        }
        processItem(mediaId);
    }

    public void addFailure(long mediaId, String message) {
        ++failed;
        addError("media " + mediaId + ": " + message);
        processItem(mediaId);
    }

    public void finish(S3StorageMigrationState finalState, long now, String message) {
        if (finalState == S3StorageMigrationState.RUNNING
            || finalState == S3StorageMigrationState.NOT_STARTED
        ) {
            throw new IllegalArgumentException("invalid final state: " + finalState);
        }
        state = finalState;
        finishedAt = now;
        if (message != null) {
            addError(message);
        }
    }

    public S3StorageMigrationProgress toInterrupted() {
        S3StorageMigrationProgress answer = copy();
        if (answer.isRunning()) {
            answer.state = S3StorageMigrationState.STOPPED;
            answer.interrupted = true;
        }
        return answer;
    }

    public S3StorageMigrationProgress copy() {
        S3StorageMigrationProgress answer = new S3StorageMigrationProgress();
        answer.state = state;
        answer.interrupted = interrupted;
        answer.total = total;
        answer.processed = processed;
        answer.migrated = migrated;
        answer.skipped = skipped;
        answer.missing = missing;
        answer.failed = failed;
        answer.startedAt = startedAt;
        answer.finishedAt = finishedAt;
        answer.lastMediaId = lastMediaId;
        answer.recentErrors = new ArrayList<>(
            recentErrors == null ? new ArrayList<>() : recentErrors
        );
        return answer;
    }

    private void processItem(long mediaId) {
        ++processed;
        lastMediaId = Math.max(lastMediaId, mediaId);
        total = Math.max(total, processed);
    }

    private void addError(String message) {
        if (recentErrors == null) {
            recentErrors = new ArrayList<>();
        }
        String text = message.length() > MAX_ERROR_LENGTH
            ? message.substring(0, MAX_ERROR_LENGTH)
            : message;
        recentErrors.add(text);
        while (recentErrors.size() > MAX_RECENT_ERRORS) {
            recentErrors.remove(0);
        }
    }
}
