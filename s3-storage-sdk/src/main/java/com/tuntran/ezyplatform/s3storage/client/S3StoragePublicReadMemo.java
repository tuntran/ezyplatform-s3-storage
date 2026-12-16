package com.tuntran.ezyplatform.s3storage.client;

import com.tvd12.ezyfox.util.EzyLoggable;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public class S3StoragePublicReadMemo extends EzyLoggable implements AutoCloseable {

    public static final String THREAD_NAME = "s3-storage-public-read-probe";

    public enum Outcome {
        READABLE,
        DENIED,
        UNKNOWN
    }

    private final LongSupplier clock;
    private final long resultTtlMillis;
    private final long retryTtlMillis;
    private final AtomicBoolean probing = new AtomicBoolean();
    private final ThreadPoolExecutor executor;
    private volatile Outcome known;
    private volatile long nextProbeAt;
    private volatile boolean closed;

    public S3StoragePublicReadMemo(
        LongSupplier clock,
        long resultTtlMillis,
        long retryTtlMillis
    ) {
        this.clock = clock;
        this.resultTtlMillis = resultTtlMillis;
        this.retryTtlMillis = retryTtlMillis;
        this.executor = new ThreadPoolExecutor(
            1,
            1,
            5,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            runnable -> {
                Thread thread = new Thread(runnable, THREAD_NAME);
                thread.setDaemon(true);
                return thread;
            }
        );
        this.executor.allowCoreThreadTimeOut(true);
    }

    public Outcome get(Supplier<Outcome> probe) {
        if (!closed && clock.getAsLong() >= nextProbeAt && probing.compareAndSet(false, true)) {
            try {
                executor.execute(() -> probeInBackground(probe));
            } catch (RejectedExecutionException e) {
                probing.set(false);
            }
        }
        Outcome answer = known;
        return answer == null ? Outcome.UNKNOWN : answer;
    }

    public void record(boolean readable) {
        known = readable ? Outcome.READABLE : Outcome.DENIED;
        nextProbeAt = clock.getAsLong() + resultTtlMillis;
    }

    public boolean isProbing() {
        return probing.get();
    }

    @Override
    public void close() {
        closed = true;
        executor.shutdownNow();
    }

    private void probeInBackground(Supplier<Outcome> probe) {
        try {
            Outcome outcome = probe.get();
            if (closed) {
                return;
            }
            if (outcome == Outcome.READABLE || outcome == Outcome.DENIED) {
                known = outcome;
                nextProbeAt = clock.getAsLong() + resultTtlMillis;
            } else {
                nextProbeAt = clock.getAsLong() + retryTtlMillis;
            }
        } catch (RuntimeException e) {
            logger.warn("can not check anonymous read of public prefix", e);
            nextProbeAt = clock.getAsLong() + retryTtlMillis;
        } finally {
            probing.set(false);
        }
    }
}
