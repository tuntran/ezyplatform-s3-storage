package com.tuntran.ezyplatform.s3storage.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.util.EzyDestroyable;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_VISIBILITY_SYNC_ROUNDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.REQUEST_SYNC_INTERVAL_MILLIS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.REQUEST_SYNC_TIMEOUT_MILLIS;
import static com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls.objectCacheControl;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;
import static org.youngmonkeys.ezyplatform.util.MediaTypes.getMediaFolder;

public class S3StorageMediaVisibilityService extends EzyLoggable implements EzyDestroyable {

    public static final int REQUEST_SYNC_THREADS = 2;
    public static final int REQUEST_SYNC_QUEUE_SIZE = 64;
    public static final int MAX_REQUEST_SYNC_ENTRIES = 10000;
    public static final String REQUEST_SYNC_THREAD_NAME = "s3-storage-request-sync";

    private final S3StorageSettingService s3StorageSettingService;
    private final S3StorageMediaObjectService mediaObjectService;
    private final MediaService mediaService;
    private final S3StorageMediaAccess mediaAccess;
    private final S3StorageMediaPendingService pendingService;
    private final S3StorageMediaFiles mediaFiles;
    private final Supplier<String> versionSupplier;
    private final LongSupplier clock;
    private final ConcurrentHashMap<Long, MediaLock> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Long> requestSyncTimes = new ConcurrentHashMap<>();
    private final ExecutorService requestSyncExecutor;

    public S3StorageMediaVisibilityService(
        S3StorageSettingService s3StorageSettingService,
        S3StorageMediaObjectService mediaObjectService,
        MediaService mediaService,
        S3StorageMediaAccess mediaAccess,
        S3StorageMediaPendingService pendingService
    ) {
        this(
            s3StorageSettingService,
            mediaObjectService,
            mediaService,
            mediaAccess,
            pendingService,
            S3StorageObjectKeys::newVersion
        );
    }

    public S3StorageMediaVisibilityService(
        S3StorageSettingService s3StorageSettingService,
        S3StorageMediaObjectService mediaObjectService,
        MediaService mediaService,
        S3StorageMediaAccess mediaAccess,
        S3StorageMediaPendingService pendingService,
        Supplier<String> versionSupplier
    ) {
        this(
            s3StorageSettingService,
            mediaObjectService,
            mediaService,
            mediaAccess,
            pendingService,
            versionSupplier,
            System::currentTimeMillis,
            newRequestSyncExecutor()
        );
    }

    public S3StorageMediaVisibilityService(
        S3StorageSettingService s3StorageSettingService,
        S3StorageMediaObjectService mediaObjectService,
        MediaService mediaService,
        S3StorageMediaAccess mediaAccess,
        S3StorageMediaPendingService pendingService,
        Supplier<String> versionSupplier,
        LongSupplier clock,
        ExecutorService requestSyncExecutor
    ) {
        this.s3StorageSettingService = s3StorageSettingService;
        this.mediaObjectService = mediaObjectService;
        this.mediaService = mediaService;
        this.mediaAccess = mediaAccess;
        this.pendingService = pendingService;
        this.mediaFiles = new S3StorageMediaFiles(s3StorageSettingService::getClient);
        this.versionSupplier = versionSupplier;
        this.clock = clock;
        this.requestSyncExecutor = requestSyncExecutor;
    }

    public <T> T withMediaLock(long mediaId, Supplier<T> action) {
        MediaLock lock = acquireLock(mediaId);
        lock.lock.lock();
        try {
            return action.get();
        } finally {
            lock.lock.unlock();
            releaseLock(mediaId);
        }
    }

    public <T> T tryWithMediaLock(long mediaId, long timeoutMillis, Supplier<T> action) {
        MediaLock lock = acquireLock(mediaId);
        try {
            if (!lock.lock.tryLock(timeoutMillis, TimeUnit.MILLISECONDS)) {
                throw new S3StorageException("media: " + mediaId + " is busy");
            }
        } catch (InterruptedException e) {
            releaseLock(mediaId);
            Thread.currentThread().interrupt();
            throw new S3StorageException("interrupted while waiting for media: " + mediaId, e);
        } catch (RuntimeException e) {
            releaseLock(mediaId);
            throw e;
        }
        try {
            return action.get();
        } finally {
            lock.lock.unlock();
            releaseLock(mediaId);
        }
    }

    public int getLockCount() {
        return locks.size();
    }

    public boolean syncVisibilityForRequest(long mediaId) {
        if (!claimRequestSync(mediaId)) {
            return false;
        }
        Future<Boolean> future;
        try {
            future = requestSyncExecutor.submit(() -> syncWithinRequestBudget(mediaId));
        } catch (RejectedExecutionException e) {
            logger.warn("too many s3 moves for requests, media: {} will be retried", mediaId);
            pendingService.markPending(mediaId);
            return false;
        }
        try {
            return future.get(REQUEST_SYNC_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            logger.warn("s3 move of media: {} did not finish in time, it will be retried", mediaId);
            pendingService.markPending(mediaId);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException e) {
            logger.warn("s3 move of media: {} failed", mediaId, e.getCause());
            pendingService.markPending(mediaId);
            return false;
        }
    }

    private boolean syncWithinRequestBudget(long mediaId) {
        try {
            return tryWithMediaLock(mediaId, REQUEST_SYNC_TIMEOUT_MILLIS, () -> {
                syncVisibility(mediaId);
                return Boolean.TRUE;
            });
        } catch (RuntimeException e) {
            logger.error(
                "can not move s3 objects of media: {} for a request, will retry",
                mediaId,
                e
            );
            pendingService.markPending(mediaId);
            return false;
        }
    }

    private boolean claimRequestSync(long mediaId) {
        long now = clock.getAsLong();
        boolean[] claimed = {false};
        requestSyncTimes.compute(mediaId, (id, last) -> {
            if (last == null || now - last >= REQUEST_SYNC_INTERVAL_MILLIS) {
                claimed[0] = true;
                return now;
            }
            return last;
        });
        if (requestSyncTimes.size() > MAX_REQUEST_SYNC_ENTRIES) {
            requestSyncTimes.values().removeIf(it -> now - it >= REQUEST_SYNC_INTERVAL_MILLIS);
        }
        return claimed[0];
    }

    public void removeObjectsOrTrack(long mediaId, Collection<String> keys) {
        Set<String> failedKeys = mediaFiles.removeObjectsAndGetFailedKeys(keys);
        if (failedKeys.isEmpty()) {
            return;
        }
        logger.error(
            "can not remove s3 objects: {} of media: {}, will retry",
            failedKeys,
            mediaId
        );
        trackStaleObjects(mediaId, failedKeys);
    }

    public void trackStaleObjects(long mediaId, Collection<String> keys) {
        pendingService.markStaleObjects(mediaId, keys, currentLocation());
    }

    public void removeUnreferencedObjectsOrTrack(long mediaId, Collection<String> keys) {
        Set<String> referencedKeys = readReferencedKeys(mediaId);
        List<String> removableKeys = new ArrayList<>();
        for (String key : keys) {
            if (!referencedKeys.contains(key)) {
                removableKeys.add(key);
            }
        }
        removeObjectsOrTrack(mediaId, removableKeys);
    }

    public boolean isKeyReferenced(long mediaId, String key) {
        return readReferencedKeys(mediaId).contains(key);
    }

    private Set<String> readReferencedKeys(long mediaId) {
        S3StorageMediaObject mediaObject = mediaObjectService.getMediaObject(mediaId);
        return mediaObject == null ? Collections.emptySet() : mediaObject.getAllKeys();
    }

    private String currentLocation() {
        try {
            return s3StorageSettingService.getClient().getLocation();
        } catch (RuntimeException e) {
            logger.warn("can not read current s3 location", e);
            S3StorageSettings settings = s3StorageSettingService.getSettings();
            return isBlank(settings.getBucket())
                ? null
                : S3StorageLocations.locationOf(
                    settings.getEndpoint(),
                    settings.getBucket().trim()
                );
        }
    }

    public boolean syncVisibility(long mediaId) {
        return withMediaLock(mediaId, () -> {
            boolean moved = false;
            for (int round = 0; round < MAX_VISIBILITY_SYNC_ROUNDS; ++round) {
                SyncResult result = syncOnce(mediaId);
                if (result == SyncResult.CONSISTENT) {
                    return moved;
                }
                moved |= result == SyncResult.MOVED;
            }
            throw new S3StorageException(
                "s3 objects of media: " + mediaId + " still do not match its access after "
                    + MAX_VISIBILITY_SYNC_ROUNDS + " rounds"
            );
        });
    }

    public boolean syncVisibilityQuietly(long mediaId) {
        try {
            syncVisibility(mediaId);
            return true;
        } catch (RuntimeException e) {
            logger.error(
                "can not move s3 objects of media: {}, kept the current keys and will retry",
                mediaId,
                e
            );
            pendingService.markPending(mediaId);
            return false;
        }
    }

    public boolean deleteMediaObjects(long mediaId) {
        return withMediaLock(mediaId, () -> {
            S3StorageMediaObject current = mediaObjectService.getMediaObject(mediaId);
            if (current == null) {
                return true;
            }
            if (!mediaFiles.removeObjects(current.getAllKeys())) {
                return false;
            }
            mediaObjectService.deleteMediaObject(mediaId);
            return true;
        });
    }

    public boolean deleteMediaObjectsQuietly(long mediaId) {
        boolean deleted;
        try {
            deleted = deleteMediaObjects(mediaId);
        } catch (RuntimeException e) {
            logger.warn("can not delete s3 objects of media: {}", mediaId, e);
            deleted = false;
        }
        if (!deleted) {
            logger.error(
                "can not remove s3 objects of deleted media: {}, kept its keys and will retry",
                mediaId
            );
            pendingService.markPending(mediaId);
        }
        return deleted;
    }

    private SyncResult syncOnce(long mediaId) {
        S3StorageMediaObject current = mediaObjectService.getMediaObject(mediaId);
        if (current == null) {
            return SyncResult.CONSISTENT;
        }
        MediaModel media = mediaService.getMediaById(mediaId);
        if (media == null) {
            return SyncResult.CONSISTENT;
        }
        S3StorageClient client = s3StorageSettingService.getClient();
        boolean publicMedia = mediaAccess.isAnonymouslyReadable(media);
        Map<String, String> moves = current.getVisibilityMoves(
            client.getPrefix(),
            publicMedia,
            getMediaFolder(media.getTypeText()),
            versionSupplier
        );
        if (moves.isEmpty()) {
            return SyncResult.CONSISTENT;
        }
        S3StorageMediaObject moved = current.renameKeys(moves);
        if (!copyAndSave(client, mediaId, current, moved, moves, publicMedia)) {
            return SyncResult.CHANGED;
        }
        removeObjectsOrTrack(mediaId, moves.keySet());
        logger.info(
            "moved s3 objects of media: {} to {}: {}",
            mediaId,
            publicMedia ? "public" : "private",
            moves.values()
        );
        return SyncResult.MOVED;
    }

    private boolean copyAndSave(
        S3StorageClient client,
        long mediaId,
        S3StorageMediaObject current,
        S3StorageMediaObject moved,
        Map<String, String> moves,
        boolean publicMedia
    ) {
        String cacheControl = objectCacheControl(publicMedia);
        List<String> copiedKeys = new ArrayList<>();
        try {
            for (Map.Entry<String, String> move : moves.entrySet()) {
                copiedKeys.add(move.getValue());
                client.copyObject(move.getKey(), move.getValue(), null, cacheControl);
            }
            if (isChangedConcurrently(mediaId, current)) {
                removeObjectsOrTrack(mediaId, copiedKeys);
                return false;
            }
            mediaObjectService.saveMediaObject(mediaId, moved);
        } catch (RuntimeException e) {
            return handleCopyAndSaveFailure(mediaId, current, moved, copiedKeys, e);
        }
        if (isChangedConcurrently(mediaId, moved)) {
            removeObjectsOrTrack(mediaId, copiedKeys);
            return false;
        }
        return true;
    }

    private boolean handleCopyAndSaveFailure(
        long mediaId,
        S3StorageMediaObject current,
        S3StorageMediaObject moved,
        List<String> copiedKeys,
        RuntimeException error
    ) {
        S3StorageMediaObject stored;
        try {
            stored = mediaObjectService.getMediaObject(mediaId);
        } catch (RuntimeException e) {
            logger.error("can not read s3 objects of media: {} after a failed save", mediaId, e);
            error.addSuppressed(e);
            throw error;
        }
        if (Objects.equals(stored, moved)) {
            logger.warn("s3 objects of media: {} were saved despite an error", mediaId, error);
            return true;
        }
        Set<String> referencedKeys = stored == null
            ? Collections.emptySet()
            : stored.getAllKeys();
        List<String> removableKeys = new ArrayList<>();
        for (String key : copiedKeys) {
            if (!referencedKeys.contains(key)) {
                removableKeys.add(key);
            }
        }
        removeObjectsOrTrack(mediaId, removableKeys);
        if (!Objects.equals(stored, current)) {
            logger.info("s3 objects of media: {} changed concurrently", mediaId);
            return false;
        }
        throw error;
    }

    private boolean isChangedConcurrently(long mediaId, S3StorageMediaObject expected) {
        return !Objects.equals(mediaObjectService.getMediaObject(mediaId), expected);
    }

    @Override
    public void destroy() {
        requestSyncExecutor.shutdownNow();
    }

    private MediaLock acquireLock(long mediaId) {
        return locks.compute(mediaId, (id, lock) -> {
            MediaLock answer = lock == null ? new MediaLock() : lock;
            ++answer.references;
            return answer;
        });
    }

    private void releaseLock(long mediaId) {
        locks.computeIfPresent(mediaId, (id, lock) -> --lock.references == 0 ? null : lock);
    }

    private static ExecutorService newRequestSyncExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            REQUEST_SYNC_THREADS,
            REQUEST_SYNC_THREADS,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(REQUEST_SYNC_QUEUE_SIZE),
            runnable -> {
                Thread thread = new Thread(runnable, REQUEST_SYNC_THREAD_NAME);
                thread.setDaemon(true);
                return thread;
            }
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private static final class MediaLock {
        private final ReentrantLock lock = new ReentrantLock();
        private int references;
    }

    private enum SyncResult {
        CONSISTENT,
        MOVED,
        CHANGED
    }
}
