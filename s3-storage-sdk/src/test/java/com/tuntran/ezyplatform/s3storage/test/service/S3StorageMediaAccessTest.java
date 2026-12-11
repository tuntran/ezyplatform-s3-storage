package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.entity.MediaStatus;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaAccessTest {

    private MediaService mediaService;
    private S3StorageMediaAccess instance;

    @BeforeMethod
    public void setUp() {
        mediaService = mock(MediaService.class);
        instance = new S3StorageMediaAccess(mediaService, MediaStatus.ADDED::equalsValue);
    }

    @Test
    public void publicAddedMediaIsReadableTest() {
        assertTrue(instance.isAnonymouslyReadable(newMedia(true, "ADDED")));
    }

    @Test
    public void nullMediaIsNotReadableTest() {
        assertFalse(instance.isAnonymouslyReadable(null));
    }

    @Test
    public void notPublicMediaIsNotReadableTest() {
        assertFalse(instance.isAnonymouslyReadable(newMedia(false, "ADDED")));
    }

    @Test
    public void nonPublicStatusesAreNotReadableTest() {
        for (String status : new String[] {"REMOVED", "ARCHIVED", "PROTECTED", "DELETED", null}) {
            assertFalse(instance.isAnonymouslyReadable(newMedia(true, status)), status);
        }
    }

    @Test
    public void ownerOnlyMediaIsNotReadableTest() {
        when(mediaService.isAccessToOwnerOnlyByMediaId(1L)).thenReturn(true);
        assertFalse(instance.isAnonymouslyReadable(newMedia(true, "ADDED")));
    }

    @Test
    public void paymentRequiredMediaIsNotReadableTest() {
        when(mediaService.isPaymentRequiredByMediaId(1L)).thenReturn(true);
        assertFalse(instance.isAnonymouslyReadable(newMedia(true, "ADDED")));
    }

    @Test
    public void additionalPublicStatusIsReadableTest() {
        instance = new S3StorageMediaAccess(
            mediaService,
            status -> "ADDED".equals(status) || "PROTECTED".equals(status)
        );
        assertTrue(instance.isAnonymouslyReadable(newMedia(true, "PROTECTED")));
    }

    private static MediaModel newMedia(boolean publicMedia, String status) {
        return MediaModel.builder()
            .id(1L)
            .name("a.png")
            .status(status)
            .publicMedia(publicMedia)
            .build();
    }
}
