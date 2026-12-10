package com.tuntran.ezyplatform.s3storage.test.util;

import com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

public class S3StorageCacheControlsTest {

    @Test
    public void objectCacheControlTest() {
        assertEquals(
            S3StorageCacheControls.objectCacheControl(true),
            "public, max-age=31536000, immutable"
        );
        assertEquals(
            S3StorageCacheControls.objectCacheControl(false),
            "private, max-age=0, no-store"
        );
    }

    @Test
    public void redirectCacheControlTest() {
        assertEquals(S3StorageCacheControls.redirectCacheControl(true), "public, max-age=60");
        assertEquals(S3StorageCacheControls.redirectCacheControl(false), "private, no-store");
    }
}
