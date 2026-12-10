package com.tuntran.ezyplatform.s3storage.test.media;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaFiles;
import com.tuntran.ezyplatform.s3storage.media.S3StorageStoredMediaFile;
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
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.data.FileMetadata;
import org.youngmonkeys.ezyplatform.data.MediaFileSizeReductionResult;
import org.youngmonkeys.ezyplatform.entity.MediaType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaFilesIntegrationTest {

    private static final String ENDPOINT = envOrDefault(
        "S3_STORAGE_TEST_ENDPOINT",
        "http://127.0.0.1:9100"
    );
    private static final String ACCESS_KEY = envOrDefault("MINIO_ROOT_USER", "minioadmin");
    private static final String SECRET_KEY = envOrDefault("MINIO_ROOT_PASSWORD", "minioadmin");

    private MinioClient adminClient;
    private S3StorageClient client;
    private String bucket;
    private File tempRoot;
    private S3StorageMediaFiles mediaFiles;

    @BeforeClass
    public void setUp() throws Exception {
        if (httpStatus(ENDPOINT + "/minio/health/live") != 200) {
            throw new SkipException("minio is not reachable at: " + ENDPOINT);
        }
        bucket = "s3-storage-media-it-" + UUID.randomUUID().toString().substring(0, 8);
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
        tempRoot = Files.createTempDirectory("s3-storage-media-it-").toFile();
        mediaFiles = new S3StorageMediaFiles(() -> client, tempRoot);
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (tempRoot != null) {
            File[] files = tempRoot.listFiles();
            assertNotNull(files);
            assertEquals(files.length, 0, Arrays.toString(files));
            Files.deleteIfExists(tempRoot.toPath());
        }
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
    public void storePublicImageTest() throws Exception {
        File tempFile = newTempFile("cat.png", "public png bytes");
        try {
            S3StorageStoredMediaFile stored = mediaFiles.store(
                tempFile,
                "cat.png",
                newFileMetadata(),
                MediaFileSizeReductionResult.NO,
                true
            );
            assertEquals(stored.getFile(), tempFile);
            assertEquals(stored.getFileName(), "cat.png");
            assertEquals(stored.getMimeType(), "image/png");
            assertEquals(stored.getFileSize(), "public png bytes".length());
            assertTrue(stored.getExtraKeys().isEmpty());
            assertEquals(stored.getWidth(), 0);
            assertTrue(
                stored.getKey().matches("site/public/images/\\d{17}-[0-9a-f]{8}/cat\\.png"),
                stored.getKey()
            );
            S3StorageObjectInfo info = client.statObject(stored.getKey());
            assertNotNull(info);
            assertEquals(info.getContentType(), "image/png");
            assertEquals(info.getCacheControl(), "public, max-age=31536000, immutable");
            assertEquals(httpStatus(client.publicUrl(stored.getKey())), 200);
        } finally {
            mediaFiles.deleteTempFolder(tempFile);
        }
        assertFalse(tempFile.getParentFile().exists());
    }

    @Test
    public void storeImageCapturesImageSizeTest() throws Exception {
        File tempFile = mediaFiles.newTempFile("size.png");
        ImageIO.write(new BufferedImage(7, 5, BufferedImage.TYPE_INT_RGB), "png", tempFile);
        try {
            S3StorageStoredMediaFile stored = mediaFiles.store(
                tempFile,
                "size.png",
                newFileMetadata(),
                MediaFileSizeReductionResult.NO,
                true
            );
            assertEquals(stored.getWidth(), 7);
            assertEquals(stored.getHeight(), 5);
            assertEquals(stored.toMediaObject().getWidth(), 7);
            assertEquals(stored.toMediaObject().getHeight(), 5);
        } finally {
            mediaFiles.deleteTempFolder(tempFile);
        }
    }

    @Test
    public void storePrivateImageTest() throws Exception {
        File tempFile = newTempFile("secret.png", "private png bytes");
        try {
            S3StorageStoredMediaFile stored = mediaFiles.store(
                tempFile,
                "secret.png",
                newFileMetadata(),
                MediaFileSizeReductionResult.NO,
                false
            );
            assertTrue(stored.getKey().startsWith("site/private/images/"), stored.getKey());
            S3StorageObjectInfo info = client.statObject(stored.getKey());
            assertNotNull(info);
            assertEquals(info.getCacheControl(), "private, max-age=0, no-store");
            assertEquals(httpStatus(client.publicUrl(stored.getKey())), 403);
            assertEquals(httpStatus(client.presignedGetUrl(stored.getKey())), 200);
        } finally {
            mediaFiles.deleteTempFolder(tempFile);
        }
    }

    @Test
    public void storeReducedImageWithOriginalSizeFileTest() throws Exception {
        File tempFile = newTempFile("big.png", "unused");
        File folder = tempFile.getParentFile();
        Files.delete(tempFile.toPath());
        Files.write(
            new File(folder, "big.jpg").toPath(),
            "reduced".getBytes(StandardCharsets.UTF_8)
        );
        Files.write(
            new File(folder, "original_big.png").toPath(),
            "original bytes".getBytes(StandardCharsets.UTF_8)
        );
        MediaFileSizeReductionResult reduceResult = MediaFileSizeReductionResult.builder()
            .reduced(true)
            .originalSizeFileName("original_big.png")
            .newFileName("big.jpg")
            .newFileMimeType("image/jpeg")
            .newFileSize(7L)
            .build();
        try {
            S3StorageStoredMediaFile stored = mediaFiles.store(
                tempFile,
                "big.png",
                newFileMetadata(),
                reduceResult,
                true
            );
            assertEquals(stored.getFileName(), "big.jpg");
            assertEquals(stored.getFile(), new File(folder, "big.jpg"));
            assertEquals(stored.getMimeType(), "image/jpeg");
            assertEquals(stored.getFileSize(), 7L);
            assertTrue(stored.getKey().endsWith("/big.jpg"), stored.getKey());
            String originalKey = stored.getExtraKeys().get("original_big.png");
            assertEquals(
                originalKey,
                stored.getKey().substring(0, stored.getKey().length() - "big.jpg".length())
                    + "original_big.png"
            );
            assertEquals(client.statObject(stored.getKey()).getContentType(), "image/jpeg");
            assertEquals(client.statObject(originalKey).getContentType(), "image/png");
        } finally {
            mediaFiles.deleteTempFolder(tempFile);
        }
        assertFalse(folder.exists());
    }

    @Test
    public void removeObjectsTest() throws Exception {
        File tempFile = newTempFile("gone.png", "bytes");
        S3StorageStoredMediaFile stored;
        try {
            stored = mediaFiles.store(
                tempFile,
                "gone.png",
                newFileMetadata(),
                MediaFileSizeReductionResult.NO,
                true
            );
        } finally {
            mediaFiles.deleteTempFolder(tempFile);
        }
        assertTrue(
            mediaFiles.removeObjects(
                Arrays.asList(stored.getKey(), "site/public/images/missing/none.png")
            )
        );
        assertNull(client.statObject(stored.getKey()));
    }

    @Test
    public void newTempFileRejectsPathTraversalTest() {
        assertThrows(S3StorageException.class, () -> mediaFiles.newTempFile("../a.png"));
        assertThrows(S3StorageException.class, () -> mediaFiles.newTempFile("a\\b.png"));
        assertThrows(S3StorageException.class, () -> mediaFiles.newTempFile(".."));
        assertThrows(S3StorageException.class, () -> mediaFiles.newTempFile(" "));
    }

    @Test
    public void deleteTempFolderIgnoresForeignFilesTest() throws Exception {
        File foreign = File.createTempFile("s3-storage-foreign-", ".txt");
        try {
            mediaFiles.deleteTempFolder(foreign);
            assertTrue(foreign.exists());
        } finally {
            Files.deleteIfExists(foreign.toPath());
        }
    }

    private File newTempFile(String fileName, String content) throws Exception {
        File tempFile = mediaFiles.newTempFile(fileName);
        assertEquals(tempFile.getName(), fileName);
        assertEquals(tempFile.getParentFile().getParentFile(), tempRoot.getAbsoluteFile());
        Files.write(tempFile.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return tempFile;
    }

    private static FileMetadata newFileMetadata() {
        return FileMetadata.builder()
            .mediaType(MediaType.IMAGE)
            .mimeType("image/png")
            .extension("png")
            .build();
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
}
