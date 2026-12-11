package com.tuntran.ezyplatform.s3storage.test.event;

import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaRemovedEventHandler;
import com.tuntran.ezyplatform.s3storage.event.S3StorageMediaUpdatedEventHandler;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.event.MediaRemovedEvent;
import org.youngmonkeys.ezyplatform.event.MediaUpdatedEvent;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import static org.mockito.Matchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;

public class S3StorageMediaEventHandlersTest {

    private S3StorageMediaVisibilityService mediaVisibilityService;
    private S3StorageMediaRemovedEventHandler removedHandler;
    private S3StorageMediaUpdatedEventHandler updatedHandler;

    @BeforeMethod
    public void setUp() {
        mediaVisibilityService = mock(S3StorageMediaVisibilityService.class);
        removedHandler = new S3StorageMediaRemovedEventHandler(mediaVisibilityService) {};
        updatedHandler = new S3StorageMediaUpdatedEventHandler(mediaVisibilityService) {};
    }

    @Test
    public void removedMediaIsSyncedTest() {
        removedHandler.handleEventData(
            MediaRemovedEvent.builder()
                .byAdminId(1L)
                .media(MediaModel.builder().id(5L).status("REMOVED").build())
                .build()
        );

        verify(mediaVisibilityService).syncVisibilityQuietly(5L);
        assertEquals(removedHandler.getEventName(), MediaRemovedEvent.class.getName());
    }

    @Test
    public void removedEventWithoutMediaIsIgnoredTest() {
        removedHandler.handleEventData(MediaRemovedEvent.builder().build());

        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
    }

    @Test
    public void updatedMediaIsSyncedTest() {
        when(mediaVisibilityService.syncVisibilityQuietly(6L)).thenReturn(false);

        updatedHandler.handleEventData(
            MediaUpdatedEvent.builder()
                .media(MediaModel.builder().id(6L).build())
                .build()
        );

        verify(mediaVisibilityService).syncVisibilityQuietly(6L);
        assertEquals(updatedHandler.getEventName(), MediaUpdatedEvent.class.getName());
    }

    @Test
    public void updatedEventWithoutMediaIsIgnoredTest() {
        updatedHandler.handleEventData(MediaUpdatedEvent.builder().build());

        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
    }
}
