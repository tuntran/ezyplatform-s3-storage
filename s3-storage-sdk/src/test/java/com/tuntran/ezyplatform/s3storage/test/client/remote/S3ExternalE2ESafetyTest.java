package com.tuntran.ezyplatform.s3storage.test.client.remote;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3Request;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;
import static org.testng.Assert.fail;

public class S3ExternalE2ESafetyTest {

    private static final String BUCKET = S3ExternalE2EConfig.REQUIRED_BUCKET;
    private static final String RUN_PREFIX = "e2e-test-run";

    @Test
    public void bucketOtherThanTheDedicatedOneIsRefusedTest() {
        Map<String, String> values = r2Values();
        values.put(S3ExternalE2EConfig.R2_BUCKET, "customer-data");

        IllegalStateException error = expectThrows(
            IllegalStateException.class,
            () -> S3ExternalE2EConfig.from(S3ExternalE2EConfig.PROFILE_R2, values)
        );

        assertTrue(error.getMessage().contains(BUCKET));
        assertFalse(error.getMessage().contains("customer-data"));
    }

    @Test
    public void missingVariablesAreNamedWithoutValuesTest() {
        Map<String, String> values = new HashMap<>();
        values.put(S3ExternalE2EConfig.R2_BUCKET, BUCKET);
        values.put(S3ExternalE2EConfig.R2_ACCESS_KEY_ID, "the-access-key-value");

        IllegalStateException error = expectThrows(
            IllegalStateException.class,
            () -> S3ExternalE2EConfig.from(S3ExternalE2EConfig.PROFILE_R2, values)
        );

        assertEquals(
            error.getMessage(),
            "missing variables: R2_ACCOUNT_ID, R2_SECRET_ACCESS_KEY"
        );
    }

    @Test
    public void r2ProfileUsesAutoRegionPathStyleAndAccountEndpointTest() {
        S3ExternalE2EConfig config = S3ExternalE2EConfig.from(
            S3ExternalE2EConfig.PROFILE_R2,
            r2Values()
        );

        S3StorageSettings settings = config.toSettings(RUN_PREFIX);

        assertEquals(settings.getEndpoint(), "https://acct0123.r2.cloudflarestorage.com");
        assertEquals(settings.getRegion(), "auto");
        assertTrue(settings.isPathStyle());
        assertEquals(settings.getBucket(), BUCKET);
        assertTrue(config.getSensitiveValues().contains("acct0123"));
        assertTrue(config.getSensitiveValues().contains("secret-value-1"));
    }

    @Test
    public void configFileIsParsedAndNeverExecutedTest() throws Exception {
        File marker = File.createTempFile("s3-e2e-marker", ".tmp");
        assertTrue(marker.delete());
        File file = File.createTempFile("s3-e2e-config", ".cfg");
        try {
            Files.write(
                file.toPath(),
                Arrays.asList(
                    "# comment",
                    "",
                    "R2_ACCOUNT_ID=acct0123",
                    "export R2_BUCKET=\"" + BUCKET + "\"",
                    "R2_ACCESS_KEY_ID='key-1'",
                    "R2_SECRET_ACCESS_KEY=$(touch " + marker.getAbsolutePath() + ")",
                    "NOT A PAIR"
                ),
                StandardCharsets.UTF_8
            );

            Map<String, String> parsed = S3ExternalE2EConfig.parseEnvFile(file.getPath());

            assertEquals(parsed.get("R2_ACCOUNT_ID"), "acct0123");
            assertEquals(parsed.get("R2_BUCKET"), BUCKET);
            assertEquals(parsed.get("R2_ACCESS_KEY_ID"), "key-1");
            assertEquals(
                parsed.get("R2_SECRET_ACCESS_KEY"),
                "$(touch " + marker.getAbsolutePath() + ")"
            );
            assertFalse(marker.exists(), "the file content was executed");
        } finally {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(marker.toPath());
        }
    }

    @Test
    public void guardRefusesRequestsOutsideTheRunPrefixTest() throws Exception {
        try (FakeS3Server server = new FakeS3Server(BUCKET)) {
            GuardedS3HttpClient http = newHttpClient(server);

            String[][] refused = {
                {"PUT", "other/key.txt"},
                {"DELETE", "other/key.txt"},
                {"GET", "other/key.txt"},
                {"PUT", RUN_PREFIX + "x/key.txt"}
            };
            for (String[] request : refused) {
                S3Request s3Request = new S3Request(HttpMethod.valueOf(request[0]), request[1]);
                expectThrows(IllegalStateException.class, () -> http.execute(s3Request));
            }
            expectThrows(
                IllegalStateException.class,
                () -> http.execute(
                    new S3Request(HttpMethod.GET, null)
                        .query("list-type", "2")
                        .query("prefix", "")
                )
            );
            expectThrows(
                IllegalStateException.class,
                () -> http.execute(new S3Request(HttpMethod.PUT, null).body(new byte[0]))
            );
            expectThrows(
                IllegalStateException.class,
                () -> http.execute(new S3Request(HttpMethod.DELETE, null))
            );
            expectThrows(
                IllegalStateException.class,
                () -> http.execute(new S3Request(HttpMethod.GET, null).query("versions", ""))
            );

            assertTrue(server.requests().isEmpty(), "a refused request was sent");
            assertEquals(http.refusedRequests().size(), 8);
            assertTrue(http.writtenKeys().isEmpty());
        }
    }

    @Test
    public void cleanupDeletesOnlyRecordedKeysAndKeepsForeignObjectsTest() throws Exception {
        try (FakeS3Server server = new FakeS3Server(BUCKET)) {
            byte[] foreign = "someone else".getBytes(StandardCharsets.UTF_8);
            server.objects().put("existing/keep.txt", foreign);
            server.objects().put(RUN_PREFIX + "x/neighbour.txt", foreign);
            GuardedS3HttpClient http = newHttpClient(server);
            S3StorageClient client = newClient(http, server);

            try {
                client.putObject(new byte[3], RUN_PREFIX + "/a.txt", "text/plain", null);
                client.putObject(new byte[4], RUN_PREFIX + "/dir/b.txt", "text/plain", null);
                client.isPublicPrefixReadable();
                client.putObject(new byte[5], RUN_PREFIX + "/c.txt", "text/plain", null);
                throw new IllegalStateException("the run breaks half way");
            } catch (IllegalStateException e) {
                assertEquals(e.getMessage(), "the run breaks half way");
            }
            assertEquals(client.listObjects(RUN_PREFIX + "/").size(), 3);

            S3ExternalE2ECleanup cleanup = S3ExternalE2ECleanup.run(http, client, RUN_PREFIX);

            assertTrue(cleanup.isClean(), cleanup.describe());
            assertEquals(server.objects().size(), 2);
            assertTrue(server.objects().containsKey("existing/keep.txt"));
            assertTrue(server.objects().containsKey(RUN_PREFIX + "x/neighbour.txt"));
            for (String request : server.requests()) {
                assertFalse(request.startsWith("DELETE /" + BUCKET + "/existing"));
                assertFalse(request.startsWith("DELETE /" + BUCKET + "/" + RUN_PREFIX + "x"));
            }
            assertTrue(http.refusedRequests().isEmpty());
        }
    }

    @Test
    public void reportRedactsSecretsAccountAndSignedUrlsTest() throws Exception {
        S3ExternalE2EConfig config = S3ExternalE2EConfig.from(
            S3ExternalE2EConfig.PROFILE_R2,
            r2Values()
        );
        File file = File.createTempFile("s3-e2e-report", ".txt");
        try {
            S3ExternalE2EReport report = new S3ExternalE2EReport(
                config.getSensitiveValues(),
                file.toPath()
            );

            report.fail(
                "step",
                "boom secret-value-1 key-1 acct0123 "
                    + "https://acct0123.r2.cloudflarestorage.com/s3-storage-plugin-e2e/k"
                    + "?X-Amz-Signature=abcdef&X-Amz-Credential=key-1%2F2026 "
                    + "host acct9999.r2.cloudflarestorage.com"
            );
            report.flush();

            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            for (String value : new String[]{
                "secret-value-1", "key-1", "acct0123", "abcdef", "acct9999", "X-Amz-Signature"
            }) {
                assertFalse(text.contains(value), "report leaks " + value.length() + " chars");
            }
            assertTrue(text.contains("FAIL step"));
            assertTrue(text.contains("SUMMARY pass=0 fail=1 skip=0"));
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    @Test
    public void unsetProfileMeansTheExternalRunIsOffTest() {
        assertFalse(S3ExternalE2EConfig.isRequested(new HashMap<>()));
        Map<String, String> environment = new HashMap<>();
        environment.put(S3ExternalE2EConfig.ENV_PROFILE, S3ExternalE2EConfig.PROFILE_R2);
        assertTrue(S3ExternalE2EConfig.isRequested(environment));
        try {
            S3ExternalE2EConfig.from("minio", new HashMap<>());
            fail("an unknown profile must be refused");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains(S3ExternalE2EConfig.ENV_PROFILE));
        }
    }

    private static Map<String, String> r2Values() {
        Map<String, String> values = new HashMap<>();
        values.put(S3ExternalE2EConfig.R2_ACCOUNT_ID, "acct0123");
        values.put(S3ExternalE2EConfig.R2_BUCKET, BUCKET);
        values.put(S3ExternalE2EConfig.R2_ACCESS_KEY_ID, "key-1");
        values.put(S3ExternalE2EConfig.R2_SECRET_ACCESS_KEY, "secret-value-1");
        return values;
    }

    private static S3StorageSettings newSettings(FakeS3Server server) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(server.endpoint());
        settings.setRegion("auto");
        settings.setBucket(BUCKET);
        settings.setAccessKey("key-1");
        settings.setSecretKey("secret-value-1");
        settings.setPathStyle(true);
        settings.setPrefix(RUN_PREFIX);
        return settings;
    }

    private static GuardedS3HttpClient newHttpClient(FakeS3Server server) {
        S3StorageSettings settings = newSettings(server);
        return new GuardedS3HttpClient(
            HttpClient.builder().connectTimeout(5000).readTimeout(5000).build(),
            new S3Endpoint(settings),
            new S3Signer("key-1", "secret-value-1"),
            "auto",
            5000,
            5000,
            RUN_PREFIX
        );
    }

    private static S3StorageClient newClient(GuardedS3HttpClient http, FakeS3Server server) {
        return new S3StorageClient(http, newSettings(server), new ObjectMapper());
    }
}
