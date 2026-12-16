package com.tuntran.ezyplatform.s3storage.client;

import com.tvd12.ezyfox.util.EzyLoggable;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public class S3StoragePublicReadMemo extends EzyLoggable {

    private final LongSupplier clock;
    private final long resultTtlMillis;
    private final long failureTtlMillis;
    private final AtomicBoolean probing = new AtomicBoolean();
    private volatile Entry entry;

    public S3StoragePublicReadMemo(
        LongSupplier clock,
        long resultTtlMillis,
        long failureTtlMillis
    ) {
        this.clock = clock;
        this.resultTtlMillis = resultTtlMillis;
        this.failureTtlMillis = failureTtlMillis;
    }

    public boolean get(BooleanSupplier probe) {
        Entry current = entry;
        if (isFresh(current)) {
            return current.readable;
        }
        if (!probing.compareAndSet(false, true)) {
            return false;
        }
        try {
            current = entry;
            if (isFresh(current)) {
                return current.readable;
            }
            return probeAndRemember(probe);
        } finally {
            probing.set(false);
        }
    }

    public void record(boolean readable) {
        entry = new Entry(readable, clock.getAsLong() + resultTtlMillis);
    }

    private boolean probeAndRemember(BooleanSupplier probe) {
        try {
            boolean readable = probe.getAsBoolean();
            record(readable);
            return readable;
        } catch (RuntimeException e) {
            logger.warn("can not check anonymous read of public prefix", e);
            entry = new Entry(false, clock.getAsLong() + failureTtlMillis);
            return false;
        }
    }

    private boolean isFresh(Entry current) {
        return current != null && clock.getAsLong() < current.expiresAt;
    }

    private static final class Entry {
        private final boolean readable;
        private final long expiresAt;

        private Entry(boolean readable, long expiresAt) {
            this.readable = readable;
            this.expiresAt = expiresAt;
        }
    }
}
