package com.tuntran.ezyplatform.s3storage.admin.service;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationProgress;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationState;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyfox.bean.annotation.EzyAutoBind;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyfox.util.EzyDestroyable;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import org.youngmonkeys.ezyplatform.admin.converter.AdminEntityToModelConverter;
import org.youngmonkeys.ezyplatform.admin.repo.AdminPaginationMediaRepository;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;
import org.youngmonkeys.ezyplatform.entity.Media;
import org.youngmonkeys.ezyplatform.pagination.DefaultMediaFilter;
import org.youngmonkeys.ezyplatform.pagination.IdAscMediaPaginationParameter;
import org.youngmonkeys.ezyplatform.pagination.MediaFilter;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.SETTING_NAME_MIGRATION_PROGRESS;
import static java.util.Collections.singletonMap;

@EzySingleton
public class AdminS3StorageMigrationService extends EzyLoggable implements EzyDestroyable {

    public static final int PAGE_SIZE = 100;
    public static final long SAVE_PROGRESS_PERIOD_MILLIS = 1000L;
    public static final String THREAD_NAME = "s3-storage-migration";

    private final AdminS3StorageSettingService s3StorageSettingService;
    private final AdminS3StorageMediaMigrator mediaMigrator;
    private final AdminSettingService settingService;
    private final AdminPaginationMediaRepository paginationMediaRepository;
    private final AdminEntityToModelConverter entityToModelConverter;
    private final Executor executor;
    private final LongSupplier clock;
    private final Object stateLock = new Object();
    private volatile S3StorageMigrationProgress currentProgress;
    private volatile boolean running;
    private volatile boolean stopRequested;

    @EzyAutoBind
    public AdminS3StorageMigrationService(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaMigrator mediaMigrator,
        AdminSettingService settingService,
        AdminPaginationMediaRepository paginationMediaRepository,
        AdminEntityToModelConverter entityToModelConverter
    ) {
        this(
            s3StorageSettingService,
            mediaMigrator,
            settingService,
            paginationMediaRepository,
            entityToModelConverter,
            newSingleThreadExecutor(),
            System::currentTimeMillis
        );
    }

    public AdminS3StorageMigrationService(
        AdminS3StorageSettingService s3StorageSettingService,
        AdminS3StorageMediaMigrator mediaMigrator,
        AdminSettingService settingService,
        AdminPaginationMediaRepository paginationMediaRepository,
        AdminEntityToModelConverter entityToModelConverter,
        Executor executor,
        LongSupplier clock
    ) {
        this.s3StorageSettingService = s3StorageSettingService;
        this.mediaMigrator = mediaMigrator;
        this.settingService = settingService;
        this.paginationMediaRepository = paginationMediaRepository;
        this.entityToModelConverter = entityToModelConverter;
        this.executor = executor;
        this.clock = clock;
    }

    public S3StorageMigrationProgress start() {
        synchronized (stateLock) {
            if (running) {
                throw new HttpBadRequestException(singletonMap("migration", "running"));
            }
            validateStorage();
            S3StorageMigrationProgress progress = S3StorageMigrationProgress.start(
                paginationMediaRepository.countElements(newMediaFilter()),
                clock.getAsLong()
            );
            saveProgress(progress);
            currentProgress = progress.copy();
            running = true;
            stopRequested = false;
            try {
                executor.execute(() -> run(progress));
            } catch (RejectedExecutionException e) {
                running = false;
                progress.finish(
                    S3StorageMigrationState.FAILED,
                    clock.getAsLong(),
                    "can not start migration thread"
                );
                publishProgress(progress);
                throw e;
            }
            return currentProgress.copy();
        }
    }

    public S3StorageMigrationProgress stop() {
        synchronized (stateLock) {
            if (!running) {
                throw new HttpBadRequestException(singletonMap("migration", "notRunning"));
            }
            stopRequested = true;
            return currentProgress.copy();
        }
    }

    public S3StorageMigrationProgress getProgress() {
        S3StorageMigrationProgress progress = currentProgress;
        if (progress != null) {
            return progress.copy();
        }
        synchronized (stateLock) {
            if (currentProgress == null) {
                S3StorageMigrationProgress saved = settingService.getObjectValue(
                    SETTING_NAME_MIGRATION_PROGRESS,
                    S3StorageMigrationProgress.class
                );
                currentProgress = saved == null
                    ? new S3StorageMigrationProgress()
                    : saved.toInterrupted();
            }
            return currentProgress.copy();
        }
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void destroy() {
        stopRequested = true;
        if (executor instanceof ExecutorService) {
            ((ExecutorService) executor).shutdown();
        }
    }

    private void validateStorage() {
        S3StorageSettings settings = s3StorageSettingService.getSettings();
        if (!settings.hasConnectionInfo()) {
            throw new HttpBadRequestException(singletonMap("settings", "incomplete"));
        }
        try {
            s3StorageSettingService.getClient().testConnection();
        } catch (RuntimeException e) {
            logger.warn("s3 storage connection failed, migration is not started", e);
            throw new HttpBadRequestException(singletonMap("connection", "failed"));
        }
    }

    private void run(S3StorageMigrationProgress progress) {
        S3StorageMigrationState finalState = S3StorageMigrationState.COMPLETED;
        String finalMessage = null;
        try {
            long lastSavedAt = clock.getAsLong();
            Long lastMediaId = null;
            while (!stopRequested) {
                List<Media> page = paginationMediaRepository.findNextElements(
                    newMediaFilter(),
                    new IdAscMediaPaginationParameter(lastMediaId),
                    PAGE_SIZE
                );
                for (Media media : page) {
                    if (stopRequested) {
                        break;
                    }
                    migrateMedia(progress, media);
                    lastMediaId = media.getId();
                    long now = clock.getAsLong();
                    if (now - lastSavedAt >= SAVE_PROGRESS_PERIOD_MILLIS) {
                        publishProgress(progress);
                        lastSavedAt = now;
                    } else {
                        currentProgress = progress.copy();
                    }
                }
                if (page.size() < PAGE_SIZE) {
                    break;
                }
            }
            if (stopRequested) {
                finalState = S3StorageMigrationState.STOPPED;
            }
        } catch (Throwable e) {
            logger.error("s3 storage migration failed", e);
            finalState = S3StorageMigrationState.FAILED;
            finalMessage = "migration failed: " + describe(e);
        } finally {
            progress.finish(finalState, clock.getAsLong(), finalMessage);
            synchronized (stateLock) {
                publishProgress(progress);
                running = false;
                stopRequested = false;
            }
            logger.info(
                "s3 storage migration {}: processed={}, migrated={}, skipped={}, missing={}, "
                    + "failed={}",
                progress.getState(),
                progress.getProcessed(),
                progress.getMigrated(),
                progress.getSkipped(),
                progress.getMissing(),
                progress.getFailed()
            );
        }
    }

    private void migrateMedia(S3StorageMigrationProgress progress, Media media) {
        long mediaId = media.getId();
        try {
            S3StorageMigrationResult result = mediaMigrator.migrate(
                entityToModelConverter.toModel(media)
            );
            progress.addResult(mediaId, result);
        } catch (Exception e) {
            logger.warn("can not migrate media: {} to s3", mediaId, e);
            progress.addFailure(mediaId, describe(e));
        }
    }

    private void publishProgress(S3StorageMigrationProgress progress) {
        currentProgress = progress.copy();
        try {
            saveProgress(progress);
        } catch (RuntimeException e) {
            logger.warn("can not save s3 storage migration progress", e);
        }
    }

    private void saveProgress(S3StorageMigrationProgress progress) {
        settingService.setObjectValue(SETTING_NAME_MIGRATION_PROGRESS, progress.copy());
    }

    private static MediaFilter newMediaFilter() {
        return DefaultMediaFilter.builder().build();
    }

    private static String describe(Throwable e) {
        String message = e.getMessage();
        return message == null
            ? e.getClass().getSimpleName()
            : e.getClass().getSimpleName() + ": " + message;
    }

    private static ExecutorService newSingleThreadExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
    }
}
