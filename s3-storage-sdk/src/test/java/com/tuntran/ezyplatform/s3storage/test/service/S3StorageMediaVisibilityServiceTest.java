package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaPendingService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class S3StorageMediaVisibilityServiceTest {

    private static final String PUBLIC_KEY = "site/public/images/v1/a.png";
    private static final String PRIVATE_KEY = "site/private/images/v2/a.png";
    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String LOCATION = "http://127.0.0.1:9100/media";
    private static final String PRIVATE_CACHE = "private, max-age=0, no-store";

    private S3StorageClient client;
    private S3StorageMediaObjectService mediaObjectService;
    private MediaService mediaService;
    private S3StorageMediaAccess mediaAccess;
    private S3StorageMediaPendingService pendingService;
    private S3StorageMediaVisibilityService instance;

    @BeforeMethod
    public void setUp() {
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        when(client.getLocation()).thenReturn(LOCATION);
        mediaObjectService = mock(S3StorageMediaObjectService.class);
        mediaService = mock(MediaService.class);
        mediaAccess = mock(S3StorageMediaAccess.class);
        pendingService = mock(S3StorageMediaPendingService.class);
        instance = newInstance(() -> "v2");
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
        mockMedia(true);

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
        mockMedia(false);

        assertTrue(instance.syncVisibility(1L));

        verify(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);
        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(client).removeObject(PUBLIC_KEY);
        verify(client, never()).removeObject(PRIVATE_KEY);
    }

    @Test
    public void restrictedPublicMediaMovesToPrivateTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject moved = new S3StorageMediaObject(PRIVATE_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        MediaModel media = newMedia(true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(false);

        assertTrue(instance.syncVisibility(1L));

        verify(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);
        verify(mediaObjectService).saveMediaObject(1L, moved);
    }

    @Test
    public void moveToPublicTest() {
        S3StorageMediaObject current = new S3StorageMediaObject("site/private/images/v1/a.png");
        S3StorageMediaObject moved = new S3StorageMediaObject("site/public/images/v2/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        mockMedia(true);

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
    public void foreignPrefixKeyMovesToCurrentPrefixTest() {
        S3StorageMediaObject current = new S3StorageMediaObject("old/public/images/v1/a.png");
        S3StorageMediaObject moved = new S3StorageMediaObject(PRIVATE_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        mockMedia(false);

        assertTrue(instance.syncVisibility(1L));

        verify(client).copyObject("old/public/images/v1/a.png", PRIVATE_KEY, null, PRIVATE_CACHE);
        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(client).removeObject("old/public/images/v1/a.png");
    }

    @Test
    public void readabilityChangedDuringMoveIsFollowedTest() {
        Iterator<String> versions = Arrays.asList("v2", "v3").iterator();
        instance = newInstance(versions::next);
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject moved = new S3StorageMediaObject(PRIVATE_KEY);
        S3StorageMediaObject movedBack = new S3StorageMediaObject("site/public/images/v3/a.png");
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(current, current, moved, moved, moved, movedBack);
        MediaModel media = newMedia(true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(false, true);

        assertTrue(instance.syncVisibility(1L));

        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(mediaObjectService).saveMediaObject(1L, movedBack);
        verify(client).copyObject(PRIVATE_KEY, "site/public/images/v3/a.png", null, PUBLIC_CACHE);
    }

    @Test
    public void changedBeforeSaveRemovesCopiesAndRereadsTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject other = new S3StorageMediaObject("site/private/images/v9/a.png");
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, other);
        mockMedia(false);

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
        mockMedia(false);

        assertFalse(instance.syncVisibility(1L));

        verify(mediaObjectService).saveMediaObject(1L, new S3StorageMediaObject(PRIVATE_KEY));
        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void neverConsistentThrowsTest() {
        AtomicInteger version = new AtomicInteger();
        when(mediaObjectService.getMediaObject(1L)).thenAnswer(
            invocation -> new S3StorageMediaObject(
                "site/public/images/v" + version.incrementAndGet() + "0/a.png"
            )
        );
        mockMedia(false);

        assertThrows(S3StorageException.class, () -> instance.syncVisibility(1L));

        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(client, times(4)).copyObject(anyString(), anyString(), any(), anyString());
    }

    @Test
    public void copyFailureKeepsCurrentKeyTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(
            PUBLIC_KEY,
            Collections.singletonMap("original_a.png", "site/public/images/v1/original_a.png")
        );
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current);
        mockMedia(false);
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
        mockMedia(false);
        doThrow(new S3StorageException("source object not found"))
            .when(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);

        assertFalse(instance.syncVisibility(1L));

        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void copyWithLostResponseTracksDestinationWhenRemovalFailsTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current);
        mockMedia(false);
        doThrow(new S3StorageException("read timed out"))
            .when(client).copyObject(PUBLIC_KEY, PRIVATE_KEY, null, PRIVATE_CACHE);
        doThrow(new S3StorageException("s3 down")).when(client).removeObject(PRIVATE_KEY);

        assertThrows(S3StorageException.class, () -> instance.syncVisibility(1L));

        verify(pendingService).markStaleObjects(1L, Collections.singleton(PRIVATE_KEY), LOCATION);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void saveCommittedBeforeErrorKeepsCopiesAndRemovesSourcesTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject moved = new S3StorageMediaObject(PRIVATE_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        mockMedia(false);
        doThrow(new S3StorageException("connection reset"))
            .when(mediaObjectService).saveMediaObject(1L, moved);

        assertTrue(instance.syncVisibility(1L));

        verify(client, never()).removeObject(PRIVATE_KEY);
        verify(client).removeObject(PUBLIC_KEY);
    }

    @Test
    public void saveFailureKeepsCopiesReferencedByAnotherWriterTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject other = new S3StorageMediaObject(PRIVATE_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, other, other);
        mockMedia(false);
        doThrow(new S3StorageException("conflict"))
            .when(mediaObjectService).saveMediaObject(anyLong(), any());

        instance.syncVisibility(1L);

        verify(client, never()).removeObject(PRIVATE_KEY);
    }

    @Test
    public void saveFailureWithUnchangedMetaRemovesCopiesAndThrowsTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current);
        mockMedia(false);
        doThrow(new S3StorageException("db down"))
            .when(mediaObjectService).saveMediaObject(anyLong(), any());

        assertThrows(S3StorageException.class, () -> instance.syncVisibility(1L));

        verify(client).removeObject(PRIVATE_KEY);
        verify(client, never()).removeObject(PUBLIC_KEY);
    }

    @Test
    public void removeUnreferencedObjectsSkipsKeysOfTheMediaTest() {
        when(mediaObjectService.getMediaObject(3L))
            .thenReturn(new S3StorageMediaObject("a"));

        instance.removeUnreferencedObjectsOrTrack(3L, Arrays.asList("a", "b"));

        verify(client, never()).removeObject("a");
        verify(client).removeObject("b");
    }

    @Test
    public void isKeyReferencedTest() {
        when(mediaObjectService.getMediaObject(3L))
            .thenReturn(new S3StorageMediaObject("a"));

        assertTrue(instance.isKeyReferenced(3L, "a"));
        assertFalse(instance.isKeyReferenced(3L, "b"));
        assertFalse(instance.isKeyReferenced(4L, "a"));
    }

    @Test
    public void syncQuietlyMarksPendingOnFailureTest() {
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject(PUBLIC_KEY));
        mockMedia(false);
        doThrow(new S3StorageException("down"))
            .when(client).copyObject(anyString(), anyString(), any(), anyString());

        assertFalse(instance.syncVisibilityQuietly(1L));

        verify(pendingService).markPending(1L);
    }

    @Test
    public void syncQuietlySuccessDoesNotMarkPendingTest() {
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject(PUBLIC_KEY));
        mockMedia(true);

        assertTrue(instance.syncVisibilityQuietly(1L));

        verify(pendingService, never()).markPending(anyLong());
    }

    @Test
    public void deleteMediaObjectsRemovesKeysAndMetaTest() {
        when(mediaObjectService.getMediaObject(1L)).thenReturn(
            new S3StorageMediaObject(
                PUBLIC_KEY,
                Collections.singletonMap("original_a.png", "site/public/images/v1/original_a.png")
            )
        );

        assertTrue(instance.deleteMediaObjectsQuietly(1L));

        verify(client).removeObject(PUBLIC_KEY);
        verify(client).removeObject("site/public/images/v1/original_a.png");
        verify(mediaObjectService).deleteMediaObject(1L);
        verify(pendingService, never()).markPending(anyLong());
    }

    @Test
    public void deleteMediaObjectsKeepsMetaWhenRemovalFailsTest() {
        when(mediaObjectService.getMediaObject(1L)).thenReturn(
            new S3StorageMediaObject(
                PUBLIC_KEY,
                Collections.singletonMap("original_a.png", "site/public/images/v1/original_a.png")
            )
        );
        doThrow(new S3StorageException("down")).when(client).removeObject(PUBLIC_KEY);

        assertFalse(instance.deleteMediaObjectsQuietly(1L));

        verify(client).removeObject("site/public/images/v1/original_a.png");
        verify(mediaObjectService, never()).deleteMediaObject(anyLong());
        verify(pendingService).markPending(1L);
    }

    @Test
    public void deleteWithoutMediaObjectIsDoneTest() {
        assertTrue(instance.deleteMediaObjects(1L));
        verify(client, never()).removeObject(anyString());
    }

    @Test
    public void withMediaLockReturnsActionResultTest() {
        assertEquals(instance.withMediaLock(1L, () -> "done"), "done");
    }

    @Test
    public void oldKeyRemovalFailureAfterMoveIsTrackedTest() {
        S3StorageMediaObject current = new S3StorageMediaObject(PUBLIC_KEY);
        S3StorageMediaObject moved = new S3StorageMediaObject(PRIVATE_KEY);
        when(mediaObjectService.getMediaObject(1L)).thenReturn(current, current, moved);
        mockMedia(false);
        doThrow(new S3StorageException("s3 down")).when(client).removeObject(PUBLIC_KEY);

        assertTrue(instance.syncVisibility(1L));

        verify(mediaObjectService).saveMediaObject(1L, moved);
        verify(pendingService).markStaleObjects(1L, Collections.singleton(PUBLIC_KEY), LOCATION);
    }

    @Test
    public void removeObjectsOrTrackTracksOnlyFailedKeysTest() {
        doThrow(new S3StorageException("s3 down")).when(client).removeObject("a");

        instance.removeObjectsOrTrack(3L, Arrays.asList("a", "b"));

        verify(client).removeObject("b");
        verify(pendingService).markStaleObjects(3L, Collections.singleton("a"), LOCATION);
    }

    @Test
    public void removeObjectsOrTrackSuccessIsNotTrackedTest() {
        instance.removeObjectsOrTrack(3L, Arrays.asList("a", "b"));

        verify(pendingService, never()).markStaleObjects(anyLong(), any(), any());
    }

    @Test
    public void tryWithMediaLockFailsFastWhenBusyTest() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = holdLock(1L, locked, release);
        try {
            assertThrows(
                S3StorageException.class,
                () -> instance.tryWithMediaLock(1L, 50L, () -> "never")
            );
            assertEquals(instance.tryWithMediaLock(2L, 50L, () -> "other"), "other");
        } finally {
            release.countDown();
            holder.join(5000L);
        }
        assertEquals(instance.tryWithMediaLock(1L, 50L, () -> "done"), "done");
        assertEquals(instance.getLockCount(), 0);
    }

    @Test
    public void syncForRequestSucceedsTest() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            S3StorageMediaVisibilityService service = newInstance(executor, () -> 0L);
            assertTrue(service.syncVisibilityForRequest(1L));
            verify(pendingService, never()).markPending(anyLong());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void syncForRequestIsRateLimitedPerMediaTest() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicLong now = new AtomicLong(1000L);
        try {
            S3StorageMediaVisibilityService service = newInstance(executor, now::get);
            assertTrue(service.syncVisibilityForRequest(1L));
            assertFalse(service.syncVisibilityForRequest(1L));
            assertTrue(service.syncVisibilityForRequest(2L));
            now.addAndGet(30_000L);
            assertTrue(service.syncVisibilityForRequest(1L));
            verify(mediaObjectService, times(2)).getMediaObject(1L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void syncForRequestGivesUpWhenMediaIsBusyTest() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        S3StorageMediaVisibilityService service = newInstance(executor, () -> 0L);
        Thread holder = holdLock(service, 1L, locked, release);
        try {
            assertFalse(service.syncVisibilityForRequest(1L));
            verify(pendingService, atLeastOnce()).markPending(1L);
            verify(mediaObjectService, never()).getMediaObject(1L);
        } finally {
            release.countDown();
            holder.join(5000L);
            executor.shutdownNow();
        }
    }

    @Test
    public void syncForRequestDoesNotWaitForSlowS3Test() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch release = new CountDownLatch(1);
        when(mediaObjectService.getMediaObject(1L)).thenAnswer(invocation -> {
            release.await(10L, TimeUnit.SECONDS);
            return null;
        });
        S3StorageMediaVisibilityService service = newInstance(executor, () -> 0L);
        try {
            assertFalse(service.syncVisibilityForRequest(1L));
            verify(pendingService).markPending(1L);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    public void syncForRequestRejectedIsPendingTest() {
        ExecutorService executor = mock(ExecutorService.class);
        when(executor.submit(any(Callable.class)))
            .thenThrow(new RejectedExecutionException("full"));
        S3StorageMediaVisibilityService service = newInstance(executor, () -> 0L);

        assertFalse(service.syncVisibilityForRequest(1L));
        verify(pendingService).markPending(1L);

        service.destroy();
        verify(executor).shutdownNow();
    }

    private Thread holdLock(long mediaId, CountDownLatch locked, CountDownLatch release)
        throws InterruptedException {
        return holdLock(instance, mediaId, locked, release);
    }

    private static Thread holdLock(
        S3StorageMediaVisibilityService service,
        long mediaId,
        CountDownLatch locked,
        CountDownLatch release
    ) throws InterruptedException {
        Thread holder = new Thread(() -> service.withMediaLock(mediaId, () -> {
            locked.countDown();
            try {
                release.await(10L, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        }));
        holder.start();
        if (!locked.await(5L, TimeUnit.SECONDS)) {
            fail("lock holder did not start");
        }
        return holder;
    }

    private S3StorageMediaVisibilityService newInstance(
        ExecutorService executor,
        LongSupplier clock
    ) {
        S3StorageSettingService settingService = mock(S3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        return new S3StorageMediaVisibilityService(
            settingService,
            mediaObjectService,
            mediaService,
            mediaAccess,
            pendingService,
            () -> "v2",
            clock,
            executor
        );
    }

    private S3StorageMediaVisibilityService newInstance(Supplier<String> versionSupplier) {
        S3StorageSettingService settingService = mock(S3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        return new S3StorageMediaVisibilityService(
            settingService,
            mediaObjectService,
            mediaService,
            mediaAccess,
            pendingService,
            versionSupplier
        );
    }

    private void mockMedia(boolean readable) {
        MediaModel media = newMedia(readable);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(readable);
    }

    private static MediaModel newMedia(boolean publicMedia) {
        return MediaModel.builder()
            .id(1L)
            .name("a.png")
            .typeText("IMAGE")
            .publicMedia(publicMedia)
            .build();
    }
}
