package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import io.minio.BucketExistsArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import io.minio.RemoveBucketArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.messages.Item;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class S3StorageClientIntegrationTest {

    private static final String ENDPOINT = envOrDefault(
        "S3_STORAGE_TEST_ENDPOINT",
        "http://127.0.0.1:9100"
    );
    private static final String ACCESS_KEY = envOrDefault("MINIO_ROOT_USER", "minioadmin");
    private static final String SECRET_KEY = envOrDefault("MINIO_ROOT_PASSWORD", "minioadmin");
    private static final String PUBLIC_CACHE_CONTROL = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE_CONTROL = "private, max-age=0, no-store";

    private MinioClient adminClient;
    private S3StorageClient client;
    private String bucket;
    private File tempFile;

    @BeforeClass
    public void setUp() throws Exception {
        if (httpStatus(ENDPOINT + "/minio/health/live") != 200) {
            throw new SkipException("minio is not reachable at: " + ENDPOINT);
        }
        bucket = "s3-storage-it-" + UUID.randomUUID().toString().substring(0, 8);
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
        settings.setPrefix("/site/");
        settings.setPresignExpirySeconds(120);
        client = new S3StorageClientFactory().create(settings);
        tempFile = File.createTempFile("s3-storage-it-", ".png");
        Files.write(tempFile.toPath(), "fake png content".getBytes(StandardCharsets.UTF_8));
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (tempFile != null && !tempFile.delete()) {
            tempFile.deleteOnExit();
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
    public void testConnectionTest() {
        client.testConnection();
    }

    @Test
    public void testConnectionMissingBucketTest() {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(ENDPOINT);
        settings.setRegion("us-east-1");
        settings.setBucket(bucket + "-missing");
        settings.setAccessKey(ACCESS_KEY);
        settings.setSecretKey(SECRET_KEY);
        try (S3StorageClient missing = new S3StorageClientFactory().create(settings)) {
            assertThrows(S3StorageException.class, missing::testConnection);
        }
    }

    @Test
    public void objectLifecycleTest() throws Exception {
        String key = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            false,
            "images",
            "v1",
            "cat.png"
        );
        assertEquals(key, "site/private/images/v1/cat.png");
        assertFalse(client.exists(key));
        assertNull(client.statObject(key));

        client.putObject(tempFile, key, "image/png", PRIVATE_CACHE_CONTROL);
        S3StorageObjectInfo info = client.statObject(key);
        assertNotNull(info);
        assertEquals(info.getSize(), tempFile.length());
        assertEquals(info.getContentType(), "image/png");
        assertEquals(info.getCacheControl(), PRIVATE_CACHE_CONTROL);

        String presignedUrl = client.presignedGetUrl(key);
        assertTrue(presignedUrl.contains("X-Amz-Expires=120"));
        assertEquals(httpStatus(presignedUrl), 200);
        assertEquals(httpBody(presignedUrl), "fake png content");
        assertNotEquals(httpStatus(client.publicUrl(key)), 200);

        String copiedKey = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            true,
            "images",
            "v2",
            "cat.png"
        );
        client.copyObject(key, copiedKey, null, PUBLIC_CACHE_CONTROL);
        S3StorageObjectInfo copied = client.statObject(copiedKey);
        assertNotNull(copied);
        assertEquals(copied.getContentType(), "image/png");
        assertEquals(copied.getCacheControl(), PUBLIC_CACHE_CONTROL);

        client.copyObject(copiedKey, key, "image/webp", PRIVATE_CACHE_CONTROL);
        assertEquals(client.statObject(key).getContentType(), "image/webp");

        client.removeObject(key);
        client.removeObject(copiedKey);
        assertFalse(client.exists(key));
        assertFalse(client.exists(copiedKey));
        client.removeObject(key);
    }

    @Test(dependsOnMethods = "objectLifecycleTest")
    public void publicPrefixTest() {
        String privateKey = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            false,
            "files",
            "v1",
            "secret.txt"
        );
        String publicKey = S3StorageObjectKeys.buildObjectKey(
            client.getPrefix(),
            true,
            "files",
            "v1",
            "hello.txt"
        );
        client.putObject(tempFile, privateKey, "text/plain", PRIVATE_CACHE_CONTROL);
        client.putObject(tempFile, publicKey, "text/plain", PUBLIC_CACHE_CONTROL);
        assertFalse(client.isPublicPrefixReadable());
        assertNotEquals(httpStatus(client.publicUrl(publicKey)), 200);

        client.makePublicPrefixReadable();
        client.makePublicPrefixReadable();

        assertTrue(client.isPublicPrefixReadable());
        assertEquals(httpStatus(client.publicUrl(publicKey)), 200);
        assertNotEquals(httpStatus(client.publicUrl(privateKey)), 200);
        assertNotEquals(
            httpStatus(ENDPOINT + "/" + bucket + "/site/other.txt"),
            200
        );
        String policy = client.getBucketPolicy();
        assertEquals(policy.split("S3StoragePublicRead", -1).length, 2);
        assertFalse(client.isPrivatePrefixReadable());
    }

    @Test(dependsOnMethods = "publicPrefixTest")
    public void wholeBucketPolicyExposesPrivatePrefixBehindCdnTest() throws Exception {
        String policy = client.getBucketPolicy();
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(ENDPOINT);
        settings.setRegion("us-east-1");
        settings.setBucket(bucket);
        settings.setAccessKey(ACCESS_KEY);
        settings.setSecretKey(SECRET_KEY);
        settings.setPathStyle(true);
        settings.setPrefix("/site/");
        settings.setPublicBaseUrl(ENDPOINT + "/" + bucket + "/cdn-only");
        adminClient.setBucketPolicy(
            SetBucketPolicyArgs.builder()
                .bucket(bucket)
                .config(
                    "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Effect\":\"Allow\","
                        + "\"Principal\":{\"AWS\":[\"*\"]},\"Action\":[\"s3:GetObject\"],"
                        + "\"Resource\":[\"arn:aws:s3:::" + bucket + "/*\"]}]}"
                )
                .build()
        );
        try (S3StorageClient cdnClient = new S3StorageClientFactory().create(settings)) {
            assertTrue(cdnClient.isPrivatePrefixReadable());
        } finally {
            adminClient.setBucketPolicy(
                SetBucketPolicyArgs.builder().bucket(bucket).config(policy).build()
            );
        }
        try (S3StorageClient cdnClient = new S3StorageClientFactory().create(settings)) {
            assertFalse(cdnClient.isPrivatePrefixReadable());
        }
    }

    @Test(dependsOnMethods = "publicPrefixTest")
    public void wholeBucketPolicyExposesPrivatePrefixTest() throws Exception {
        String policy = client.getBucketPolicy();
        adminClient.setBucketPolicy(
            SetBucketPolicyArgs.builder()
                .bucket(bucket)
                .config(
                    "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Effect\":\"Allow\","
                        + "\"Principal\":{\"AWS\":[\"*\"]},\"Action\":[\"s3:GetObject\"],"
                        + "\"Resource\":[\"arn:aws:s3:::" + bucket + "/*\"]}]}"
                )
                .build()
        );
        try {
            assertTrue(client.isPrivatePrefixReadable());
        } finally {
            adminClient.setBucketPolicy(
                SetBucketPolicyArgs.builder().bucket(bucket).config(policy).build()
            );
        }
        assertFalse(client.isPrivatePrefixReadable());
        assertTrue(client.isPublicPrefixReadable());
    }

    private static int httpStatus(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(5000);
            return connection.getResponseCode();
        } catch (IOException e) {
            return -1;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String httpBody(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try (InputStream inputStream = connection.getInputStream()) {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }
            return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isEmpty() ? defaultValue : value;
    }
}
