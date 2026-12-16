package com.tuntran.ezyplatform.s3storage.test.client.remote;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3ObjectSummary;
import com.tuntran.ezyplatform.s3storage.client.S3Request;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class S3ExternalEndpointE2ETest {

    private static final int TIMEOUT_MILLIS = 30000;
    private static final int SHORT_EXPIRY_SECONDS = 60;
    private static final long EXPIRY_WAIT_MILLIS = 66000L;
    private static final String PRIVATE_CACHE_CONTROL = "private, max-age=0, no-store";
    private static final String PUBLIC_CACHE_CONTROL = "public, max-age=31536000, immutable";

    private S3ExternalE2EConfig config;
    private S3ExternalE2EReport report;
    private GuardedS3HttpClient httpClient;
    private S3StorageClient client;
    private String runPrefix;
    private Path workDir;
    private byte[] content;
    private String expiryKey;
    private String expiryUrl;
    private long expiryCreatedAt;

    @BeforeClass
    public void setUp() throws Exception {
        if (!S3ExternalE2EConfig.isRequested(System.getenv())) {
            throw new SkipException(
                S3ExternalE2EConfig.ENV_PROFILE + " is not set, external endpoint e2e is off"
            );
        }
        runPrefix = "e2e-" + new SimpleDateFormat("yyMMddHHmmss").format(new Date())
            + "-" + UUID.randomUUID().toString().substring(0, 8);
        workDir = Paths.get("target", "e2e-external");
        Files.createDirectories(workDir);
        config = S3ExternalE2EConfig.load(System.getenv());
        report = new S3ExternalE2EReport(
            config.getSensitiveValues(),
            workDir.resolve("report-" + runPrefix + ".txt")
        );
        report.info(
            "run",
            "profile=" + config.getProfile()
                + " region=" + config.getRegion()
                + " pathStyle=" + config.isPathStyle()
                + " bucket=" + config.getBucket()
                + " prefix=" + runPrefix
        );
        client = newClient(config.getSecretKey(), true);
        content = new byte[64 * 1024 + 7];
        new Random(42).nextBytes(content);
        expiryKey = runPrefix + "/presigned/expiry.txt";
        client.putObject(
            "expiry".getBytes(StandardCharsets.UTF_8),
            expiryKey,
            "text/plain",
            PRIVATE_CACHE_CONTROL
        );
        expiryUrl = client.presignedGetUrl(expiryKey, SHORT_EXPIRY_SECONDS);
        expiryCreatedAt = System.currentTimeMillis();
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() {
        if (report == null) {
            return;
        }
        try {
            if (httpClient != null) {
                cleanUp();
            }
        } finally {
            if (client != null) {
                client.close();
            }
            report.flush();
            System.out.println("[e2e-external] " + report.summary());
        }
    }

    @Test(priority = 1)
    public void connectionTest() {
        step("connection", () -> {
            client.testConnection();
            return "head bucket and probe write/delete inside the run prefix";
        });
    }

    @Test(priority = 2)
    public void objectLifecycleTest() {
        step("upload-download-delete", () -> {
            String key = S3StorageObjectKeys.buildObjectKey(
                client.getPrefix(),
                false,
                "images",
                "v1",
                "photo.png"
            );
            assertFalse(client.exists(key), "key exists before upload");
            client.putObject(content, key, "image/png", PRIVATE_CACHE_CONTROL);
            S3StorageObjectInfo info = client.statObject(key);
            assertNotNull(info, "stat after upload");
            assertEquals(info.getSize(), content.length, "size after upload");
            assertEquals(info.getContentType(), "image/png", "content type");
            ByteArrayOutputStream downloaded = new ByteArrayOutputStream();
            client.getObject(key, downloaded);
            assertTrue(Arrays.equals(downloaded.toByteArray(), content), "downloaded content");
            HttpResult viaPresigned = httpGet(client.presignedGetUrl(key));
            assertEquals(viaPresigned.status, 200, "presigned get status");
            assertTrue(Arrays.equals(viaPresigned.body, content), "presigned get content");
            client.removeObject(key);
            assertFalse(client.exists(key), "key exists after delete");
            assertNull(client.statObject(key), "stat after delete");
            return "size=" + content.length + " bytes compared equal, deleted";
        });
    }

    @Test(priority = 3)
    public void listObjectsPaginationTest() {
        step("list-pagination", () -> {
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < 5; ++i) {
                String key = runPrefix + "/list/item-" + i + ".txt";
                keys.add(key);
                client.putObject(new byte[i + 1], key, "text/plain", null);
            }
            client.putObject(new byte[1], runPrefix + "/other/x.txt", "text/plain", null);
            List<S3ObjectSummary> pages = client.listObjects(runPrefix + "/list/", 2);
            List<String> listed = new ArrayList<>();
            for (S3ObjectSummary object : pages) {
                listed.add(object.getKey());
            }
            assertEquals(listed, keys, "keys listed over pages of 2");
            assertEquals(client.listObjects(runPrefix + "/list/").size(), 5, "single page");
            assertEquals(client.listObjects(runPrefix + "/none/").size(), 0, "empty prefix");
            return "5 objects over pages of 2, sibling prefix not mixed in";
        });
    }

    @Test(priority = 4)
    public void specialCharacterKeyTest() {
        step("special-character-keys", () -> {
            String key = runPrefix + "/special chars/my file+1 (a)~ảnh=&'!*@$,;.png";
            String copiedKey = runPrefix + "/special chars/bản sao+2 %41.png";
            String presignedPutKey = runPrefix + "/special chars/tải lên+3.txt";
            client.putObject(content, key, "image/png", PRIVATE_CACHE_CONTROL);
            assertNotNull(client.statObject(key), "stat");
            HttpResult viaPresigned = httpGet(client.presignedGetUrl(key));
            assertEquals(viaPresigned.status, 200, "presigned get status");
            assertTrue(Arrays.equals(viaPresigned.body, content), "presigned get content");
            ByteArrayOutputStream downloaded = new ByteArrayOutputStream();
            client.getObject(key, downloaded);
            assertTrue(Arrays.equals(downloaded.toByteArray(), content), "downloaded content");
            client.copyObject(key, copiedKey, null, PUBLIC_CACHE_CONTROL);
            assertEquals(client.statObject(copiedKey).getContentType(), "image/png");
            List<String> listed = new ArrayList<>();
            for (S3ObjectSummary object : client.listObjects(runPrefix + "/special chars/")) {
                listed.add(object.getKey());
            }
            assertEquals(listed.size(), 2, "listed count");
            assertTrue(listed.contains(key) && listed.contains(copiedKey), "listed keys");
            httpClient.track(presignedPutKey);
            assertEquals(httpPut(client.presignedPutUrl(presignedPutKey, 120), "uploaded"), 200);
            assertEquals(client.statObject(presignedPutKey).getSize(), 8, "presigned put size");
            client.removeObject(key);
            client.removeObject(copiedKey);
            client.removeObject(presignedPutKey);
            assertFalse(client.exists(key) || client.exists(copiedKey), "deleted");
            return "put, get, copy, list, presigned get/put, delete with a special key";
        });
    }

    @Test(priority = 5)
    public void presignedUrlTest() {
        step("presigned-url", () -> {
            String key = runPrefix + "/presigned/file.txt";
            client.putObject(
                "data".getBytes(StandardCharsets.UTF_8),
                key,
                "text/plain",
                null
            );
            String url = client.presignedGetUrl(key);
            assertEquals(httpGet(url).status, 200, "valid url");
            String tampered = url.substring(0, url.length() - 1)
                + (url.endsWith("0") ? "1" : "0");
            int tamperedStatus = httpGet(tampered).status;
            assertEquals(tamperedStatus, 403, "tampered signature status");
            String putKey = runPrefix + "/presigned/put.txt";
            httpClient.track(putKey);
            assertEquals(httpPut(client.presignedPutUrl(putKey, 120), "by presigned put"), 200);
            assertEquals(client.statObject(putKey).getSize(), 16, "presigned put size");
            HttpResult expiring = httpGet(expiryUrl);
            assertEquals(expiring.status, 200, "short lived url before expiry");
            return "valid=200 tampered=" + tamperedStatus + " put=200"
                + " expiry=" + SHORT_EXPIRY_SECONDS + "s checked at the end";
        });
    }

    @Test(priority = 6)
    public void wrongSecretTest() {
        step("wrong-secret", () -> {
            String wrongSecret = "wrong-" + UUID.randomUUID().toString().replace("-", "");
            try (S3StorageClient wrong = newClient(wrongSecret, false)) {
                try {
                    wrong.testConnection();
                    fail("connection with a wrong secret must fail");
                } catch (S3StorageException e) {
                    String text = describe(e);
                    assertFalse(
                        text.contains(config.getSecretKey()),
                        "error text exposes the secret"
                    );
                    assertFalse(
                        text.contains(wrongSecret),
                        "error text exposes the wrong secret"
                    );
                    return "rejected: " + failureCode(e);
                }
            }
            return "";
        });
    }

    @Test(priority = 7)
    public void bucketPolicyTest() {
        step("bucket-policy", this::bucketPolicyStep);
    }

    private String bucketPolicyStep() throws Exception {
        Path saved = workDir.resolve("original-policy-" + runPrefix + ".json");
        String original = null;
        String getFailure = null;
        try {
            original = client.getBucketPolicy();
        } catch (S3StorageException e) {
            getFailure = failureCode(e);
        }
        if (original != null) {
            Files.write(saved, original.getBytes(StandardCharsets.UTF_8));
            Files.setPosixFilePermissions(saved, PosixFilePermissions.fromString("rw-------"));
        }
        report.info(
            "bucket-policy-request",
            "GET ?policy, then PUT ?policy merged with one read statement for bucket/"
                + runPrefix + "/public/* only; the original policy is kept locally and "
                + "restored when the server accepts the change"
        );
        boolean accepted = false;
        String putFailure = null;
        try {
            client.makePublicPrefixReadable();
            accepted = true;
        } catch (S3StorageException e) {
            putFailure = failureCode(e);
            assertTrue(
                e.getMessage() != null && e.getMessage().contains("policy"),
                "failure message does not say it is about the policy"
            );
        }
        try {
            boolean privateReadable = client.isPrivatePrefixReadable();
            boolean publicReadable = client.isPublicPrefixReadable();
            assertFalse(privateReadable, "private prefix is anonymously readable");
            assertEquals(
                client.canServePublicUrl(),
                publicReadable,
                "public media link type does not follow the anonymous read check"
            );
            String outcome = accepted
                ? "server accepted the policy"
                : "server refused the policy (" + (getFailure != null ? "get " : "put ")
                    + (getFailure != null ? getFailure : putFailure) + ")";
            return outcome + ", publicReadable=" + publicReadable + " privateReadable=false publicMediaLink="
                + (publicReadable ? "unsigned" : "presigned");
        } finally {
            if (accepted) {
                restorePolicy(original, saved);
            }
        }
    }

    @Test(priority = 8)
    public void skippedStepsTest() {
        report.skip(
            "missing-bucket-connection",
            "needs a second bucket name; only the bucket " + S3ExternalE2EConfig.REQUIRED_BUCKET
                + " may be used on an external endpoint, covered by the MinIO e2e"
        );
        report.skip(
            "bucket-without-policy",
            "creates and deletes a bucket, not allowed on an external endpoint"
        );
        report.skip(
            "whole-bucket-policy-exposes-private",
            "writes a policy for the whole bucket, only valid on the throwaway MinIO bucket"
        );
        report.skip(
            "platform-e2e-verify-sh",
            "drives MinIO through docker exec mc and a local EzyPlatform; MinIO only"
        );
    }

    @Test(priority = 90)
    public void presignedUrlExpiresTest() throws Exception {
        long remaining = EXPIRY_WAIT_MILLIS - (System.currentTimeMillis() - expiryCreatedAt);
        if (remaining > 0) {
            Thread.sleep(remaining);
        }
        step("presigned-url-expires", () -> {
            int status = httpGet(expiryUrl).status;
            assertEquals(status, 403, "expired url must be refused");
            return "refused with " + status + " after " + EXPIRY_WAIT_MILLIS / 1000
                + "s on a " + SHORT_EXPIRY_SECONDS + "s url";
        });
    }

    private void cleanUp() {
        S3ExternalE2ECleanup cleanup = S3ExternalE2ECleanup.run(httpClient, client, runPrefix);
        report.info("cleanup", cleanup.describe());
        if (cleanup.isClean()) {
            report.pass("cleanup", "run prefix is empty");
        } else {
            report.fail("cleanup", "objects remain under the run prefix");
        }
        report.info("requests", httpClient.requestKinds().toString());
        if (!httpClient.refusedRequests().isEmpty()) {
            report.fail("guard", "refused requests: " + httpClient.refusedRequests());
        } else {
            report.pass(
                "guard",
                "every request stayed inside the bucket and the run prefix, "
                    + "no list-buckets, create-bucket or delete-bucket"
            );
        }
    }

    private void restorePolicy(String original, Path saved) throws Exception {
        if (original == null || original.trim().isEmpty()) {
            httpClient.execute(new S3Request(HttpMethod.DELETE, null).query("policy", ""));
        } else {
            client.setBucketPolicy(original);
        }
        String now = client.getBucketPolicy();
        ObjectMapper mapper = new ObjectMapper();
        boolean same = original == null || original.trim().isEmpty()
            ? now == null || now.trim().isEmpty()
            : mapper.readTree(now).equals(mapper.readTree(original));
        if (!same) {
            report.fail(
                "bucket-policy-restore",
                "policy differs from the original, original kept at " + saved
            );
            fail("bucket policy was not restored");
        }
        Files.deleteIfExists(saved);
        report.pass("bucket-policy-restore", "original policy is back in place");
    }

    private S3StorageClient newClient(String secretKey, boolean keepGuard) {
        S3StorageSettings settings = config.toSettings(runPrefix);
        settings.setSecretKey(secretKey);
        GuardedS3HttpClient guarded = new GuardedS3HttpClient(
            HttpClient.builder()
                .connectTimeout(TIMEOUT_MILLIS)
                .readTimeout(TIMEOUT_MILLIS)
                .build(),
            new S3Endpoint(settings),
            new S3Signer(settings.getAccessKey(), secretKey),
            settings.getRegion(),
            TIMEOUT_MILLIS,
            TIMEOUT_MILLIS,
            runPrefix
        );
        if (keepGuard) {
            httpClient = guarded;
        }
        return new S3StorageClient(guarded, settings, new ObjectMapper());
    }

    private void step(String name, StepBody body) {
        try {
            String detail = body.run();
            report.pass(name, detail);
        } catch (Throwable e) {
            String message = report.redact(describe(e));
            report.fail(name, message);
            throw new AssertionError(name + " failed: " + message);
        }
    }

    private String describe(Throwable error) {
        StringBuilder builder = new StringBuilder();
        for (Throwable it = error; it != null; it = it.getCause()) {
            if (builder.length() > 0) {
                builder.append(" <- ");
            }
            builder.append(it.getClass().getSimpleName());
            if (it.getMessage() != null) {
                builder.append(": ").append(it.getMessage());
            }
            if (it.getCause() == it) {
                break;
            }
        }
        return builder.toString();
    }

    private String failureCode(Throwable error) {
        for (Throwable it = error; it != null; it = it.getCause()) {
            if (it instanceof S3ErrorResponseException) {
                S3ErrorResponseException e = (S3ErrorResponseException) it;
                return "status=" + e.getStatusCode() + " code=" + e.getCode();
            }
            if (it.getCause() == it) {
                break;
            }
        }
        return error.getClass().getSimpleName();
    }

    private void requireRunUrl(String url) throws IOException {
        String path = new URL(url).getPath();
        String expected = "/" + S3ExternalE2EConfig.REQUIRED_BUCKET + "/" + runPrefix + "/";
        if (!path.startsWith(expected)) {
            throw new IllegalStateException("presigned url refused by the e2e guard");
        }
    }

    private HttpResult httpGet(String url) throws IOException {
        requireRunUrl(url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 400
                ? connection.getErrorStream()
                : connection.getInputStream();
            return new HttpResult(status, read(stream));
        } finally {
            connection.disconnect();
        }
    }

    private int httpPut(String url, String body) throws IOException {
        requireRunUrl(url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        connection.setRequestMethod("PUT");
        connection.setDoOutput(true);
        try (OutputStream outputStream = connection.getOutputStream()) {
            outputStream.write(body.getBytes(StandardCharsets.UTF_8));
        }
        try {
            return connection.getResponseCode();
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] read(InputStream stream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        if (stream == null) {
            return outputStream.toByteArray();
        }
        try (InputStream in = stream) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                outputStream.write(buffer, 0, count);
            }
        }
        return outputStream.toByteArray();
    }

    private interface StepBody {
        String run() throws Exception;
    }

    private static final class HttpResult {
        private final int status;
        private final byte[] body;

        private HttpResult(int status, byte[] body) {
            this.status = status;
            this.body = body;
        }
    }
}
