package com.tuntran.ezyplatform.s3storage.test.util;

import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;

public class S3StorageUrlsTest {

    @Test
    public void pathStyleTest() {
        assertEquals(
            S3StorageUrls.buildPublicUrl(
                "http://127.0.0.1:9100/",
                "media",
                true,
                "",
                "site/public/images/v1/a.png"
            ),
            "http://127.0.0.1:9100/media/site/public/images/v1/a.png"
        );
    }

    @Test
    public void virtualHostStyleTest() {
        assertEquals(
            S3StorageUrls.buildPublicUrl(
                "https://s3.ap-southeast-1.amazonaws.com",
                "media",
                false,
                null,
                "public/images/v1/a.png"
            ),
            "https://media.s3.ap-southeast-1.amazonaws.com/public/images/v1/a.png"
        );
    }

    @Test
    public void endpointWithPortAndBasePathTest() {
        assertEquals(
            S3StorageUrls.buildPublicUrl(
                "https://storage.example.com:8443/s3/",
                "media",
                false,
                "",
                "public/a.png"
            ),
            "https://media.storage.example.com:8443/s3/public/a.png"
        );
    }

    @Test
    public void publicBaseUrlTest() {
        assertEquals(
            S3StorageUrls.buildPublicUrl(
                "http://127.0.0.1:9100",
                "media",
                true,
                " https://cdn.example.com/assets// ",
                "public/images/v1/a.png"
            ),
            "https://cdn.example.com/assets/public/images/v1/a.png"
        );
    }

    @Test
    public void encodeKeyTest() {
        assertEquals(
            S3StorageUrls.encodeKey("public/images/v1/my file+1~ảnh.png"),
            "public/images/v1/my%20file%2B1~%E1%BA%A3nh.png"
        );
    }

    @Test
    public void invalidEndpointTest() {
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageUrls.buildPublicUrl("127.0.0.1:9100", "b", true, "", "k")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageUrls.buildPublicUrl("ftp://host", "b", true, "", "k")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageUrls.buildPublicUrl("", "b", true, "", "k")
        );
    }
}
