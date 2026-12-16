package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3StoragePublicReadMemo;
import com.tuntran.ezyplatform.s3storage.client.S3StoragePublicReadMemo.Outcome;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StoragePublicReadMemoTest {

    private static final long RESULT_TTL = 300_000L;
    private static final long RETRY_TTL = 60_000L;

    private AtomicLong now;
    private S3StoragePublicReadMemo instance;

    @BeforeMethod
    public void setUp() {
        now = new AtomicLong(1_000L);
        instance = new S3StoragePublicReadMemo(now::get, RESULT_TTL, RETRY_TTL);
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        instance.close();
    }

    @Test
    public void getWithoutResultReturnsUnknownAndProbesInBackgroundTest() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger probes = new AtomicInteger();

        Outcome first = instance.get(() -> {
            probes.incrementAndGet();
            await(release);
            return Outcome.READABLE;
        });

        assertEquals(first, Outcome.UNKNOWN);
        assertTrue(instance.isProbing());
        release.countDown();
        awaitIdle();
        assertEquals(instance.get(() -> Outcome.DENIED), Outcome.READABLE);
        assertEquals(probes.get(), 1);
    }

    @Test
    public void concurrentGetsStartOnlyOneProbeAndKeepOldResultTest() throws Exception {
        instance.record(true);
        now.addAndGet(RESULT_TTL);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger probes = new AtomicInteger();

        for (int i = 0; i < 10; ++i) {
            assertEquals(
                instance.get(() -> {
                    probes.incrementAndGet();
                    await(release);
                    return Outcome.DENIED;
                }),
                Outcome.READABLE
            );
        }
        release.countDown();
        awaitIdle();

        assertEquals(probes.get(), 1);
        assertEquals(instance.get(() -> Outcome.READABLE), Outcome.DENIED);
    }

    @Test
    public void definitiveResultIsNotProbedAgainWithinTtlTest() throws Exception {
        AtomicInteger probes = new AtomicInteger();
        instance.get(() -> {
            probes.incrementAndGet();
            return Outcome.DENIED;
        });
        awaitIdle();

        now.addAndGet(RESULT_TTL - 1);
        assertEquals(instance.get(() -> Outcome.READABLE), Outcome.DENIED);
        awaitIdle();

        assertEquals(probes.get(), 1);
    }

    @Test
    public void definitiveResultIsProbedAgainAfterTtlTest() throws Exception {
        instance.get(() -> Outcome.DENIED);
        awaitIdle();

        now.addAndGet(RESULT_TTL);
        assertEquals(instance.get(() -> Outcome.READABLE), Outcome.DENIED);
        awaitIdle();

        assertEquals(instance.get(() -> Outcome.DENIED), Outcome.READABLE);
    }

    @Test
    public void unknownProbeKeepsOldDefinitiveResultAndRetriesAfterOneMinuteTest()
        throws Exception {
        instance.record(true);
        now.addAndGet(RESULT_TTL);
        AtomicInteger probes = new AtomicInteger();
        instance.get(() -> {
            probes.incrementAndGet();
            return Outcome.UNKNOWN;
        });
        awaitIdle();

        now.addAndGet(RETRY_TTL - 1);
        assertEquals(instance.get(() -> Outcome.DENIED), Outcome.READABLE);
        awaitIdle();
        assertEquals(probes.get(), 1);

        now.addAndGet(1);
        assertEquals(instance.get(() -> {
            probes.incrementAndGet();
            return Outcome.DENIED;
        }), Outcome.READABLE);
        awaitIdle();
        assertEquals(probes.get(), 2);
        assertEquals(instance.get(() -> Outcome.READABLE), Outcome.DENIED);
    }

    @Test
    public void unknownProbeWithoutOldResultStaysUnknownTest() throws Exception {
        instance.get(() -> Outcome.UNKNOWN);
        awaitIdle();

        assertEquals(instance.get(() -> Outcome.UNKNOWN), Outcome.UNKNOWN);
    }

    @Test
    public void throwingProbeCountsAsUnknownTest() throws Exception {
        instance.record(false);
        now.addAndGet(RESULT_TTL);

        instance.get(() -> {
            throw new IllegalStateException("boom");
        });
        awaitIdle();

        assertEquals(instance.get(() -> Outcome.READABLE), Outcome.DENIED);
        assertFalse(instance.isProbing());
    }

    @Test
    public void recordedResultReplacesMemoryAndSkipsProbeTest() throws Exception {
        instance.record(true);

        assertEquals(
            instance.get(() -> {
                throw new IllegalStateException("must not probe");
            }),
            Outcome.READABLE
        );
        assertFalse(instance.isProbing());
    }

    @Test
    public void closedMemoNeverProbesTest() {
        instance.close();
        AtomicInteger probes = new AtomicInteger();

        assertEquals(instance.get(() -> {
            probes.incrementAndGet();
            return Outcome.READABLE;
        }), Outcome.UNKNOWN);

        assertEquals(probes.get(), 0);
    }

    private void awaitIdle() throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (instance.isProbing()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("probe did not finish");
            }
            Thread.sleep(10);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
