package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import com.tuntran.ezyplatform.s3storage.model.S3StoragePendingItem;
import com.tuntran.ezyplatform.s3storage.util.S3StorageLocations;
import com.tvd12.ezyfox.bean.annotation.EzyAutoBind;
import com.tvd12.ezyfox.bean.annotation.EzyPostInit;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyDestroyable;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@EzySingleton
public class AdminS3StoragePendingRetryService extends EzyLoggable implements EzyDestroyable {

    public static final int BATCH_SIZE = 100;
    public static final int PAGE_SIZE = 100;
    public static final int SCAN_LIMIT = 1000;
    public static final long RETRY_PERIOD_SECONDS = 60L;
    public static final String THREAD_NAME = "s3-storage-retry";

    private final AdminS3StorageSettingService s3StorageSettingService;
    private final AdminS3StorageMediaPendingService pendingService;
    private final AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private final AdminMediaService mediaService;
    private final S3StorageMediaFiles mediaFiles;
    private final ScheduledExecutorService scheduler;
    private final Map<S3StoragePendingItem.Kind, Integer> cursors =
        new EnumMap<>(S3StoragePendingItem.Kind.class);

    @EzyAutoBind
    public AdminS3StoragePendingRetryService(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaPendingService pendingService,
        AdminS3StorageMediaVisibilityService mediaVisibilityService,
        AdminMediaService mediaService
    ) {
        this(
            s3StorageSettingService,
            pendingService,
            mediaVisibilityService,
            mediaService,
            newScheduler()
        );
    }

    public AdminS3StoragePendingRetryService(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaPendingService pendingService,
        AdminS3StorageMediaVisibilityService mediaVisibilityService,
        AdminMediaService mediaService,
        ScheduledExecutorService scheduler
    ) {
        this.s3StorageSettingService = s3StorageSettingService;
        this.pendingService = pendingService;
        this.mediaVisibilityService = mediaVisibilityService;
        this.mediaService = mediaService;
        this.mediaFiles = new S3StorageMediaFiles(s3StorageSettingService::getClient);
        this.scheduler = scheduler;
    }

    @EzyPostInit
    public void start() {
        scheduler.scheduleWithFixedDelay(
            this::retryPendingQuietly,
            RETRY_PERIOD_SECONDS,
            RETRY_PERIOD_SECONDS,
            TimeUnit.SECONDS
        );
        logger.info("s3 storage retries pending media work every {}s", RETRY_PERIOD_SECONDS);
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
    }

    public synchronized int retryPending() {
        if (!s3StorageSettingService.getSettings().hasConnectionInfo()) {
            return 0;
        }
        long now = pendingService.now();
        int done = 0;
        for (S3StoragePendingItem.Kind kind : S3StoragePendingItem.Kind.values()) {
            done += retryDueItems(kind, now);
        }
        return done;
    }

    public int getCursor(S3StoragePendingItem.Kind kind) {
        return cursors.getOrDefault(kind, 0);
    }

    private int retryDueItems(S3StoragePendingItem.Kind kind, long now) {
        int offset = getCursor(kind);
        int scanned = 0;
        int processed = 0;
        int done = 0;
        while (processed < BATCH_SIZE && scanned < SCAN_LIMIT) {
            List<S3StoragePendingItem> items = pendingService.getItems(kind, offset, PAGE_SIZE);
            int index = 0;
            int removed = 0;
            for (; index < items.size() && processed < BATCH_SIZE; ++index) {
                S3StoragePendingItem item = items.get(index);
                if (item.getNextAttemptAt() > now || isOfAnotherBucket(item)) {
                    continue;
                }
                ++processed;
                if (retry(item)) {
                    ++done;
                    ++removed;
                }
            }
            scanned += index;
            offset += index - removed;
            if (index < items.size()) {
                break;
            }
            if (items.size() < PAGE_SIZE) {
                offset = 0;
                break;
            }
        }
        cursors.put(kind, offset);
        if (processed > 0) {
            logger.info("retried {} pending s3 {} items, {} done", processed, kind, done);
        }
        return done;
    }

    private void retryPendingQuietly() {
        try {
            retryPending();
        } catch (Throwable e) {
            logger.error("can not retry pending s3 work", e);
        }
    }

    private boolean retry(S3StoragePendingItem item) {
        String error;
        try {
            if (item.getKind() == S3StoragePendingItem.Kind.MEDIA
                ? retryMedia(item)
                : retryStaleObject(item)
            ) {
                return true;
            }
            error = "objects are still not removed";
        } catch (RuntimeException e) {
            error = e.toString();
        }
        try {
            long delay = pendingService.recordFailure(item);
            logger.error(
                "retry {} of s3 {} work of media: {} failed, next retry in {}s: {}",
                item.getAttempts() + 1,
                item.getKind(),
                item.getMediaId(),
                delay / 1000,
                error
            );
        } catch (RuntimeException e) {
            logger.error("can not record s3 retry failure of media: {}", item.getMediaId(), e);
        }
        return false;
    }

    private boolean retryMedia(S3StoragePendingItem item) {
        long mediaId = item.getMediaId();
        return mediaVisibilityService.withMediaLock(mediaId, () -> {
            if (!processMedia(mediaId)) {
                return Boolean.FALSE;
            }
            pendingService.remove(item);
            if (!processMedia(mediaId)) {
                pendingService.markPending(mediaId);
                return Boolean.FALSE;
            }
            return Boolean.TRUE;
        });
    }

    private boolean processMedia(long mediaId) {
        if (mediaService.getMediaById(mediaId) == null) {
            return mediaVisibilityService.deleteMediaObjects(mediaId);
        }
        mediaVisibilityService.syncVisibility(mediaId);
        return true;
    }

    private boolean isOfAnotherBucket(S3StoragePendingItem item) {
        if (item.getKind() != S3StoragePendingItem.Kind.STALE_OBJECT) {
            return false;
        }
        String location = item.getLocation();
        return !isBlank(location)
            && !S3StorageLocations.normalizeLocation(location).equals(
                s3StorageSettingService.getClient().getLocation()
            );
    }

    private boolean retryStaleObject(S3StoragePendingItem item) {
        String objectKey = item.getObjectKey();
        if (!isBlank(objectKey)) {
            if (!mediaVisibilityService.isKeyReferenced(item.getMediaId(), objectKey)
                && !mediaFiles.removeObjects(Collections.singleton(objectKey))
            ) {
                return false;
            }
        }
        pendingService.remove(item);
        return true;
    }

    private static ScheduledExecutorService newScheduler() {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
    }
}
