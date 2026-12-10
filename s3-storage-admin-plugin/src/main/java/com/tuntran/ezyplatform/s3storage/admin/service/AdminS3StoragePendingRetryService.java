package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tvd12.ezyfox.bean.annotation.EzyAutoBind;
import com.tvd12.ezyfox.bean.annotation.EzyPostInit;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyLoggable;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@EzySingleton
public class AdminS3StoragePendingRetryService extends EzyLoggable {

    public static final int BATCH_SIZE = 100;
    public static final long RETRY_PERIOD_SECONDS = 60L;
    public static final String THREAD_NAME = "s3-storage-retry";

    private final AdminS3StorageSettingService s3StorageSettingService;
    private final AdminS3StorageMediaPendingService pendingService;
    private final AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private final AdminMediaService mediaService;
    private final ScheduledExecutorService scheduler;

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

    public int retryPending() {
        if (!s3StorageSettingService.getSettings().hasConnectionInfo()) {
            return 0;
        }
        List<Long> mediaIds = pendingService.getPendingMediaIds(BATCH_SIZE);
        int done = 0;
        for (long mediaId : mediaIds) {
            if (retry(mediaId)) {
                ++done;
            }
        }
        if (!mediaIds.isEmpty()) {
            logger.info(
                "retried pending s3 work of {} media, {} done",
                mediaIds.size(),
                done
            );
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

    private boolean retry(long mediaId) {
        long startedAt = pendingService.now();
        try {
            boolean done = mediaVisibilityService.withMediaLock(mediaId, () -> {
                if (mediaService.getMediaById(mediaId) == null) {
                    return mediaVisibilityService.deleteMediaObjects(mediaId);
                }
                mediaVisibilityService.syncVisibility(mediaId);
                return Boolean.TRUE;
            });
            if (done) {
                pendingService.removePendingMarkedBefore(mediaId, startedAt);
            } else {
                logger.error("s3 objects of media: {} are still not removed", mediaId);
            }
            return done;
        } catch (RuntimeException e) {
            logger.error("retry of s3 work of media: {} failed: {}", mediaId, e.toString());
            return false;
        }
    }

    private static ScheduledExecutorService newScheduler() {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
    }
}
