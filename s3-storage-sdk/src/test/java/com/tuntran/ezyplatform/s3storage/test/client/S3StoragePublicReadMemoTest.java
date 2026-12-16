package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3StoragePublicReadMemo;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StoragePublicReadMemoTest {

    private static final long RESULT_TTL = 300_000L;
    private static final long FAILURE_TTL = 60_000L;

    private AtomicLong now;
    private S3StoragePublicReadMemo instance;

    @BeforeMethod
    public void setUp() {
        now = new AtomicLong(1_000L);
        instance = new S3StoragePublicReadMemo(now::get, RESULT_TTL, FAILURE_TTL);
    }

    @Test
    public void readableResultIsProbedOnceWithinTtlTest() {
        AtomicInteger probes = new AtomicInteger();

        assertTrue(instance.get(() -> probes.incrementAndGet() > 0));
        now.addAndGet(RESULT_TTL - 1);
        assertTrue(instance.get(() -> probes.incrementAndGet() > 0));

        assertEquals(probes.get(), 1);
    }

    @Test
    public void notReadableResultIsRememberedTest() {
        AtomicInteger probes = new AtomicInteger();

        assertFalse(instance.get(() -> probes.incrementAndGet() < 0));
        assertFalse(instance.get(() -> probes.incrementAndGet() < 0));

        assertEquals(probes.get(), 1);
    }

    @Test
    public void resultIsProbedAgainAfterTtlTest() {
        AtomicInteger probes = new AtomicInteger();
        assertFalse(instance.get(() -> probes.incrementAndGet() > 1));

        now.addAndGet(RESULT_TTL);

        assertTrue(instance.get(() -> probes.incrementAndGet() > 1));
        assertEquals(probes.get(), 2);
    }

    @Test
    public void failedProbeFallsBackToNotReadableWithoutThrowingTest() {
        assertFalse(instance.get(() -> {
            throw new IllegalStateException("boom");
        }));
    }

    @Test
    public void failedProbeIsNotRepeatedWithinFailureTtlTest() {
        AtomicInteger probes = new AtomicInteger();
        for (int i = 0; i < 5; ++i) {
            assertFalse(instance.get(() -> {
                probes.incrementAndGet();
                throw new IllegalStateException("boom");
            }));
        }
        assertEquals(probes.get(), 1);

        now.addAndGet(FAILURE_TTL);

        assertTrue(instance.get(() -> probes.incrementAndGet() > 0));
        assertEquals(probes.get(), 2);
    }

    @Test
    public void recordedResultReplacesMemoryTest() {
        assertFalse(instance.get(() -> false));

        instance.record(true);

        assertTrue(instance.get(() -> {
            throw new IllegalStateException("must not probe");
        }));
    }

    @Test
    public void concurrentCallsProbeOnceAndOthersUseNotReadableTest() throws Exception {
        int threads = 8;
        CountDownLatch probeStarted = new CountDownLatch(1);
        CountDownLatch releaseProbe = new CountDownLatch(1);
        AtomicInteger probes = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            Future<Boolean> first = executor.submit(
                () -> instance.get(() -> {
                    probes.incrementAndGet();
                    probeStarted.countDown();
                    await(releaseProbe);
                    return true;
                })
            );
            assertTrue(probeStarted.await(5, TimeUnit.SECONDS));
            List<Future<Boolean>> others = new ArrayList<>();
            for (int i = 1; i < threads; ++i) {
                others.add(
                    executor.submit(
                        () -> instance.get(() -> {
                            probes.incrementAndGet();
                            return true;
                        })
                    )
                );
            }
            for (Future<Boolean> other : others) {
                assertFalse(other.get(5, TimeUnit.SECONDS));
            }
            releaseProbe.countDown();
            assertTrue(first.get(5, TimeUnit.SECONDS));
            assertEquals(probes.get(), 1);
            assertTrue(instance.get(() -> false));
        } finally {
            releaseProbe.countDown();
            executor.shutdownNow();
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
