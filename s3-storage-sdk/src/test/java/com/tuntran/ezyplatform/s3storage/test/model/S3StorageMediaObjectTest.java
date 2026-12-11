package com.tuntran.ezyplatform.s3storage.test.model;

import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaObjectTest {

    @Test
    public void getKeyByNameTest() {
        S3StorageMediaObject object = new S3StorageMediaObject(
            "p/public/images/v2/a.jpg",
            Collections.singletonMap("original_a.png", "p/public/images/v2/original_a.png")
        );
        assertEquals(object.getKeyByName("a.jpg"), "p/public/images/v2/a.jpg");
        assertEquals(object.getKeyByName("a.png"), "p/public/images/v2/a.jpg");
        assertEquals(object.getKeyByName(null), "p/public/images/v2/a.jpg");
        assertEquals(
            object.getKeyByName("original_a.png"),
            "p/public/images/v2/original_a.png"
        );
    }

    @Test
    public void rejectBlankKeyTest() {
        assertThrows(IllegalArgumentException.class, () -> new S3StorageMediaObject(" "));
    }

    @Test
    public void replaceWithoutKeepingOldObjectTest() {
        S3StorageMediaObject oldObject = new S3StorageMediaObject("k/v1/a.png");
        S3StorageMediaObject newObject = oldObject.replace(
            new S3StorageMediaObject("k/v2/a.png", Collections.emptyMap(), 3, 4),
            null
        );
        assertEquals(newObject.getKey(), "k/v2/a.png");
        assertTrue(newObject.getExtraKeys().isEmpty());
        assertEquals(newObject.getWidth(), 3);
        assertEquals(newObject.getHeight(), 4);
        assertEquals(oldObject.getObsoleteKeys(newObject), Collections.singleton("k/v1/a.png"));
    }

    @Test
    public void replaceKeepingOldObjectTest() {
        Map<String, String> extraKeys = new LinkedHashMap<>();
        extraKeys.put("replaced_1_a.png", "k/v0/a.png");
        extraKeys.put("original_a.png", "k/v1/original_a.png");
        S3StorageMediaObject oldObject = new S3StorageMediaObject("k/v1/a.png", extraKeys);
        S3StorageMediaObject newObject = oldObject.replace(
            new S3StorageMediaObject(
                "k/v2/a.png",
                Collections.singletonMap("original_a.png", "k/v2/original_a.png")
            ),
            "replaced_2_a.png"
        );
        assertEquals(newObject.getKey(), "k/v2/a.png");
        assertEquals(newObject.getKeyByName("replaced_2_a.png"), "k/v1/a.png");
        assertEquals(newObject.getKeyByName("replaced_1_a.png"), "k/v0/a.png");
        assertEquals(newObject.getKeyByName("original_a.png"), "k/v2/original_a.png");
        assertEquals(
            oldObject.getObsoleteKeys(newObject),
            Collections.singleton("k/v1/original_a.png")
        );
        assertEquals(
            newObject.getAllKeys(),
            new HashSet<>(
                Arrays.asList(
                    "k/v2/a.png",
                    "k/v0/a.png",
                    "k/v1/a.png",
                    "k/v2/original_a.png"
                )
            )
        );
    }

    @Test
    public void visibilityMovesToPrivateTest() {
        Map<String, String> extraKeys = new LinkedHashMap<>();
        extraKeys.put("original_a.png", "site/public/images/v2/original_a.png");
        extraKeys.put("replaced_1_a.png", "site/public/images/v1/a.png");
        S3StorageMediaObject object = new S3StorageMediaObject(
            "site/public/images/v2/a.jpg",
            extraKeys,
            640,
            480
        );
        Iterator<String> versions = Arrays.asList("n1", "n2").iterator();

        Map<String, String> moves = object.getVisibilityMoves("site", false, "images", versions::next);

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("site/public/images/v2/a.jpg", "site/private/images/n1/a.jpg");
        expected.put(
            "site/public/images/v2/original_a.png",
            "site/private/images/n1/original_a.png"
        );
        expected.put("site/public/images/v1/a.png", "site/private/images/n2/a.png");
        assertEquals(moves, expected);
        S3StorageMediaObject moved = object.renameKeys(moves);
        assertEquals(moved.getKey(), "site/private/images/n1/a.jpg");
        assertEquals(
            moved.getKeyByName("original_a.png"),
            "site/private/images/n1/original_a.png"
        );
        assertEquals(moved.getKeyByName("replaced_1_a.png"), "site/private/images/n2/a.png");
        assertEquals(moved.getWidth(), 640);
        assertEquals(moved.getHeight(), 480);
        assertTrue(moved.getVisibilityMoves("site", false, "images", versions::next).isEmpty());
    }

    @Test
    public void visibilityMovesToPublicTest() {
        S3StorageMediaObject object = new S3StorageMediaObject("site/private/files/v1/a.pdf");

        Map<String, String> moves = object.getVisibilityMoves("site", true, "files", () -> "n1");

        assertEquals(
            moves,
            Collections.singletonMap("site/private/files/v1/a.pdf", "site/public/files/n1/a.pdf")
        );
    }

    @Test
    public void visibilityMovesSkipMatchingAndMoveForeignKeysTest() {
        Map<String, String> extraKeys = new LinkedHashMap<>();
        extraKeys.put("replaced_1_a.png", "old/public/images/v1/a.png");
        extraKeys.put("replaced_2_a.png", "site/private/images/v2/a.png");
        extraKeys.put("replaced_3_a.png", "a.png");
        S3StorageMediaObject object = new S3StorageMediaObject(
            "site/public/images/v3/a.png",
            extraKeys
        );
        Iterator<String> versions = Arrays.asList("n1", "n2", "n3").iterator();

        Map<String, String> moves = object.getVisibilityMoves(
            "site",
            true,
            "images",
            versions::next
        );

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("old/public/images/v1/a.png", "site/public/images/n1/a.png");
        expected.put("site/private/images/v2/a.png", "site/public/images/n2/a.png");
        expected.put("a.png", "site/public/images/n3/a.png");
        assertEquals(moves, expected);
        assertTrue(
            new S3StorageMediaObject("site/public/images/v3/a.png")
                .getVisibilityMoves("site", true, "images", () -> "n1")
                .isEmpty()
        );
    }

    @Test
    public void visibilityMovesForeignPrivateKeyToPrivateTest() {
        S3StorageMediaObject object = new S3StorageMediaObject("old/private/files/v1/a.pdf");

        Map<String, String> moves = object.getVisibilityMoves("site", false, "files", () -> "n1");

        assertEquals(
            moves,
            Collections.singletonMap("old/private/files/v1/a.pdf", "site/private/files/n1/a.pdf")
        );
    }

    @Test
    public void negativeImageSizeIsZeroTest() {
        S3StorageMediaObject object = new S3StorageMediaObject(
            "k",
            Collections.emptyMap(),
            -1,
            -2
        );
        assertEquals(object.getWidth(), 0);
        assertEquals(object.getHeight(), 0);
    }
}
