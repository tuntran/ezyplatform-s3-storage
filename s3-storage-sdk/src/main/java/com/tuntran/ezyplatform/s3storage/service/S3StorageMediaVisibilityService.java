package com.tuntran.ezyplatform.s3storage.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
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

import static com.tuntran.ezyplatform.s3storage.util.S3StorageCacheControls.objectCacheControl;

public class S3StorageMediaVisibilityService extends EzyLoggable {

    public static final int LOCK_COUNT = 64;

    private final S3StorageSettingService s3StorageSettingService;
    private final S3StorageMediaObjectService mediaObjectService;
    private final MediaService mediaService;
    private final S3StorageMediaFiles mediaFiles;
    private final Supplier<String> versionSupplier;
    private final Object[] locks;

    public S3StorageMediaVisibilityService(
        S3StorageSettingService s3StorageSettingService,
        S3StorageMediaObjectService mediaObjectService,
        MediaService mediaService
    ) {
        this(
            s3StorageSettingService,
            mediaObjectService,
            mediaService,
            S3StorageObjectKeys::newVersion
        );
    }

    public S3StorageMediaVisibilityService(
        S3StorageSettingService s3StorageSettingService,
        S3StorageMediaObjectService mediaObjectService,
        MediaService mediaService,
        Supplier<String> versionSupplier
    ) {
        this.s3StorageSettingService = s3StorageSettingService;
        this.mediaObjectService = mediaObjectService;
        this.mediaService = mediaService;
        this.mediaFiles = new S3StorageMediaFiles(s3StorageSettingService::getClient);
        this.versionSupplier = versionSupplier;
        this.locks = new Object[LOCK_COUNT];
        for (int i = 0; i < LOCK_COUNT; ++i) {
            locks[i] = new Object();
        }
    }

    public boolean syncVisibility(long mediaId) {
        synchronized (locks[(int) Math.floorMod(mediaId, (long) LOCK_COUNT)]) {
            S3StorageMediaObject current = mediaObjectService.getMediaObject(mediaId);
            if (current == null) {
                return false;
            }
            MediaModel media = mediaService.getMediaById(mediaId);
            if (media == null) {
                return false;
            }
            S3StorageClient client = s3StorageSettingService.getClient();
            boolean publicMedia = media.isPublicMedia();
            Map<String, String> moves = current.getVisibilityMoves(
                client.getPrefix(),
                publicMedia,
                versionSupplier
            );
            if (moves.isEmpty()) {
                return false;
            }
            S3StorageMediaObject moved = current.renameKeys(moves);
            if (!copyAndSave(client, mediaId, current, moved, moves, publicMedia)) {
                return false;
            }
            mediaFiles.removeObjectsQuietly(moves.keySet());
            logger.info(
                "moved s3 objects of media: {} to {}: {}",
                mediaId,
                publicMedia ? "public" : "private",
                moves.values()
            );
            return true;
        }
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
}
