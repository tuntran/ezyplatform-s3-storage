package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaMigrator;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import org.mockito.ArgumentCaptor;
import org.mockito.Matchers;
import org.mockito.stubbing.Answer;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.manager.AdminFileSystemManager;
import org.youngmonkeys.ezyplatform.admin.service.AdminDataMetaService;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyCollection;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class AdminS3StorageMediaMigratorTest {

    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE = "private, max-age=0, no-store";

    private File uploadFolder;
    private S3StorageClient client;
    private AdminS3StorageMediaObjectService mediaObjectService;
    private AdminS3StorageMediaVisibilityService mediaVisibilityService;
    private AdminS3StorageMediaAccess mediaAccess;
    private AdminMediaService mediaService;
    private AdminDataMetaService dataMetaService;
    private AdminS3StorageMediaMigrator instance;

    @BeforeMethod
    public void setUp() throws Exception {
        uploadFolder = Files.createTempDirectory("s3-storage-migrator-").toFile();
        client = mock(S3StorageClient.class);
        when(client.getPrefix()).thenReturn("site");
        AdminS3StorageSettingService settingService = mock(AdminS3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        mediaObjectService = mock(AdminS3StorageMediaObjectService.class);
        mediaVisibilityService = newVisibilityService(client);
        mediaAccess = mock(AdminS3StorageMediaAccess.class);
        when(mediaAccess.isAnonymouslyReadable(any(MediaModel.class))).thenAnswer(
            it -> ((MediaModel) it.getArguments()[0]).isPublicMedia()
        );
        mediaService = mock(AdminMediaService.class);
        dataMetaService = mock(AdminDataMetaService.class);
        when(
            dataMetaService.getMetaValuesByDataIdAndMetaKey(
                anyString(),
                anyLong(),
                anyString(),
                anyInt()
            )
        ).thenReturn(Collections.emptyList());
        AdminFileSystemManager fileSystemManager = mock(AdminFileSystemManager.class);
        when(fileSystemManager.getMediaFilePath(anyString(), anyString())).thenAnswer(
            it -> new File(
                new File(uploadFolder, (String) it.getArguments()[0]),
                (String) it.getArguments()[1]
            )
        );
        instance = new AdminS3StorageMediaMigrator(
            settingService,
            mediaObjectService,
            mediaVisibilityService,
            mediaAccess,
            mediaService,
            dataMetaService,
            fileSystemManager
        );
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() throws Exception {
        deleteRecursively(uploadFolder);
    }

    @Test
    public void urlMediaIsSkippedTest() {
        MediaModel media = MediaModel.builder()
            .id(1L)
            .name("a.png")
            .url("https://example.com/a.png")
            .type(MediaType.IMAGE)
            .build();

        assertEquals(instance.migrate(media), S3StorageMigrationResult.SKIPPED);

        verify(client, never()).putObject(any(File.class), anyString(), anyString(), anyString());
    }

    @Test
    public void keyedMediaIsSkippedTest() throws Exception {
        writeFile("images", "a.png", "png");
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject("site/public/images/v/a.png"));

        assertEquals(
            instance.migrate(newMedia(1L, "a.png", true)),
            S3StorageMigrationResult.SKIPPED
        );

        verify(client, never()).putObject(any(File.class), anyString(), anyString(), anyString());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void missingFileTest() {
        assertEquals(
            instance.migrate(newMedia(1L, "a.png", true)),
            S3StorageMigrationResult.MISSING
        );
        verify(client, never()).putObject(any(File.class), anyString(), anyString(), anyString());
    }

    @Test
    public void invalidNameFailsTest() {
        assertThrows(
            S3StorageException.class,
            () -> instance.migrate(newMedia(1L, "../a.png", true))
        );
        verify(client, never()).putObject(any(File.class), anyString(), anyString(), anyString());
    }

    @Test
    public void migratePublicImageWithExtraFilesTest() throws Exception {
        File mediaFile = writeFile("images", "a.jpg", "jpg bytes");
        File originalFile = writeFile("images", "original_a.png", "png bytes");
        File replacedFile = writeFile("images", "replaced_1_a.jpg", "old jpg");
        long mediaFileModified = mediaFile.lastModified();
        when(mediaService.getOriginalSizeFileNameByMediaId(1L)).thenReturn("original_a.png");
        when(
            dataMetaService.getMetaValuesByDataIdAndMetaKey(
                "ezy_medias",
                1L,
                "replaced_file_name",
                AdminS3StorageMediaMigrator.MAX_REPLACED_FILES
            )
        ).thenReturn(Arrays.asList("replaced_1_a.jpg", "replaced_gone_a.jpg", "../x", "a.jpg"));
        MediaModel media = newMedia(1L, "a.jpg", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);

        assertEquals(instance.migrate(media), S3StorageMigrationResult.MIGRATED);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> contentTypes = ArgumentCaptor.forClass(String.class);
        verify(client, times(3)).putObject(
            any(File.class),
            keys.capture(),
            contentTypes.capture(),
            eq(PUBLIC_CACHE)
        );
        List<String> putKeys = keys.getAllValues();
        String version = putKeys.get(0).split("/")[3];
        assertEquals(putKeys.get(0), "site/public/images/" + version + "/a.jpg");
        assertEquals(putKeys.get(1), "site/public/images/" + version + "/original_a.png");
        assertEquals(putKeys.get(2), "site/public/images/" + version + "/replaced_1_a.jpg");
        assertEquals(
            contentTypes.getAllValues(),
            Arrays.asList("image/jpeg", "image/png", "image/jpeg")
        );
        verify(client).putObject(mediaFile, putKeys.get(0), "image/jpeg", PUBLIC_CACHE);
        verify(client).putObject(originalFile, putKeys.get(1), "image/png", PUBLIC_CACHE);
        verify(client).putObject(replacedFile, putKeys.get(2), "image/jpeg", PUBLIC_CACHE);

        ArgumentCaptor<S3StorageMediaObject> saved =
            ArgumentCaptor.forClass(S3StorageMediaObject.class);
        verify(mediaObjectService).saveMediaObject(eq(1L), saved.capture());
        assertEquals(saved.getValue().getKey(), putKeys.get(0));
        Map<String, String> extraKeys = saved.getValue().getExtraKeys();
        assertEquals(extraKeys.size(), 2);
        assertEquals(extraKeys.get("original_a.png"), putKeys.get(1));
        assertEquals(extraKeys.get("replaced_1_a.jpg"), putKeys.get(2));
        verify(mediaVisibilityService).syncVisibilityQuietly(1L);
        assertTrue(mediaFile.isFile());
        assertTrue(originalFile.isFile());
        assertTrue(replacedFile.isFile());
        assertEquals(mediaFile.lastModified(), mediaFileModified);
        assertEquals(read(mediaFile), "jpg bytes");
    }

    @Test
    public void migratePrivateDocumentTest() throws Exception {
        File file = writeFile("files", "doc.pdf", "%PDF");
        MediaModel media = MediaModel.builder()
            .id(2L)
            .name("doc.pdf")
            .type(MediaType.DOCUMENT)
            .mimeType("application/pdf")
            .publicMedia(false)
            .build();
        when(mediaService.getMediaById(2L)).thenReturn(media);

        assertEquals(instance.migrate(media), S3StorageMigrationResult.MIGRATED);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(client).putObject(eq(file), key.capture(), eq("application/pdf"), eq(PRIVATE_CACHE));
        assertTrue(key.getValue().startsWith("site/private/files/"), key.getValue());
        assertTrue(key.getValue().endsWith("/doc.pdf"), key.getValue());
        ArgumentCaptor<S3StorageMediaObject> saved =
            ArgumentCaptor.forClass(S3StorageMediaObject.class);
        verify(mediaObjectService).saveMediaObject(eq(2L), saved.capture());
        assertEquals(saved.getValue().getWidth(), 0);
        assertEquals(saved.getValue().getHeight(), 0);
    }

    @Test
    public void blankMimeTypeUsesExtensionTest() throws Exception {
        File file = writeFile("files", "doc.pdf", "%PDF");
        MediaModel media = MediaModel.builder()
            .id(2L)
            .name("doc.pdf")
            .type(MediaType.FILE)
            .publicMedia(true)
            .build();
        when(mediaService.getMediaById(2L)).thenReturn(media);

        instance.migrate(media);

        verify(client).putObject(eq(file), anyString(), eq("application/pdf"), eq(PUBLIC_CACHE));
    }

    @Test
    public void keyAddedConcurrentlyRemovesUploadedObjectsTest() throws Exception {
        writeFile("images", "a.png", "png");
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(null)
            .thenReturn(new S3StorageMediaObject("site/public/images/other/a.png"));
        MediaModel media = newMedia(1L, "a.png", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);

        assertEquals(instance.migrate(media), S3StorageMigrationResult.SKIPPED);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(client).putObject(any(File.class), key.capture(), anyString(), anyString());
        verify(client).removeObject(key.getValue());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void mediaDeletedConcurrentlyRemovesUploadedObjectsTest() throws Exception {
        writeFile("images", "a.png", "png");

        assertEquals(
            instance.migrate(newMedia(1L, "a.png", true)),
            S3StorageMigrationResult.SKIPPED
        );

        verify(client).removeObject(anyString());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void busyMediaRemovesUploadedObjectsTest() throws Exception {
        writeFile("images", "a.png", "png");
        MediaModel media = newMedia(1L, "a.png", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        doThrow(new S3StorageException("media: 1 is busy"))
            .when(mediaVisibilityService)
            .tryWithMediaLock(eq(1L), eq(10000L), Matchers.<Supplier<Object>>any());

        assertThrows(S3StorageException.class, () -> instance.migrate(media));

        verify(client).removeObject(anyString());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void saveFailureRemovesUploadedObjectsTest() throws Exception {
        writeFile("images", "a.png", "png");
        MediaModel media = newMedia(1L, "a.png", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        doThrow(new IllegalStateException("db down"))
            .when(mediaObjectService).saveMediaObject(anyLong(), any());

        assertThrows(IllegalStateException.class, () -> instance.migrate(media));

        verify(client).removeObject(anyString());
        verify(mediaVisibilityService, never()).syncVisibilityQuietly(anyLong());
    }

    @Test
    public void uploadFailureRemovesStoredObjectsTest() throws Exception {
        writeFile("images", "a.jpg", "jpg");
        writeFile("images", "original_a.png", "png");
        when(mediaService.getOriginalSizeFileNameByMediaId(1L)).thenReturn("original_a.png");
        doThrow(new S3StorageException("put failed"))
            .when(client).putObject(any(File.class), anyString(), eq("image/png"), anyString());

        assertThrows(
            S3StorageException.class,
            () -> instance.migrate(newMedia(1L, "a.jpg", true))
        );

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(client).putObject(any(File.class), key.capture(), eq("image/jpeg"), anyString());
        verify(client).removeObject(key.getValue());
        verify(mediaObjectService, never()).saveMediaObject(anyLong(), any());
    }

    @Test
    public void visibilitySyncFailureStillMigratesTest() throws Exception {
        writeFile("images", "a.png", "png");
        MediaModel media = newMedia(1L, "a.png", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        when(mediaVisibilityService.syncVisibilityQuietly(1L)).thenReturn(false);

        assertEquals(instance.migrate(media), S3StorageMigrationResult.MIGRATED);
    }

    @Test
    public void restrictedPublicMediaIsMigratedToPrivateTest() throws Exception {
        writeFile("images", "a.png", "png");
        MediaModel media = newMedia(1L, "a.png", true);
        when(mediaService.getMediaById(1L)).thenReturn(media);
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(false);

        assertEquals(instance.migrate(media), S3StorageMigrationResult.MIGRATED);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(client).putObject(any(File.class), key.capture(), anyString(), eq(PRIVATE_CACHE));
        assertTrue(key.getValue().startsWith("site/private/images/"), key.getValue());
    }

    @Test
    public void fileNameAndExtensionHelpersTest() {
        assertTrue(AdminS3StorageMediaMigrator.isValidFileName("a.png"));
        assertFalse(AdminS3StorageMediaMigrator.isValidFileName(null));
        assertFalse(AdminS3StorageMediaMigrator.isValidFileName(" "));
        assertFalse(AdminS3StorageMediaMigrator.isValidFileName("a/b.png"));
        assertFalse(AdminS3StorageMediaMigrator.isValidFileName("a\\b.png"));
        assertFalse(AdminS3StorageMediaMigrator.isValidFileName(".."));
        assertEquals(AdminS3StorageMediaMigrator.getExtension("A.PNG"), "png");
        assertEquals(AdminS3StorageMediaMigrator.getExtension("noext"), "");
    }

    private static MediaModel newMedia(long id, String name, boolean publicMedia) {
        String extension = AdminS3StorageMediaMigrator.getExtension(name);
        return MediaModel.builder()
            .id(id)
            .name(name)
            .type(MediaType.IMAGE)
            .mimeType("png".equals(extension) ? "image/png" : "image/jpeg")
            .publicMedia(publicMedia)
            .build();
    }

    private File writeFile(String folder, String name, String content) throws Exception {
        File file = new File(new File(uploadFolder, folder), name);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void deleteRecursively(File file) throws Exception {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        Files.deleteIfExists(file.toPath());
    }

    @SuppressWarnings("unchecked")
    static AdminS3StorageMediaVisibilityService newVisibilityService(S3StorageClient client) {
        AdminS3StorageMediaVisibilityService service =
            mock(AdminS3StorageMediaVisibilityService.class);
        when(
            service.tryWithMediaLock(anyLong(), anyLong(), Matchers.<Supplier<Object>>any())
        ).thenAnswer(invocation -> ((Supplier<Object>) invocation.getArguments()[2]).get());
        Answer<Object> removeKeys = invocation -> {
            for (Object key : (Collection<Object>) invocation.getArguments()[1]) {
                client.removeObject((String) key);
            }
            return null;
        };
        doAnswer(removeKeys).when(service).removeObjectsOrTrack(anyLong(), anyCollection());
        doAnswer(removeKeys).when(service)
            .removeUnreferencedObjectsOrTrack(anyLong(), anyCollection());
        return service;
    }
}
