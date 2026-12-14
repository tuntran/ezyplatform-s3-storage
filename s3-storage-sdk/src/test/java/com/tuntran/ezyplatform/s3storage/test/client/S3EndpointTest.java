package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class S3EndpointTest {

    @Test
    public void pathStyleTest() {
        S3Endpoint endpoint = new S3Endpoint(settings("http://127.0.0.1:9100/", "media", true));
        assertEquals(endpoint.hostHeader(), "127.0.0.1:9100");
        assertEquals(endpoint.canonicalUri(null), "/media");
        assertEquals(endpoint.canonicalUri("a b/c.png"), "/media/a%20b/c.png");
        assertEquals(
            endpoint.url("a/b.png", "x=1"),
            "http://127.0.0.1:9100/media/a/b.png?x=1"
        );
        assertEquals(endpoint.url(null, ""), "http://127.0.0.1:9100/media");
    }

    @Test
    public void pathStyleWithBasePathTest() {
        S3Endpoint endpoint = new S3Endpoint(settings("http://host/s3/", "media", true));
        assertEquals(endpoint.canonicalUri("k"), "/s3/media/k");
        assertEquals(endpoint.canonicalUri(null), "/s3/media");
    }

    @Test
    public void virtualHostStyleTest() {
        S3Endpoint endpoint = new S3Endpoint(settings("http://Example.com:9000", "media", false));
        assertEquals(endpoint.hostHeader(), "media.example.com:9000");
        assertEquals(endpoint.canonicalUri(null), "/");
        assertEquals(endpoint.canonicalUri("a/b"), "/a/b");
        assertEquals(
            endpoint.url("a/b", "location="),
            "http://media.example.com:9000/a/b?location="
        );
    }

    @Test
    public void defaultPortIsDroppedTest() {
        S3Endpoint http = new S3Endpoint(settings("http://example.com:80", "media", true));
        assertEquals(http.hostHeader(), "example.com");
        S3Endpoint https = new S3Endpoint(settings("https://example.com:443", "media", true));
        assertEquals(https.hostHeader(), "example.com");
        assertEquals(https.url("k", null), "https://example.com/media/k");
    }

    @Test
    public void bucketWithDotOverHttpsUsesPathStyleTest() {
        S3Endpoint https = new S3Endpoint(settings("https://example.com", "my.media", false));
        assertTrue(https.isPathStyle());
        assertEquals(https.hostHeader(), "example.com");
        assertEquals(https.canonicalUri("k"), "/my.media/k");
        S3Endpoint http = new S3Endpoint(settings("http://example.com", "my.media", false));
        assertEquals(http.hostHeader(), "my.media.example.com");
    }

    @Test
    public void awsRegionalHostTest() {
        S3StorageSettings settings = settings("https://s3.amazonaws.com", "media", true);
        settings.setRegion("ap-southeast-1");
        assertEquals(new S3Endpoint(settings).hostHeader(), "s3.ap-southeast-1.amazonaws.com");
        settings.setRegion("us-east-1");
        assertEquals(new S3Endpoint(settings).hostHeader(), "s3.amazonaws.com");
        settings.setRegion("");
        assertEquals(new S3Endpoint(settings).hostHeader(), "s3.amazonaws.com");
    }

    private static S3StorageSettings settings(String endpoint, String bucket, boolean pathStyle) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(endpoint);
        settings.setBucket(bucket);
        settings.setPathStyle(pathStyle);
        return settings;
    }
}
