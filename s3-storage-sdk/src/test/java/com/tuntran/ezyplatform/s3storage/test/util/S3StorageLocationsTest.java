package com.tuntran.ezyplatform.s3storage.test.util;

import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

public class S3StorageLocationsTest {

    @Test
    public void locationOfIgnoresTrailingSlashCaseAndDefaultPortTest() {
        String expected = "https://s3.example.com/media";
        assertEquals(S3StorageLocations.locationOf("https://s3.example.com", "media"), expected);
        assertEquals(S3StorageLocations.locationOf("https://s3.example.com/", "media"), expected);
        assertEquals(S3StorageLocations.locationOf("HTTPS://S3.Example.com:443", "media"), expected);
        assertEquals(
            S3StorageLocations.locationOf("http://127.0.0.1:80", "media"),
            "http://127.0.0.1/media"
        );
    }

    @Test
    public void locationOfKeepsNonDefaultPortAndBucketCaseTest() {
        assertEquals(
            S3StorageLocations.locationOf("http://127.0.0.1:9100", "Media"),
            "http://127.0.0.1:9100/Media"
        );
    }

    @Test
    public void normalizeLocationKeepsDifferentBucketsApartTest() {
        assertEquals(
            S3StorageLocations.normalizeLocation("http://127.0.0.1:9100/old/"),
            "http://127.0.0.1:9100/old"
        );
        assertEquals(S3StorageLocations.normalizeLocation("plain/bucket/"), "plain/bucket");
    }
}
