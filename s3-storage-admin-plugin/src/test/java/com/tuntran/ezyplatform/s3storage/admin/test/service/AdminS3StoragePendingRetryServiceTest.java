package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StoragePendingRetryService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.mockito.Matchers;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;

public class AdminS3StoragePendingRetryServiceTest {

    private AdminS3StorageSettingService s3StorageSettingService;
    private AdminS3StorageMediaPendingService pendingService;
    private AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private AdminMediaService mediaService;
    private ScheduledExecutorService scheduler;
    private AdminS3StoragePendingRetryService instance;

    @BeforeMethod
    @SuppressWarnings("unchecked")
    public void setUp() {
        s3StorageSettingService = mock(AdminS3StorageSettingService.class);
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setBucket("media");
        settings.setAccessKey("access");
        settings.setSecretKey("secret");
        when(s3StorageSettingService.getSettings()).thenReturn(settings);
        pendingService = mock(AdminS3StorageMediaPendingService.class);
        when(pendingService.now()).thenReturn(5000L);
        mediaVisibilityService = mock(AdminS3StorageMediaVisibilityService.class);
        when(mediaVisibilityService.withMediaLock(anyLong(), Matchers.<Supplier<Object>>any()))
            .thenAnswer(invocation -> ((Supplier<Object>) invocation.getArguments()[1]).get());
        mediaService = mock(AdminMediaService.class);
        scheduler = mock(ScheduledExecutorService.class);
        instance = new AdminS3StoragePendingRetryService(
            s3StorageSettingService,
            pendingService,
            mediaVisibilityService,
            mediaService,
            scheduler
        );
    }

    @Test
    public void startSchedulesEveryMinuteTest() {
        instance.start();

        verify(scheduler).scheduleWithFixedDelay(
            any(Runnable.class),
            eq(60L),
            eq(60L),
            eq(TimeUnit.SECONDS)
        );
    }

    @Test
    public void incompleteSettingsSkipRetryTest() {
        when(s3StorageSettingService.getSettings()).thenReturn(new S3StorageSettings());

        assertEquals(instance.retryPending(), 0);

        verify(pendingService, never()).getPendingMediaIds(anyInt());
    }

    @Test
    public void existingMediaIsSyncedAndClearedTest() {
        when(pendingService.getPendingMediaIds(100)).thenReturn(Collections.singletonList(7L));
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());

        assertEquals(instance.retryPending(), 1);

        verify(mediaVisibilityService).syncVisibility(7L);
        verify(mediaVisibilityService, never()).deleteMediaObjects(anyLong());
        verify(pendingService).removePendingMarkedBefore(7L, 5000L);
    }

    @Test
    public void deletedMediaObjectsAreRemovedAndClearedTest() {
        when(pendingService.getPendingMediaIds(100)).thenReturn(Collections.singletonList(8L));
        when(mediaVisibilityService.deleteMediaObjects(8L)).thenReturn(true);

        assertEquals(instance.retryPending(), 1);

        verify(mediaVisibilityService).deleteMediaObjects(8L);
        verify(mediaVisibilityService, never()).syncVisibility(anyLong());
        verify(pendingService).removePendingMarkedBefore(8L, 5000L);
    }

    @Test
    public void failedDeleteStaysPendingTest() {
        when(pendingService.getPendingMediaIds(100)).thenReturn(Collections.singletonList(8L));
        when(mediaVisibilityService.deleteMediaObjects(8L)).thenReturn(false);

        assertEquals(instance.retryPending(), 0);

        verify(pendingService, never()).removePendingMarkedBefore(anyLong(), anyLong());
    }

    @Test
    public void failedSyncStaysPendingAndOthersContinueTest() {
        when(pendingService.getPendingMediaIds(100)).thenReturn(Arrays.asList(7L, 9L));
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());
        when(mediaService.getMediaById(9L)).thenReturn(MediaModel.builder().id(9L).build());
        when(mediaVisibilityService.syncVisibility(7L)).thenThrow(new S3StorageException("down"));

        assertEquals(instance.retryPending(), 1);

        verify(pendingService, never()).removePendingMarkedBefore(eq(7L), anyLong());
        verify(pendingService).removePendingMarkedBefore(9L, 5000L);
    }
}
