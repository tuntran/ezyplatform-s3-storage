package com.tuntran.ezyplatform.s3storage.test.util;

import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import org.testng.annotations.Test;

import java.time.LocalDateTime;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageObjectKeysTest {

    @Test
    public void normalizePathTest() {
        assertEquals(S3StorageObjectKeys.normalizePath(null), "");
        assertEquals(S3StorageObjectKeys.normalizePath(""), "");
        assertEquals(S3StorageObjectKeys.normalizePath("/"), "");
        assertEquals(S3StorageObjectKeys.normalizePath("  "), "");
        assertEquals(S3StorageObjectKeys.normalizePath("/media/"), "media");
        assertEquals(S3StorageObjectKeys.normalizePath("a//b/./c/"), "a/b/c");
        assertEquals(S3StorageObjectKeys.normalizePath("\\site\\media "), "site/media");
    }

    @Test
    public void normalizePathRejectsParentSegmentTest() {
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.normalizePath("a/../b")
        );
    }

    @Test
    public void buildObjectKeyWithoutPrefixTest() {
        assertEquals(
            S3StorageObjectKeys.buildObjectKey("", true, "images", "v1", "cat.png"),
            "public/images/v1/cat.png"
        );
        assertEquals(
            S3StorageObjectKeys.buildObjectKey(null, false, "files", "v2", "doc.pdf"),
            "private/files/v2/doc.pdf"
        );
    }

    @Test
    public void buildObjectKeyWithPrefixTest() {
        assertEquals(
            S3StorageObjectKeys.buildObjectKey("/my-site//media/", true, "/images/", "v1", "a.png"),
            "my-site/media/public/images/v1/a.png"
        );
        assertEquals(
            S3StorageObjectKeys.buildObjectKey("site", false, "", "v1", "a.png"),
            "site/private/v1/a.png"
        );
    }

    @Test
    public void buildObjectKeyRejectsInvalidSegmentsTest() {
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.buildObjectKey("", true, "images", "", "a.png")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.buildObjectKey("", true, "images", "v1", "x/a.png")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.buildObjectKey("", true, "images", "v1", "..")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.buildObjectKey("", true, "images", "v1", null)
        );
    }

    @Test
    public void publicKeyPrefixTest() {
        assertEquals(S3StorageObjectKeys.publicKeyPrefix(""), "public/");
        assertEquals(S3StorageObjectKeys.publicKeyPrefix("/a/b/"), "a/b/public/");
        assertEquals(S3StorageObjectKeys.visibilityPrefix("a", false), "a/private");
    }

    @Test
    public void newVersionUsesUtcTimeAndShortSuffixTest() {
        LocalDateTime time = LocalDateTime.of(2026, 12, 10, 3, 4, 5, 6_000_000);
        assertEquals(
            S3StorageObjectKeys.newVersion(time, "0123456789abcdef"),
            "20261210030405006-01234567"
        );
        assertEquals(S3StorageObjectKeys.newVersion(time, "abc"), "20261210030405006-abc");
    }

    @Test
    public void newVersionIsSingleSegmentAndUniqueTest() {
        String first = S3StorageObjectKeys.newVersion();
        String second = S3StorageObjectKeys.newVersion();
        assertNotEquals(first, second);
        assertTrue(first.matches("\\d{17}-[0-9a-f]{8}"), first);
        assertEquals(
            S3StorageObjectKeys.buildObjectKey("site", true, "images", first, "a.png"),
            "site/public/images/" + first + "/a.png"
        );
    }

    @Test
    public void isPublicKeyTest() {
        assertTrue(S3StorageObjectKeys.isPublicKey("site", "site/public/images/v1/a.png"));
        assertTrue(S3StorageObjectKeys.isPublicKey("", "public/images/v1/a.png"));
        assertFalse(S3StorageObjectKeys.isPublicKey("site", "site/private/images/v1/a.png"));
        assertFalse(S3StorageObjectKeys.isPublicKey("other", "site/public/images/v1/a.png"));
        assertFalse(S3StorageObjectKeys.isPublicKey("site", "site/publicity/a.png"));
        assertFalse(S3StorageObjectKeys.isPublicKey("site", null));
    }

    @Test
    public void getVisibilityOrNullTest() {
        assertEquals(
            S3StorageObjectKeys.getVisibilityOrNull("site", "site/public/images/v/a.png"),
            Boolean.TRUE
        );
        assertEquals(
            S3StorageObjectKeys.getVisibilityOrNull("site", "site/private/images/v/a.png"),
            Boolean.FALSE
        );
        assertEquals(
            S3StorageObjectKeys.getVisibilityOrNull("", "private/images/v/a.png"),
            Boolean.FALSE
        );
        assertNull(S3StorageObjectKeys.getVisibilityOrNull("site", "other/public/v/a.png"));
        assertNull(S3StorageObjectKeys.getVisibilityOrNull("site", "site/publicity/v/a.png"));
        assertNull(S3StorageObjectKeys.getVisibilityOrNull("site", null));
    }

    @Test
    public void getVersionTest() {
        assertEquals(S3StorageObjectKeys.getVersion("site/public/images/v1/a.png"), "v1");
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.getVersion("a.png")
        );
    }

    @Test
    public void changeVisibilityTest() {
        assertEquals(
            S3StorageObjectKeys.changeVisibility("site", "site/public/images/v1/a.png", false, "v2"),
            "site/private/images/v2/a.png"
        );
        assertEquals(
            S3StorageObjectKeys.changeVisibility("", "private/videos/v1/a.mp4", true, "v2"),
            "public/videos/v2/a.mp4"
        );
        assertEquals(
            S3StorageObjectKeys.changeVisibility("site", "site/public/images/v1/a.png", true, "v2"),
            "site/public/images/v2/a.png"
        );
    }

    @Test
    public void changeVisibilityRejectsInvalidKeyTest() {
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.changeVisibility("site", "x/public/i/v/a.png", true, "v2")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.changeVisibility("site", "site/public/a.png", false, "v2")
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> S3StorageObjectKeys.changeVisibility("site", "site/public/i/v/a.png", false, "a/b")
        );
    }
}
