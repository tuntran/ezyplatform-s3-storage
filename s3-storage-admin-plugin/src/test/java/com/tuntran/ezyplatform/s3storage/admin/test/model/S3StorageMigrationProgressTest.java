package com.tuntran.ezyplatform.s3storage.admin.test.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationProgress;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationState;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMigrationProgressTest {

    @Test
    public void newProgressIsNotStartedTest() {
        S3StorageMigrationProgress progress = new S3StorageMigrationProgress();
        assertEquals(progress.getState(), S3StorageMigrationState.NOT_STARTED);
        assertFalse(progress.isRunning());
        assertEquals(progress.getProcessed(), 0L);
        assertTrue(progress.getRecentErrors().isEmpty());
    }

    @Test
    public void countResultsTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(5L, 100L);
        assertTrue(progress.isRunning());
        assertEquals(progress.getStartedAt(), 100L);

        progress.addResult(3L, S3StorageMigrationResult.MIGRATED);
        progress.addResult(4L, S3StorageMigrationResult.SKIPPED);
        progress.addResult(7L, S3StorageMigrationResult.MISSING);
        progress.addFailure(9L, "boom");

        assertEquals(progress.getProcessed(), 4L);
        assertEquals(progress.getMigrated(), 1L);
        assertEquals(progress.getSkipped(), 1L);
        assertEquals(progress.getMissing(), 1L);
        assertEquals(progress.getFailed(), 1L);
        assertEquals(progress.getLastMediaId(), 9L);
        assertEquals(progress.getTotal(), 5L);
        assertEquals(progress.getRecentErrors().size(), 1);
        assertEquals(progress.getRecentErrors().get(0), "media 9: boom");
    }

    @Test
    public void totalGrowsWithProcessedTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(1L, 0L);
        progress.addResult(1L, S3StorageMigrationResult.MIGRATED);
        progress.addResult(2L, S3StorageMigrationResult.MIGRATED);
        assertEquals(progress.getTotal(), 2L);
    }

    @Test
    public void recentErrorsAreBoundedTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(0L, 0L);
        StringBuilder longMessage = new StringBuilder();
        for (int i = 0; i < 500; ++i) {
            longMessage.append('x');
        }
        for (int i = 1; i <= 15; ++i) {
            progress.addFailure(i, longMessage.toString());
        }

        assertEquals(
            progress.getRecentErrors().size(),
            S3StorageMigrationProgress.MAX_RECENT_ERRORS
        );
        assertTrue(progress.getRecentErrors().get(0).startsWith("media 6: "));
        for (String error : progress.getRecentErrors()) {
            assertEquals(error.length(), S3StorageMigrationProgress.MAX_ERROR_LENGTH);
        }
        assertEquals(progress.getFailed(), 15L);
    }

    @Test
    public void finishTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(0L, 1L);
        progress.finish(S3StorageMigrationState.COMPLETED, 9L, null);
        assertEquals(progress.getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(progress.getFinishedAt(), 9L);
        assertTrue(progress.getRecentErrors().isEmpty());

        progress.finish(S3StorageMigrationState.FAILED, 10L, "migration failed: x");
        assertEquals(progress.getRecentErrors().get(0), "migration failed: x");
    }

    @Test
    public void finishWithInvalidStateTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(0L, 1L);
        assertThrows(
            IllegalArgumentException.class,
            () -> progress.finish(S3StorageMigrationState.RUNNING, 2L, null)
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> progress.finish(S3StorageMigrationState.NOT_STARTED, 2L, null)
        );
    }

    @Test
    public void runningBecomesInterruptedStopTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(3L, 1L);
        progress.addResult(1L, S3StorageMigrationResult.MIGRATED);

        S3StorageMigrationProgress interrupted = progress.toInterrupted();

        assertEquals(interrupted.getState(), S3StorageMigrationState.STOPPED);
        assertTrue(interrupted.isInterrupted());
        assertEquals(interrupted.getMigrated(), 1L);
        assertTrue(progress.isRunning());
    }

    @Test
    public void finishedProgressIsNotInterruptedTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(0L, 1L);
        progress.finish(S3StorageMigrationState.COMPLETED, 2L, null);

        S3StorageMigrationProgress answer = progress.toInterrupted();

        assertEquals(answer.getState(), S3StorageMigrationState.COMPLETED);
        assertFalse(answer.isInterrupted());
    }

    @Test
    public void copyIsIndependentTest() {
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(0L, 1L);
        S3StorageMigrationProgress copy = progress.copy();
        progress.addFailure(1L, "a");
        assertTrue(copy.getRecentErrors().isEmpty());
        assertEquals(copy.getFailed(), 0L);
    }

    @Test
    public void jsonRoundTripTest() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(2L, 5L);
        progress.addResult(4L, S3StorageMigrationResult.MIGRATED);
        progress.addFailure(6L, "bad");

        String json = objectMapper.writeValueAsString(progress);
        S3StorageMigrationProgress read = objectMapper.readValue(
            json,
            S3StorageMigrationProgress.class
        );

        assertFalse(json.contains("\"running\""), json);
        assertTrue(json.contains("\"state\":\"RUNNING\""), json);
        assertEquals(read.getState(), S3StorageMigrationState.RUNNING);
        assertEquals(read.getProcessed(), 2L);
        assertEquals(read.getMigrated(), 1L);
        assertEquals(read.getFailed(), 1L);
        assertEquals(read.getLastMediaId(), 6L);
        assertEquals(read.getStartedAt(), 5L);
        assertEquals(read.getRecentErrors(), progress.getRecentErrors());
    }
}
