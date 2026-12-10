package com.tuntran.ezyplatform.s3storage.test.service;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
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
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaVisibilityIntegrationTest {

    private static final String ENDPOINT = envOrDefault(
        "S3_STORAGE_TEST_ENDPOINT",
        "http://127.0.0.1:9100"
    );
    private static final String ACCESS_KEY = envOrDefault("MINIO_ROOT_USER", "minioadmin");
    private static final String SECRET_KEY = envOrDefault("MINIO_ROOT_PASSWORD", "minioadmin");
    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE = "private, max-age=0, no-store";

    private MinioClient adminClient;
    private S3StorageClient client;
    private String bucket;
    private Map<Long, S3StorageMediaObject> objects;
    private MediaService mediaService;
    private S3StorageMediaVisibilityService instance;

    @BeforeClass
    public void setUp() throws Exception {
        if (httpStatus(ENDPOINT + "/minio/health/live") != 200) {
            throw new SkipException("minio is not reachable at: " + ENDPOINT);
        }
        bucket = "s3-storage-visibility-it-" + UUID.randomUUID().toString().substring(0, 8);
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
        S3StorageSettingService settingService = mock(S3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        objects = new ConcurrentHashMap<>();
        mediaService = mock(MediaService.class);
        instance = new S3StorageMediaVisibilityService(
            settingService,
            new InMemoryMediaObjectService(objects),
            mediaService
        );
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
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
    public void moveBothDirectionsTest() {
        String publicKey = "site/public/images/v1/a.png";
        String originalKey = "site/public/images/v1/original_a.png";
        client.putObject(bytes("main"), publicKey, "image/png", PUBLIC_CACHE);
        client.putObject(bytes("original"), originalKey, "image/webp", PUBLIC_CACHE);
        objects.put(
            1L,
            new S3StorageMediaObject(
                publicKey,
                Collections.singletonMap("original_a.png", originalKey),
                640,
                480
            )
        );
        String publicUrl = client.publicUrl(publicKey);
        assertEquals(httpStatus(publicUrl), 200);

        mockMedia(1L, false);
        assertTrue(instance.syncVisibility(1L));

        S3StorageMediaObject privateObject = objects.get(1L);
        String privateKey = privateObject.getKey();
        assertTrue(privateKey.matches("site/private/images/\\d{17}-[0-9a-f]{8}/a\\.png"));
        String privateOriginalKey = privateObject.getKeyByName("original_a.png");
        assertEquals(
            privateOriginalKey,
            privateKey.substring(0, privateKey.length() - "a.png".length()) + "original_a.png"
        );
        assertEquals(privateObject.getWidth(), 640);
        assertEquals(privateObject.getHeight(), 480);
        assertNull(client.statObject(publicKey));
        assertNull(client.statObject(originalKey));
        assertObject(privateKey, "image/png", PRIVATE_CACHE, 4L);
        assertObject(privateOriginalKey, "image/webp", PRIVATE_CACHE, 8L);
        assertNotEquals(httpStatus(publicUrl), 200);
        assertEquals(httpStatus(client.publicUrl(privateKey)), 403);
        assertEquals(httpStatus(client.presignedGetUrl(privateKey)), 200);

        assertFalse(instance.syncVisibility(1L));
        assertEquals(objects.get(1L), privateObject);

        mockMedia(1L, true);
        assertTrue(instance.syncVisibility(1L));

        S3StorageMediaObject publicObject = objects.get(1L);
        String newPublicKey = publicObject.getKey();
        assertTrue(newPublicKey.startsWith("site/public/images/"), newPublicKey);
        assertNotEquals(newPublicKey, publicKey);
        assertNull(client.statObject(privateKey));
        assertNull(client.statObject(privateOriginalKey));
        assertObject(newPublicKey, "image/png", PUBLIC_CACHE, 4L);
        assertObject(
            publicObject.getKeyByName("original_a.png"),
            "image/webp",
            PUBLIC_CACHE,
            8L
        );
        assertEquals(httpStatus(client.publicUrl(newPublicKey)), 200);
    }

    @Test
    public void missingSourceKeepsCurrentKeyTest() {
        String missingKey = "site/public/images/v1/missing.png";
        S3StorageMediaObject current = new S3StorageMediaObject(missingKey);
        objects.put(2L, current);
        mockMedia(2L, false);

        try {
            instance.syncVisibility(2L);
            throw new AssertionError("expected a failure");
        } catch (RuntimeException e) {
            assertNotNull(e.getMessage());
        }
        assertEquals(objects.get(2L), current);
    }

    private void assertObject(String key, String contentType, String cacheControl, long size) {
        S3StorageObjectInfo info = client.statObject(key);
        assertNotNull(info, key);
        assertEquals(info.getContentType(), contentType);
        assertEquals(info.getCacheControl(), cacheControl);
        assertEquals(info.getSize(), size);
    }

    private void mockMedia(long mediaId, boolean publicMedia) {
        when(mediaService.getMediaById(mediaId)).thenReturn(
            MediaModel.builder()
                .id(mediaId)
                .name("a.png")
                .publicMedia(publicMedia)
                .build()
        );
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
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

    private static final class InMemoryMediaObjectService extends S3StorageMediaObjectService {

        private final Map<Long, S3StorageMediaObject> objects;

        private InMemoryMediaObjectService(Map<Long, S3StorageMediaObject> objects) {
            super(null, null, null);
            this.objects = objects;
        }

        @Override
        public S3StorageMediaObject getMediaObject(long mediaId) {
            return objects.get(mediaId);
        }

        @Override
        public void saveMediaObject(long mediaId, S3StorageMediaObject mediaObject) {
            objects.put(mediaId, mediaObject);
        }
    }
}
