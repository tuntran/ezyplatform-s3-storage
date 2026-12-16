package com.tuntran.ezyplatform.s3storage.test.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.media.S3StorageMediaUpDownloader;
import com.tuntran.ezyplatform.s3storage.model.S3StorageMediaObject;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaAccess;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaObjectService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageMediaVisibilityService;
import com.tuntran.ezyplatform.s3storage.service.S3StorageSettingService;
import com.tuntran.ezyplatform.s3storage.test.client.S3TestBucketAdmin;
import com.tvd12.ezyfox.stream.EzyInputStreamLoader;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import org.mockito.ArgumentCaptor;
import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.youngmonkeys.ezyplatform.controller.service.MediaControllerService;
import org.youngmonkeys.ezyplatform.entity.MediaType;
import org.youngmonkeys.ezyplatform.event.EventHandlerManager;
import org.youngmonkeys.ezyplatform.manager.FileSystemManager;
import org.youngmonkeys.ezyplatform.media.MediaDownloadArguments;
import org.youngmonkeys.ezyplatform.model.MediaModel;
import org.youngmonkeys.ezyplatform.service.MediaService;
import org.youngmonkeys.ezyplatform.service.SettingService;

import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StorageMediaDownloadIntegrationTest {

    private static final String ENDPOINT = envOrDefault(
        "S3_STORAGE_TEST_ENDPOINT",
        "http://127.0.0.1:9100"
    );
    private static final String ACCESS_KEY = envOrDefault("MINIO_ROOT_USER", "minioadmin");
    private static final String SECRET_KEY = envOrDefault("MINIO_ROOT_PASSWORD", "minioadmin");
    private static final String CONTENT = "public media content";

    private S3TestBucketAdmin adminClient;
    private S3StorageClient writerClient;
    private String bucket;
    private String publicKey;

    @BeforeClass
    public void setUp() throws Exception {
        if (httpStatus(ENDPOINT + "/minio/health/live") != 200) {
            throw new SkipException("minio is not reachable at: " + ENDPOINT);
        }
        bucket = "s3-storage-dl-" + UUID.randomUUID().toString().substring(0, 8);
        adminClient = new S3TestBucketAdmin(ENDPOINT, ACCESS_KEY, SECRET_KEY, bucket);
        adminClient.makeBucket();
        writerClient = newClient(null);
        publicKey = "site/public/images/v1/a.png";
        writerClient.putObject(
            CONTENT.getBytes(StandardCharsets.UTF_8),
            publicKey,
            "text/plain",
            "public, max-age=31536000, immutable"
        );
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (writerClient != null) {
            writerClient.close();
        }
        if (adminClient != null && bucket != null) {
            adminClient.removeBucketWithObjects();
        }
    }

    @Test
    public void publicMediaWithClosedPublicPrefixRedirectsToSignedUrlTest() throws Exception {
        try (S3StorageClient client = newClient(null)) {
            Redirect redirect = download(client);

            assertTrue(redirect.location.contains("X-Amz-Signature="), redirect.location);
            assertEquals(httpBody(redirect.location), CONTENT);
            assertEquals(redirect.cacheControl, "private, no-store");
        }
    }

    @Test(dependsOnMethods = "publicMediaWithClosedPublicPrefixRedirectsToSignedUrlTest")
    public void publicMediaWithOpenPublicPrefixRedirectsToUnsignedUrlTest() throws Exception {
        try (S3StorageClient remembering = newClient(null)) {
            assertFalse(remembering.isPublicPrefixReadable());
            assertTrue(download(remembering).location.contains("X-Amz-Signature="));
            writerClient.makePublicPrefixReadable();

            Redirect remembered = download(remembering);

            assertTrue(remembered.location.contains("X-Amz-Signature="));
            assertEquals(remembered.cacheControl, "private, no-store");
        }
        try (S3StorageClient client = newClient(null)) {
            assertTrue(client.isPublicPrefixReadable());
            Redirect redirect = download(client);

            assertFalse(redirect.location.contains("X-Amz-Signature="), redirect.location);
            assertEquals(redirect.location, client.publicUrl(publicKey));
            assertEquals(httpBody(redirect.location), CONTENT);
            assertEquals(redirect.cacheControl, "public, no-cache");
        }
    }

    @Test(dependsOnMethods = "publicMediaWithOpenPublicPrefixRedirectsToUnsignedUrlTest")
    public void publicMediaSwitchesToUnsignedUrlAfterBackgroundCheckTest() throws Exception {
        try (S3StorageClient client = newClient(null)) {
            assertTrue(download(client).location.contains("X-Amz-Signature="));

            Redirect redirect = download(client);
            long deadline = System.currentTimeMillis() + 15000;
            while (redirect.location.contains("X-Amz-Signature=")
                && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
                redirect = download(client);
            }

            assertFalse(redirect.location.contains("X-Amz-Signature="), redirect.location);
            assertEquals(redirect.cacheControl, "public, no-cache");
        }
    }

    @Test(dependsOnMethods = "publicMediaSwitchesToUnsignedUrlAfterBackgroundCheckTest")
    public void publicMediaWithOpenPublicPrefixKeepsPublicBaseUrlTest() throws Exception {
        String baseUrl = ENDPOINT + "/" + bucket;
        try (S3StorageClient client = newClient(baseUrl)) {
            Redirect redirect = download(client);

            assertEquals(redirect.location, baseUrl + "/" + publicKey);
            assertEquals(httpBody(redirect.location), CONTENT);
            assertEquals(redirect.cacheControl, "public, no-cache");
        }
    }

    private S3StorageClient newClient(String publicBaseUrl) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(ENDPOINT);
        settings.setRegion("us-east-1");
        settings.setBucket(bucket);
        settings.setAccessKey(ACCESS_KEY);
        settings.setSecretKey(SECRET_KEY);
        settings.setPathStyle(true);
        settings.setPrefix("/site/");
        settings.setPresignExpirySeconds(120);
        if (publicBaseUrl != null) {
            settings.setPublicBaseUrl(publicBaseUrl);
        }
        return new S3StorageClientFactory().create(settings);
    }

    private Redirect download(S3StorageClient client) {
        S3StorageSettingService settingService = mock(S3StorageSettingService.class);
        when(settingService.getClient()).thenReturn(client);
        S3StorageMediaObjectService mediaObjectService = mock(S3StorageMediaObjectService.class);
        when(mediaObjectService.getMediaObject(1L))
            .thenReturn(new S3StorageMediaObject(publicKey));
        S3StorageMediaAccess mediaAccess = mock(S3StorageMediaAccess.class);
        MediaModel media = MediaModel.builder()
            .id(1L)
            .name("a.png")
            .type(MediaType.IMAGE)
            .typeText("IMAGE")
            .publicMedia(true)
            .build();
        when(mediaAccess.isAnonymouslyReadable(media)).thenReturn(true);
        MediaControllerService mediaControllerService = mock(MediaControllerService.class);
        S3StorageMediaUpDownloader instance = new S3StorageMediaUpDownloader(
            new S3StorageMediaUpDownloader.Dependencies(
                settingService,
                mediaObjectService,
                mock(S3StorageMediaVisibilityService.class),
                mediaAccess,
                mock(SettingService.class),
                mock(MediaService.class),
                mock(FileSystemManager.class),
                mock(EventHandlerManager.class),
                new ObjectMapper(),
                mock(EzyInputStreamLoader.class),
                mock(ResourceDownloadManager.class),
                () -> mediaControllerService
            )
        ) {};
        HttpServletResponse response = mock(HttpServletResponse.class);
        RequestArguments requestArguments = mock(RequestArguments.class);
        when(requestArguments.getResponse()).thenReturn(response);
        instance.download(
            MediaDownloadArguments.builder()
                .requestArguments(requestArguments)
                .media(media)
                .requestedName("a.png")
                .build()
        );
        ArgumentCaptor<String> location = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> cacheControl = ArgumentCaptor.forClass(String.class);
        verify(response).setHeader(org.mockito.Matchers.eq("Location"), location.capture());
        verify(response).setHeader(
            org.mockito.Matchers.eq("Cache-Control"),
            cacheControl.capture()
        );
        return new Redirect(location.getValue(), cacheControl.getValue());
    }

    private static final class Redirect {
        private final String location;
        private final String cacheControl;

        private Redirect(String location, String cacheControl) {
            this.location = location;
            this.cacheControl = cacheControl;
        }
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
