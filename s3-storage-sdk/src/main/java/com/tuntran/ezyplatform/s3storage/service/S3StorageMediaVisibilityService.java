package com.tuntran.ezyplatform.s3storage.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_VISIBILITY_SYNC_ROUNDS;
import static com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls.objectCacheControl;
import static org.youngmonkeys.ezyplatform.util.MediaTypes.getMediaFolder;

public class S3StorageMediaVisibilityService extends EzyLoggable {

    public static final int LOCK_COUNT = 64;

    private final S3StorageSettingService s3StorageSettingService;
    private final S3StorageMediaObjectService mediaObjectService;
    private final MediaService mediaService;
    private final S3StorageMediaAccess mediaAccess;
    private final S3StorageMediaPendingService pendingService;
    private final S3StorageMediaFiles mediaFiles;
    private final Supplier<String> versionSupplier;
    private final Object[] locks;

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
        this.s3StorageSettingService = s3StorageSettingService;
        this.mediaObjectService = mediaObjectService;
        this.mediaService = mediaService;
        this.mediaAccess = mediaAccess;
        this.pendingService = pendingService;
        this.mediaFiles = new S3StorageMediaFiles(s3StorageSettingService::getClient);
        this.versionSupplier = versionSupplier;
        this.locks = new Object[LOCK_COUNT];
        for (int i = 0; i < LOCK_COUNT; ++i) {
            locks[i] = new Object();
        }
    }

    public <T> T withMediaLock(long mediaId, Supplier<T> action) {
        synchronized (lockOf(mediaId)) {
            return action.get();
        }
    }

    public boolean syncVisibility(long mediaId) {
        synchronized (lockOf(mediaId)) {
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
        }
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
        synchronized (lockOf(mediaId)) {
            S3StorageMediaObject current = mediaObjectService.getMediaObject(mediaId);
            if (current == null) {
                return true;
            }
            if (!mediaFiles.removeObjects(current.getAllKeys())) {
                return false;
            }
            mediaObjectService.deleteMediaObject(mediaId);
            return true;
        }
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
        if (!mediaFiles.removeObjects(moves.keySet())) {
            logger.error(
                "moved s3 objects of media: {} but can not remove the old objects: {}",
                mediaId,
                moves.keySet()
            );
        }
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
                client.copyObject(move.getKey(), move.getValue(), null, cacheControl);
                copiedKeys.add(move.getValue());
            }
            if (isChangedConcurrently(mediaId, current)) {
                mediaFiles.removeObjectsQuietly(copiedKeys);
                return false;
            }
            mediaObjectService.saveMediaObject(mediaId, moved);
        } catch (RuntimeException e) {
            mediaFiles.removeObjectsQuietly(copiedKeys);
            if (isChangedConcurrently(mediaId, current)) {
                logger.info("s3 objects of media: {} changed concurrently", mediaId);
                return false;
            }
            throw e;
        }
        if (isChangedConcurrently(mediaId, moved)) {
            mediaFiles.removeObjectsQuietly(copiedKeys);
            return false;
        }
        return true;
    }

    private boolean isChangedConcurrently(long mediaId, S3StorageMediaObject expected) {
        return !Objects.equals(mediaObjectService.getMediaObject(mediaId), expected);
    }

    private Object lockOf(long mediaId) {
        return locks[(int) Math.floorMod(mediaId, (long) LOCK_COUNT)];
    }

    private enum SyncResult {
        CONSISTENT,
        MOVED,
        CHANGED
    }
}
