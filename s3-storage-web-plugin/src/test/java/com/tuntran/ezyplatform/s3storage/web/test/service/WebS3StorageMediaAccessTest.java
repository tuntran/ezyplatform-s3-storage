package com.tuntran.ezyplatform.s3storage.web.test.service;

import com.tuntran.ezyplatform.s3storage.web.service.WebS3StorageMediaAccess;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.web.manager.WebMediaStatusManager;
import org.youngmonkeys.ezyplatform.web.service.WebMediaService;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class WebS3StorageMediaAccessTest {

    @Test
    public void usesWebPublicStatusesTest() {
        WebMediaService mediaService = mock(WebMediaService.class);
        WebMediaStatusManager mediaStatusManager = mock(WebMediaStatusManager.class);
        when(mediaStatusManager.isPublicStatus("ADDED")).thenReturn(true);
        when(mediaService.isPaymentRequiredByMediaId(3L)).thenReturn(true);
        WebS3StorageMediaAccess instance = new WebS3StorageMediaAccess(
            mediaService,
            mediaStatusManager
        );

        assertTrue(instance.isAnonymouslyReadable(newMedia(1L, "ADDED")));
        assertFalse(instance.isAnonymouslyReadable(newMedia(2L, "REMOVED")));
        assertFalse(instance.isAnonymouslyReadable(newMedia(3L, "ADDED")));
    }

    private static MediaModel newMedia(long id, String status) {
        return MediaModel.builder()
            .id(id)
            .status(status)
            .publicMedia(true)
            .build();
    }
}
