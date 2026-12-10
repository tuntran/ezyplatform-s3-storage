package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.util.Collections;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaVisibilityServiceTest {

    private static final String PUBLIC_KEY = "site/public/images/v1/a.png";
    private static final String PRIVATE_KEY = "site/private/images/v2/a.png";
    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE = "private, max-age=0, no-store";

    private S3StorageClient client;
    private S3StorageMediaObjectService mediaObjectService;
    private MediaService mediaService;
    private S3StorageMediaVisibilityService instance;

    @BeforeMethod
    public void setUp() {
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        S3StorageSettingService settingService = mock(S3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        mediaObjectService = mock(S3StorageMediaObjectService.class);
        mediaService = mock(MediaService.class);
        instance = new S3StorageMediaVisibilityService(
            settingService,
            mediaObjectService,
            mediaService,
            () -> "v2"
        );
    }

    @Test
    public void legacyMediaIsIgnoredTest() {
        assertFalse(instance.syncVisibility(1L));
        verify(mediaService, never()).getMediaById(anyLong());
        verify(client, never()).copyObject(any(), any(), any(), any());
    }

    @Test
    public void missingMediaIsIgnoredTest() {
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject(PUBLIC_KEY));
        assertFalse(instance.syncVisibility(1L));
        verify(client, never()).copyObject(any(), any(), any(), any());
    }

    @Test
    public void sameVisibilityIsNoOpTest() {
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject(PUBLIC_KEY));
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(true));

        assertFalse(instance.syncVisibility(1L));

        verify(client, never()).copyObject(any(), any(), any(), any());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void moveToPrivateTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(
            PUBLIC_KEY,
            Collections.emptyMap(),
            10,
            20
        );
        S3StorageMediaObject moved = new S3StorageMediaObject(
            PRIVATE_KEY,
            Collections.emptyMap(),
            10,
            20
        );
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(false));

        assertTrue(instance.syncVisibility(1L));

        verify(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);
        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(client).removeObject(PUBLIC_KEY);
        verify(client, never()).removeObject(PRIVATE_KEY);
    }

    @Test
    public void moveToPublicTest() {
        S3StorageMediaObject current = new S3StorageMediaObject("site/private/images/v1/a.png");
        S3StorageMediaObject moved = new S3StorageMediaObject("site/public/images/v2/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(true));

        assertTrue(instance.syncVisibility(1L));

        verify(client).copyObject(
            "site/private/images/v1/a.png",
            "site/public/images/v2/a.png",
            null,
            PUBLIC_CACHE
        );
        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(client).removeObject("site/private/images/v1/a.png");
    }

    @Test
    public void changedBeforeSaveRemovesCopiesTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject other = new S3StorageMediaObject("site/public/images/v9/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, other);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(false));

        assertFalse(instance.syncVisibility(1L));

        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void changedAfterSaveRemovesOwnCopiesTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject other = new S3StorageMediaObject("site/private/images/v9/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, other);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(false));

        assertFalse(instance.syncVisibility(1L));

        verify(mediaObjectService).saveMediaObject(1L, new S3StorageMediaObject(PRIVATE_KEY));
        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void copyFailureKeepsCurrentKeyTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(
            PUBLIC_KEY,
            Collections.singletonMap("original_a.png", "site/public/images/v1/original_a.png")
        );
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(false));
        doThrow(new S3StorageException("boom")).when(client).copyObject(
            "site/public/images/v1/original_a.png",
            "site/private/images/v2/original_a.png",
            null,
            PRIVATE_CACHE
        );

        assertThrows(S3StorageException.class, () -> instance.syncVisibility(1L));

        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void copyFailureCausedByConcurrentMoveIsIgnoredTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject other = new S3StorageMediaObject("site/private/images/v9/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, other);
        when(mediaService.getMediaById(1L)).thenReturn(newMedia(false));
        doThrow(new S3StorageException("source object not found"))
            .when(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);

        assertFalse(instance.syncVisibility(1L));

        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(client, never()).removeObject(anyString());
    }

    private static MediaModel newMedia(boolean publicMedia) {
        return MediaModel.builder()
            .id(1L)
            .name("a.png")
            .publicMedia(publicMedia)
            .build();
    }
}
