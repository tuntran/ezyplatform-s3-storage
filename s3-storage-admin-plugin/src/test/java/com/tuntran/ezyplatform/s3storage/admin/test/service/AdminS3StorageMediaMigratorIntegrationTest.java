package com.tuntran.ezyplatform.s3storage.admin.test.service;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageMigrationResult;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaMigrator;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.admin.service.AdminS3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import io.minio.BucketExistsArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.RemoveBucketArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.messages.Item;
import org.mockito.ArgumentCaptor;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.admin.manager.AdminFileSystemManager;
import org.youngmonkeys.ezyplatform.admin.service.AdminDataMetaService;
import org.youngmonkeys.ezyplatform.admin.service.AdminMediaService;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.model.MediaModel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class AdminS3StorageMediaMigratorIntegrationTest {

    private static final String ENDPOINT = envOrDefault(
        "S3_STORAGE_TEST_ENDPOINT",
        "http://127.0.0.1:9100"
    );
    private static final String ACCESS_KEY = envOrDefault("MINIO_ROOT_USER", "minioadmin");
    private static final String SECRET_KEY = envOrDefault("MINIO_ROOT_PASSWORD", "minioadmin");

    private MinioClient adminClient;
    private S3StorageClient client;
    private String bucket;
    private File uploadFolder;
    private AdminS3StorageMediaObjectService mediaObjectService;
    private AdminMediaService mediaService;
    private AdminS3StorageMediaMigrator instance;

    @BeforeClass
    public void setUp() throws Exception {
        if (httpStatus(ENDPOINT + "/minio/health/live") != 200) {
            throw new SkipException("minio is not reachable at: " + ENDPOINT);
        }
        bucket = "s3-storage-migration-it-" + UUID.randomUUID().toString().substring(0, 8);
        adminClient = MinioClient.builder()
            .endpoint(ENDPOINT)
            .credentials(ACCESS_KEY, SECRET_KEY)
            .region("us-east-1")
            .build();
        adminClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(ENDPOINT);
        settings.setRegion("us-east-1");
        settings.setBucket(bucket);
        settings.setAccessKey(ACCESS_KEY);
        settings.setSecretKey(SECRET_KEY);
        settings.setPathStyle(true);
        settings.setPrefix("site");
        client = new S3StorageClientFactory().create(settings);
        client.makePublicPrefixReadable();
        uploadFolder = Files.createTempDirectory("s3-storage-migration-it-").toFile();
        AdminS3StorageSettingService settingService = mock(AdminS3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        mediaObjectService = mock(AdminS3StorageMediaObjectService.class);
        mediaService = mock(AdminMediaService.class);
        AdminDataMetaService dataMetaService = mock(AdminDataMetaService.class);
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
            mock(AdminS3StorageMediaVisibilityService.class),
            newMediaAccess(),
            mediaService,
            dataMetaService,
            fileSystemManager
        );
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        deleteRecursively(uploadFolder);
        if (client != null) {
            client.close();
        }
        if (adminClient == null || bucket == null) {
            return;
        }
        if (adminClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            List<String> keys = new ArrayList<>();
            Iterable<Result<Item>> items = adminClient.listObjects(
                ListObjectsArgs.builder().bucket(bucket).recursive(true).build()
            );
            for (Result<Item> item : items) {
                keys.add(item.get().objectName());
            }
            for (String key : keys) {
                adminClient.removeObject(
                    RemoveObjectArgs.builder().bucket(bucket).object(key).build()
                );
            }
            adminClient.removeBucket(RemoveBucketArgs.builder().bucket(bucket).build());
        }
        adminClient.close();
    }

    @Test
    public void migrateLocalFilesTest() throws Exception {
        File image = new File(uploadFolder, "images/cat.jpg");
        Files.createDirectories(image.getParentFile().toPath());
        ImageIO.write(new BufferedImage(12, 7, BufferedImage.TYPE_INT_RGB), "jpg", image);
        File original = new File(uploadFolder, "images/original_cat.png");
        ImageIO.write(new BufferedImage(24, 14, BufferedImage.TYPE_INT_RGB), "png", original);
        File document = new File(uploadFolder, "files/doc.pdf");
        Files.createDirectories(document.getParentFile().toPath());
        Files.write(document.toPath(), "%PDF-1.4 test".getBytes("UTF-8"));
        Map<String, String> before = snapshot(uploadFolder);
        MediaModel imageMedia = MediaModel.builder()
            .id(1L)
            .name("cat.jpg")
            .type(MediaType.IMAGE)
            .mimeType("image/jpeg")
            .publicMedia(true)
            .build();
        MediaModel documentMedia = MediaModel.builder()
            .id(2L)
            .name("doc.pdf")
            .type(MediaType.DOCUMENT)
            .mimeType("application/pdf")
            .publicMedia(false)
            .build();
        when(mediaService.getMediaById(1L)).thenReturn(imageMedia);
        when(mediaService.getMediaById(2L)).thenReturn(documentMedia);
        when(mediaService.getOriginalSizeFileNameByMediaId(1L)).thenReturn("original_cat.png");

        assertEquals(instance.migrate(imageMedia), S3StorageMigrationResult.MIGRATED);
        assertEquals(instance.migrate(documentMedia), S3StorageMigrationResult.MIGRATED);

        S3StorageMediaObject imageObject = savedObject(1L);
        assertTrue(imageObject.getKey().startsWith("site/public/images/"), imageObject.getKey());
        assertEquals(imageObject.getWidth(), 12);
        assertEquals(imageObject.getHeight(), 7);
        String originalKey = imageObject.getExtraKeys().get("original_cat.png");
        assertNotNull(originalKey);
        assertEquals(
            originalKey.substring(0, originalKey.lastIndexOf('/')),
            imageObject.getKey().substring(0, imageObject.getKey().lastIndexOf('/'))
        );
        assertObject(imageObject.getKey(), image, "image/jpeg", "public, max-age=31536000, immutable");
        assertObject(originalKey, original, "image/png", "public, max-age=31536000, immutable");
        assertEquals(httpStatus(client.publicUrl(imageObject.getKey())), 200);

        S3StorageMediaObject documentObject = savedObject(2L);
        assertTrue(
            documentObject.getKey().startsWith("site/private/files/"),
            documentObject.getKey()
        );
        assertObject(
            documentObject.getKey(),
            document,
            "application/pdf",
            "private, max-age=0, no-store"
        );
        assertEquals(httpStatus(client.publicUrl(documentObject.getKey())), 403);
        assertEquals(httpStatus(client.presignedGetUrl(documentObject.getKey())), 200);

        assertEquals(snapshot(uploadFolder), before);
    }

    private S3StorageMediaObject savedObject(long mediaId) {
        ArgumentCaptor<S3StorageMediaObject> captor =
            ArgumentCaptor.forClass(S3StorageMediaObject.class);
        verify(mediaObjectService).saveMediaObject(eq(mediaId), captor.capture());
        return captor.getValue();
    }

    private void assertObject(
        String key,
        File file,
        String contentType,
        String cacheControl
    ) {
        S3StorageObjectInfo info = client.statObject(key);
        assertNotNull(info, key);
        assertEquals(info.getSize(), file.length());
        assertEquals(info.getContentType(), contentType);
        assertEquals(info.getCacheControl(), cacheControl);
    }

    private static Map<String, String> snapshot(File folder) throws Exception {
        Map<String, String> answer = new TreeMap<>();
        collect(folder, folder, answer);
        return answer;
    }

    private static void collect(File root, File file, Map<String, String> answer)
        throws Exception {
        File[] children = file.listFiles();
        if (children == null) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(Files.readAllBytes(file.toPath()));
            StringBuilder text = new StringBuilder();
            for (byte b : hash) {
                text.append(String.format("%02x", b));
            }
            answer.put(
                root.toPath().relativize(file.toPath()).toString(),
                text + ":" + file.length() + ":" + file.lastModified()
            );
            return;
        }
        for (File child : children) {
            collect(root, child, answer);
        }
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

    private static int httpStatus(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            return connection.getResponseCode();
        } catch (Exception e) {
            return -1;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.trim().isEmpty() ? defaultValue : value;
    }

    private static AdminS3StorageMediaAccess newMediaAccess() {
        AdminS3StorageMediaAccess mediaAccess = mock(AdminS3StorageMediaAccess.class);
        when(mediaAccess.isAnonymouslyReadable(any(MediaModel.class))).thenAnswer(
            it -> ((MediaModel) it.getArguments()[0]).isPublicMedia()
        );
        return mediaAccess;
    }
}
