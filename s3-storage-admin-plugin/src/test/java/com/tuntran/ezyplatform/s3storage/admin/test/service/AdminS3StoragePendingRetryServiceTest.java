package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StoragePendingRetryService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.mockito.Matchers;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem.Kind.MEDIA;
import static com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem.Kind.STALE_OBJECT;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;

public class AdminS3StoragePendingRetryServiceTest {

    private static final long NOW = 5_000_000L;

    private AdminS3StorageSettingService s3StorageSettingService;
    private AdminS3StorageMediaPendingService pendingService;
    private AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private AdminMediaService mediaService;
    private S3StorageClient client;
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
        client = mock(S3StorageClient.class);
        when(s3StorageSettingService.getClient()).thenReturn(client);
        pendingService = mock(AdminS3StorageMediaPendingService.class);
        when(pendingService.now()).thenReturn(NOW);
        when(pendingService.getItems(any(S3StoragePendingItem.Kind.class), anyInt(), anyInt()))
            .thenReturn(Collections.emptyList());
        when(pendingService.recordFailure(any(S3StoragePendingItem.class))).thenReturn(60_000L);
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
    public void destroyStopsSchedulerTest() {
        instance.destroy();

        verify(scheduler).shutdownNow();
    }

    @Test
    public void incompleteSettingsSkipRetryTest() {
        when(s3StorageSettingService.getSettings()).thenReturn(new S3StorageSettings());

        assertEquals(instance.retryPending(), 0);
        verify(pendingService, never())
            .getItems(any(S3StoragePendingItem.Kind.class), anyInt(), anyInt());
    }

    @Test
    public void syncedMediaRowIsRemovedTest() {
        S3StoragePendingItem item = mediaItem(1L, 7L, 0, NOW);
        stubItems(MEDIA, 0, item);
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());

        assertEquals(instance.retryPending(), 1);
        verify(mediaVisibilityService, times(2)).syncVisibility(7L);
        verify(pendingService).remove(item);
        verify(pendingService, never()).markPending(anyLong());
        verify(pendingService, never()).recordFailure(any(S3StoragePendingItem.class));
    }

    @Test
    public void workChangedAfterRemovalIsMarkedAgainTest() {
        S3StoragePendingItem item = mediaItem(1L, 7L, 0, NOW);
        stubItems(MEDIA, 0, item);
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());
        when(mediaVisibilityService.syncVisibility(7L))
            .thenReturn(true)
            .thenThrow(new S3StorageException("s3 down"));

        assertEquals(instance.retryPending(), 0);
        verify(pendingService).remove(item);
        verify(pendingService).recordFailure(item);
    }

    @Test
    public void removedMediaObjectsAreDeletedTest() {
        S3StoragePendingItem item = mediaItem(1L, 8L, 0, NOW);
        stubItems(MEDIA, 0, item);
        when(mediaVisibilityService.deleteMediaObjects(8L)).thenReturn(true);

        assertEquals(instance.retryPending(), 1);
        verify(pendingService).remove(item);
    }

    @Test
    public void failedDeleteRecordsBackoffAndKeepsRowTest() {
        S3StoragePendingItem item = mediaItem(1L, 8L, 2, NOW);
        stubItems(MEDIA, 0, item);
        when(mediaVisibilityService.deleteMediaObjects(8L)).thenReturn(false);

        assertEquals(instance.retryPending(), 0);
        verify(pendingService, never()).remove(any(S3StoragePendingItem.class));
        verify(pendingService).recordFailure(item);
    }

    @Test
    public void failedSyncRecordsBackoffTest() {
        S3StoragePendingItem item = mediaItem(1L, 7L, 0, NOW);
        stubItems(MEDIA, 0, item);
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());
        when(mediaVisibilityService.syncVisibility(7L))
            .thenThrow(new S3StorageException("s3 down"));

        assertEquals(instance.retryPending(), 0);
        verify(pendingService, never()).remove(any(S3StoragePendingItem.class));
        verify(pendingService).recordFailure(item);
    }

    @Test
    public void recordFailureErrorDoesNotStopOtherRowsTest() {
        S3StoragePendingItem failing = mediaItem(1L, 7L, 0, NOW);
        S3StoragePendingItem healthy = mediaItem(2L, 9L, 0, NOW);
        stubItems(MEDIA, 0, failing, healthy);
        when(mediaService.getMediaById(7L)).thenReturn(MediaModel.builder().id(7L).build());
        when(mediaVisibilityService.syncVisibility(7L))
            .thenThrow(new S3StorageException("s3 down"));
        when(pendingService.recordFailure(failing)).thenThrow(new IllegalStateException("db"));
        when(mediaVisibilityService.deleteMediaObjects(9L)).thenReturn(true);

        assertEquals(instance.retryPending(), 1);
        verify(pendingService).remove(healthy);
    }

    @Test
    public void rowsNotDueAreSkippedTest() {
        S3StoragePendingItem waiting = mediaItem(1L, 7L, 3, NOW + 1);
        S3StoragePendingItem due = mediaItem(2L, 9L, 0, NOW);
        stubItems(MEDIA, 0, waiting, due);
        when(mediaVisibilityService.deleteMediaObjects(9L)).thenReturn(true);

        assertEquals(instance.retryPending(), 1);
        verify(mediaVisibilityService, never()).deleteMediaObjects(7L);
        verify(mediaService, never()).getMediaById(7L);
        verify(pendingService, never()).recordFailure(any(S3StoragePendingItem.class));
        assertEquals(instance.getCursor(MEDIA), 0);
    }

    @Test
    public void cursorRotatesPastFailingRowsTest() {
        int total = AdminS3StoragePendingRetryService.BATCH_SIZE + 50;
        List<S3StoragePendingItem> items = new ArrayList<>();
        for (int i = 0; i < total; ++i) {
            items.add(mediaItem(i, 1000L + i, 0, NOW));
        }
        int pageSize = AdminS3StoragePendingRetryService.PAGE_SIZE;
        when(pendingService.getItems(eq(MEDIA), anyInt(), eq(pageSize)))
            .thenAnswer(invocation -> {
                int offset = (Integer) invocation.getArguments()[1];
                return new ArrayList<>(
                    items.subList(Math.min(offset, total), Math.min(offset + pageSize, total))
                );
            });
        when(mediaVisibilityService.deleteMediaObjects(anyLong())).thenReturn(false);

        assertEquals(instance.retryPending(), 0);
        assertEquals(instance.getCursor(MEDIA), AdminS3StoragePendingRetryService.BATCH_SIZE);
        verify(mediaVisibilityService).deleteMediaObjects(1000L);
        verify(mediaVisibilityService, never()).deleteMediaObjects(1000L + total - 1);

        assertEquals(instance.retryPending(), 0);
        verify(mediaVisibilityService, atLeastOnce()).deleteMediaObjects(1000L + total - 1);
        assertEquals(instance.getCursor(MEDIA), 0);
    }

    @Test
    public void cursorAccountsForRowsRemovedInThePassTest() {
        int total = AdminS3StoragePendingRetryService.BATCH_SIZE * 2 + 50;
        List<S3StoragePendingItem> items = new ArrayList<>();
        for (int i = 0; i < total; ++i) {
            items.add(mediaItem(i, 1000L + i, 0, NOW));
        }
        int pageSize = AdminS3StoragePendingRetryService.PAGE_SIZE;
        when(pendingService.getItems(eq(MEDIA), anyInt(), eq(pageSize)))
            .thenAnswer(invocation -> {
                int offset = (Integer) invocation.getArguments()[1];
                int size = items.size();
                return new ArrayList<>(
                    items.subList(Math.min(offset, size), Math.min(offset + pageSize, size))
                );
            });
        doAnswer(invocation -> {
            items.remove(invocation.getArguments()[0]);
            return null;
        }).when(pendingService).remove(any(S3StoragePendingItem.class));
        when(mediaVisibilityService.deleteMediaObjects(anyLong())).thenReturn(true);

        int batch = AdminS3StoragePendingRetryService.BATCH_SIZE;
        assertEquals(instance.retryPending(), batch);
        assertEquals(instance.getCursor(MEDIA), 0);
        assertEquals(instance.retryPending(), batch);
        verify(mediaVisibilityService, atLeastOnce()).deleteMediaObjects(1000L + batch);
        verify(mediaVisibilityService, atLeastOnce()).deleteMediaObjects(1000L + batch * 2 - 1);
        assertEquals(instance.retryPending(), 50);
        verify(mediaVisibilityService, atLeastOnce()).deleteMediaObjects(1000L + total - 1);
        assertEquals(items.size(), 0);
    }

    @Test
    public void staleObjectOfAnotherBucketIsKeptTest() {
        when(client.getLocation()).thenReturn("http://127.0.0.1:9100/new");
        S3StoragePendingItem item = staleItem(3L, "p/public/a", "http://127.0.0.1:9100/old", 0);
        stubItems(STALE_OBJECT, 0, item);

        assertEquals(instance.retryPending(), 0);
        verify(client, never()).removeObject(any(String.class));
        verify(pendingService, never()).remove(any(S3StoragePendingItem.class));
        verify(pendingService, never()).recordFailure(any(S3StoragePendingItem.class));
    }

    @Test
    public void staleObjectOfSameBucketWithDifferentEndpointFormIsRemovedTest() {
        when(client.getLocation()).thenReturn("http://127.0.0.1:9100/media");
        S3StoragePendingItem item = staleItem(3L, "p/public/a", "HTTP://127.0.0.1:9100/media/", 0);
        stubItems(STALE_OBJECT, 0, item);

        assertEquals(instance.retryPending(), 1);
        verify(client).removeObject("p/public/a");
        verify(pendingService).remove(item);
    }

    @Test
    public void staleObjectOfCurrentBucketIsRemovedTest() {
        when(client.getLocation()).thenReturn("http://127.0.0.1:9100/media");
        S3StoragePendingItem item = staleItem(3L, "p/public/a", "http://127.0.0.1:9100/media", 0);
        stubItems(STALE_OBJECT, 0, item);

        assertEquals(instance.retryPending(), 1);
        verify(client).removeObject("p/public/a");
        verify(pendingService).remove(item);
    }

    @Test
    public void staleObjectReferencedByMediaIsNotRemovedTest() {
        S3StoragePendingItem item = staleItem(3L, "p/public/a", 0);
        stubItems(STALE_OBJECT, 0, item);
        when(mediaVisibilityService.isKeyReferenced(7L, "p/public/a")).thenReturn(true);

        assertEquals(instance.retryPending(), 1);
        verify(client, never()).removeObject(any(String.class));
        verify(pendingService).remove(item);
    }

    @Test
    public void staleObjectIsRemovedTest() {
        S3StoragePendingItem item = staleItem(3L, "p/public/a/v/x.png", 0);
        stubItems(STALE_OBJECT, 0, item);

        assertEquals(instance.retryPending(), 1);
        verify(client).removeObject("p/public/a/v/x.png");
        verify(pendingService).remove(item);
    }

    @Test
    public void staleObjectRemoveFailureBacksOffTest() {
        S3StoragePendingItem item = staleItem(3L, "p/public/a/v/x.png", 1);
        stubItems(STALE_OBJECT, 0, item);
        doThrow(new S3StorageException("s3 down")).when(client).removeObject("p/public/a/v/x.png");

        assertEquals(instance.retryPending(), 0);
        verify(pendingService, never()).remove(any(S3StoragePendingItem.class));
        verify(pendingService).recordFailure(item);
    }

    @Test
    public void blankStaleObjectRowIsDroppedTest() {
        S3StoragePendingItem item = staleItem(3L, "", 0);
        stubItems(STALE_OBJECT, 0, item);

        assertEquals(instance.retryPending(), 1);
        verify(client, never()).removeObject(any(String.class));
        verify(pendingService).remove(item);
    }

    private void stubItems(
        S3StoragePendingItem.Kind kind,
        int offset,
        S3StoragePendingItem... items
    ) {
        when(pendingService.getItems(kind, offset, AdminS3StoragePendingRetryService.PAGE_SIZE))
            .thenReturn(Arrays.asList(items));
    }

    private static S3StoragePendingItem mediaItem(
        long id,
        long mediaId,
        int attempts,
        long nextAttemptAt
    ) {
        return new S3StoragePendingItem(
            id,
            MEDIA,
            mediaId,
            null,
            null,
            attempts,
            nextAttemptAt
        );
    }

    private static S3StoragePendingItem staleItem(long id, String key, int attempts) {
        return staleItem(id, key, null, attempts);
    }

    private static S3StoragePendingItem staleItem(
        long id,
        String key,
        String location,
        int attempts
    ) {
        return new S3StoragePendingItem(id, STALE_OBJECT, 7L, key, location, attempts, NOW);
    }
}
