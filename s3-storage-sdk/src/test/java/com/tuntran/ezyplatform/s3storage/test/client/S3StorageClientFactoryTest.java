package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;

public class S3StorageClientFactoryTest {

    private final S3StorageClientFactory factory = new S3StorageClientFactory();

    @Test
    public void createTest() {
        S3StorageSettings settings = newSettings();
        settings.setPrefix("/site/");
        try (S3StorageClient client = factory.create(settings)) {
            assertEquals(client.getBucket(), "media");
            assertEquals(client.getPrefix(), "site");
            assertEquals(
                client.publicUrl("site/public/a.png"),
                "http://127.0.0.1:9100/media/site/public/a.png"
            );
        }
    }

    @Test
    public void createVirtualHostStyleTest() {
        S3StorageSettings settings = newSettings();
        settings.setPathStyle(false);
        try (S3StorageClient client = factory.create(settings)) {
            assertEquals(
                client.publicUrl("public/a.png"),
                "http://media.127.0.0.1:9100/public/a.png"
            );
        }
    }

    @Test
    public void validateTest() {
        assertThrows(S3StorageException.class, () -> factory.create(null));
        S3StorageSettings settings = newSettings();
        settings.setEndpoint("127.0.0.1:9100");
        assertThrows(S3StorageException.class, () -> factory.create(settings));
        S3StorageSettings noBucket = newSettings();
        noBucket.setBucket(" ");
        assertThrows(S3StorageException.class, () -> factory.create(noBucket));
        S3StorageSettings noAccessKey = newSettings();
        noAccessKey.setAccessKey(null);
        assertThrows(S3StorageException.class, () -> factory.create(noAccessKey));
        S3StorageSettings noSecretKey = newSettings();
        noSecretKey.setSecretKey("");
        assertThrows(S3StorageException.class, () -> factory.create(noSecretKey));
    }

    @Test
    public void normalizeExpirySecondsTest() {
        assertEquals(S3StorageClient.normalizeExpirySeconds(0), 3600);
        assertEquals(S3StorageClient.normalizeExpirySeconds(-5), 3600);
        assertEquals(S3StorageClient.normalizeExpirySeconds(60), 60);
        assertEquals(S3StorageClient.normalizeExpirySeconds(1), 60);
        assertEquals(S3StorageClient.normalizeExpirySeconds(59), 60);
        assertEquals(S3StorageClient.normalizeExpirySeconds(999999999), 604800);
    }

    private static S3StorageSettings newSettings() {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setRegion("us-east-1");
        settings.setBucket("media");
        settings.setAccessKey("access");
        settings.setSecretKey("secret");
        settings.setPathStyle(true);
        return settings;
    }
}
