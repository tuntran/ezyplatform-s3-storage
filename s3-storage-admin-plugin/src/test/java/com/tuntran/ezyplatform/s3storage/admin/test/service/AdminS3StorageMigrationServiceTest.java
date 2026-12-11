package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationProgress;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationState;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaMigrator;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMigrationService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.converter.AdminEntityToModelConverter;
import org.youngmonkeys.ezyplatform.admin.repo.AdminPaginationMediaRepository;
import org.youngmonkeys.ezyplatform.admin.service.AdminSettingService;
import org.youngmonkeys.ezyplatform.entity.Media;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.pagination.IdAscMediaPaginationParameter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class AdminS3StorageMigrationServiceTest {

    private static final String PROGRESS_SETTING = "s3_storage_migration_progress";

    private AdminS3StorageSettingService s3StorageSettingService;
    private S3StorageClient client;
    private AdminS3StorageMediaMigrator mediaMigrator;
    private AdminSettingService settingService;
    private AdminPaginationMediaRepository repository;
    private AdminEntityToModelConverter entityToModelConverter;
    private List<Media> medias;
    private AtomicLong clock;

    @BeforeMethod
    public void setUp() {
        s3StorageSettingService = mock(AdminS3StorageSettingService.class);
        client = mock(S3StorageClient.class);
        when(s3StorageSettingService.getSettings()).thenReturn(newSettings("secret"));
        when(s3StorageSettingService.getClient()).thenReturn(client);
        mediaMigrator = mock(AdminS3StorageMediaMigrator.class);
        settingService = mock(AdminSettingService.class);
        repository = mock(AdminPaginationMediaRepository.class);
        entityToModelConverter = mock(AdminEntityToModelConverter.class);
        when(entityToModelConverter.toModel(any(Media.class))).thenAnswer(
            it -> MediaModel.builder()
                .id(((Media) it.getArguments()[0]).getId())
                .build()
        );
        medias = new ArrayList<>();
        when(repository.countElements(any())).thenAnswer(it -> (long) medias.size());
        when(repository.findNextElements(any(), any(), anyInt())).thenAnswer(it -> {
            IdAscMediaPaginationParameter parameter =
                (IdAscMediaPaginationParameter) it.getArguments()[1];
            int limit = (int) it.getArguments()[2];
            long afterId = parameter.getId() == null ? 0L : parameter.getId();
            List<Media> answer = new ArrayList<>();
            for (Media media : medias) {
                if (media.getId() > afterId && answer.size() < limit) {
                    answer.add(media);
                }
            }
            return answer;
        });
        clock = new AtomicLong(1000L);
    }

    @Test
    public void migrateAllPagesTest() {
        addMedias(AdminS3StorageMigrationService.PAGE_SIZE + 5);
        when(mediaMigrator.migrate(any(MediaModel.class))).thenAnswer(it -> {
            long id = ((MediaModel) it.getArguments()[0]).getId();
            if (id % 10 == 0) {
                return S3StorageMigrationResult.SKIPPED;
            }
            return id % 7 == 0
                ? S3StorageMigrationResult.MISSING
                : S3StorageMigrationResult.MIGRATED;
        });
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        instance.start();

        S3StorageMigrationProgress progress = instance.getProgress();
        assertEquals(progress.getState(), S3StorageMigrationState.COMPLETED);
        assertFalse(instance.isRunning());
        assertEquals(progress.getTotal(), 105L);
        assertEquals(progress.getProcessed(), 105L);
        assertEquals(progress.getSkipped(), 10L);
        assertEquals(progress.getMissing(), 14L);
        assertEquals(progress.getMigrated(), 81L);
        assertEquals(progress.getFailed(), 0L);
        assertEquals(progress.getLastMediaId(), 105L);
        assertTrue(progress.getFinishedAt() >= progress.getStartedAt());
        S3StorageMigrationProgress saved = lastSavedProgress();
        assertEquals(saved.getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(saved.getProcessed(), 105L);
        verify(client).testConnection();
    }

    @Test
    public void emptyLibraryCompletesTest() {
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.start();

        assertEquals(progress.getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(progress.getProcessed(), 0L);
        verify(mediaMigrator, never()).migrate(any());
    }

    @Test
    public void itemFailureContinuesTest() {
        addMedias(3);
        when(mediaMigrator.migrate(any(MediaModel.class))).thenAnswer(it -> {
            long id = ((MediaModel) it.getArguments()[0]).getId();
            if (id == 2L) {
                throw new S3StorageException("can not put object: k");
            }
            return S3StorageMigrationResult.MIGRATED;
        });
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.start();

        assertEquals(progress.getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(progress.getMigrated(), 2L);
        assertEquals(progress.getFailed(), 1L);
        assertEquals(progress.getProcessed(), 3L);
        assertEquals(
            progress.getRecentErrors().get(0),
            "media 2: S3StorageException: can not put object: k"
        );
    }

    @Test
    public void fatalErrorFailsTest() {
        addMedias(2);
        when(mediaMigrator.migrate(any(MediaModel.class)))
            .thenReturn(S3StorageMigrationResult.MIGRATED);
        doThrow(new IllegalStateException("db down"))
            .when(repository).findNextElements(any(), any(), anyInt());
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.start();

        assertEquals(progress.getState(), S3StorageMigrationState.FAILED);
        assertEquals(
            progress.getRecentErrors().get(0),
            "migration failed: IllegalStateException: db down"
        );
        assertFalse(instance.isRunning());
        assertEquals(lastSavedProgress().getState(), S3StorageMigrationState.FAILED);
    }

    @Test
    public void incompleteSettingsAreRejectedTest() {
        when(s3StorageSettingService.getSettings()).thenReturn(newSettings(null));
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        assertBadRequest(instance::start, "settings", "incomplete");

        verify(client, never()).testConnection();
        verify(settingService, never()).setObjectValue(eq(PROGRESS_SETTING), any());
        assertFalse(instance.isRunning());
    }

    @Test
    public void connectionFailureIsRejectedTest() {
        doThrow(new S3StorageException("bucket not found: b")).when(client).testConnection();
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        assertBadRequest(instance::start, "connection", "failed");

        verify(settingService, never()).setObjectValue(eq(PROGRESS_SETTING), any());
        assertFalse(instance.isRunning());
    }

    @Test
    public void secondStartIsRejectedWhileRunningTest() {
        addMedias(1);
        when(mediaMigrator.migrate(any(MediaModel.class)))
            .thenReturn(S3StorageMigrationResult.MIGRATED);
        List<Runnable> tasks = new ArrayList<>();
        AdminS3StorageMigrationService instance = newInstance(tasks::add);

        S3StorageMigrationProgress started = instance.start();

        assertEquals(started.getState(), S3StorageMigrationState.RUNNING);
        assertTrue(instance.isRunning());
        assertEquals(instance.getProgress().getState(), S3StorageMigrationState.RUNNING);
        assertBadRequest(instance::start, "migration", "running");

        tasks.get(0).run();

        assertFalse(instance.isRunning());
        assertEquals(instance.getProgress().getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(instance.start().getState(), S3StorageMigrationState.RUNNING);
        assertEquals(tasks.size(), 2);
    }

    @Test
    public void stopRequestTest() {
        addMedias(5);
        List<Runnable> tasks = new ArrayList<>();
        AdminS3StorageMigrationService instance = newInstance(tasks::add);
        when(mediaMigrator.migrate(any(MediaModel.class))).thenAnswer(it -> {
            if (((MediaModel) it.getArguments()[0]).getId() == 2L) {
                instance.stop();
            }
            return S3StorageMigrationResult.MIGRATED;
        });
        instance.start();

        tasks.get(0).run();

        S3StorageMigrationProgress progress = instance.getProgress();
        assertEquals(progress.getState(), S3StorageMigrationState.STOPPED);
        assertFalse(progress.isInterrupted());
        assertEquals(progress.getProcessed(), 2L);
        assertEquals(progress.getLastMediaId(), 2L);
        assertFalse(instance.isRunning());
    }

    @Test
    public void stopWhenNotRunningIsRejectedTest() {
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);
        assertBadRequest(instance::stop, "migration", "notRunning");
    }

    @Test
    public void rejectedExecutionFailsTest() {
        AdminS3StorageMigrationService instance = newInstance(task -> {
            throw new RejectedExecutionException("shutdown");
        });

        try {
            instance.start();
            fail("must throw");
        } catch (RejectedExecutionException e) {
            assertEquals(e.getMessage(), "shutdown");
        }

        assertFalse(instance.isRunning());
        assertEquals(instance.getProgress().getState(), S3StorageMigrationState.FAILED);
    }

    @Test
    public void noSavedProgressIsNotStartedTest() {
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.getProgress();

        assertEquals(progress.getState(), S3StorageMigrationState.NOT_STARTED);
        assertFalse(progress.isInterrupted());
    }

    @Test
    public void savedRunningProgressIsInterruptedAfterRestartTest() {
        S3StorageMigrationProgress saved = S3StorageMigrationProgress.start(10L, 5L);
        saved.addResult(4L, S3StorageMigrationResult.MIGRATED);
        when(settingService.getObjectValue(PROGRESS_SETTING, S3StorageMigrationProgress.class))
            .thenReturn(saved);
        addMedias(6);
        when(mediaMigrator.migrate(any(MediaModel.class)))
            .thenReturn(S3StorageMigrationResult.SKIPPED);
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.getProgress();

        assertEquals(progress.getState(), S3StorageMigrationState.STOPPED);
        assertTrue(progress.isInterrupted());
        assertEquals(progress.getMigrated(), 1L);
        assertEquals(progress.getLastMediaId(), 4L);
        assertFalse(instance.isRunning());

        S3StorageMigrationProgress restarted = instance.start();

        assertEquals(restarted.getState(), S3StorageMigrationState.COMPLETED);
        assertFalse(restarted.isInterrupted());
        assertEquals(restarted.getSkipped(), 6L);
    }

    @Test
    public void savedCompletedProgressIsKeptTest() {
        S3StorageMigrationProgress saved = S3StorageMigrationProgress.start(0L, 5L);
        saved.finish(S3StorageMigrationState.COMPLETED, 6L, null);
        when(settingService.getObjectValue(PROGRESS_SETTING, S3StorageMigrationProgress.class))
            .thenReturn(saved);
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        S3StorageMigrationProgress progress = instance.getProgress();

        assertEquals(progress.getState(), S3StorageMigrationState.COMPLETED);
        assertFalse(progress.isInterrupted());
    }

    @Test
    public void progressSaveFailureDoesNotStopRunTest() {
        addMedias(2);
        when(mediaMigrator.migrate(any(MediaModel.class)))
            .thenReturn(S3StorageMigrationResult.MIGRATED);
        List<Runnable> tasks = new ArrayList<>();
        AdminS3StorageMigrationService instance = newInstance(tasks::add);
        instance.start();
        doThrow(new IllegalStateException("db down"))
            .when(settingService).setObjectValue(eq(PROGRESS_SETTING), any());

        tasks.get(0).run();

        assertEquals(instance.getProgress().getState(), S3StorageMigrationState.COMPLETED);
        assertEquals(instance.getProgress().getMigrated(), 2L);
    }

    @Test
    public void progressIsSavedPeriodicallyTest() {
        addMedias(3);
        when(mediaMigrator.migrate(any(MediaModel.class))).thenAnswer(it -> {
            clock.addAndGet(AdminS3StorageMigrationService.SAVE_PROGRESS_PERIOD_MILLIS);
            return S3StorageMigrationResult.MIGRATED;
        });
        AdminS3StorageMigrationService instance = newInstance(Runnable::run);

        instance.start();

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(settingService, atLeastOnce()).setObjectValue(eq(PROGRESS_SETTING), captor.capture());
        List<Long> processedValues = new ArrayList<>();
        for (Object value : captor.getAllValues()) {
            processedValues.add(((S3StorageMigrationProgress) value).getProcessed());
        }
        assertTrue(processedValues.contains(1L), processedValues.toString());
        assertTrue(processedValues.contains(2L), processedValues.toString());
        verify(mediaMigrator, times(3)).migrate(any(MediaModel.class));
        verify(entityToModelConverter, times(3)).toModel(any(Media.class));
    }

    private AdminS3StorageMigrationService newInstance(Executor executor) {
        return new AdminS3StorageMigrationService(
            s3StorageSettingService,
            mediaMigrator,
            settingService,
            repository,
            entityToModelConverter,
            executor,
            clock::get
        );
    }

    private void addMedias(int count) {
        for (int i = 1; i <= count; ++i) {
            Media media = new Media();
            media.setId(i);
            medias.add(media);
        }
    }

    private S3StorageMigrationProgress lastSavedProgress() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(settingService, atLeastOnce()).setObjectValue(eq(PROGRESS_SETTING), captor.capture());
        List<Object> values = captor.getAllValues();
        return (S3StorageMigrationProgress) values.get(values.size() - 1);
    }

    private static S3StorageSettings newSettings(String secretKey) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setBucket("b");
        settings.setAccessKey("a");
        settings.setSecretKey(secretKey);
        return settings;
    }

    @SuppressWarnings("unchecked")
    private static void assertBadRequest(Runnable action, String field, String code) {
        try {
            action.run();
            fail("must throw HttpBadRequestException");
        } catch (HttpBadRequestException e) {
            Map<String, Object> data = (Map<String, Object>) e.getData();
            assertEquals(data.get(field), code);
        }
    }
}
