package com.tuntran.ezyplatform.s3storage.test.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class S3StorageSettingsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void jsonRoundTripTest() throws Exception {
        S3StorageSettings settings = newSettings();

        String json = objectMapper.writeValueAsString(settings);
        S3StorageSettings actual = objectMapper.readValue(json, S3StorageSettings.class);

        assertFalse(json.contains("secret"));
        assertFalse(json.contains("connectionInfo"));
        assertNull(actual.getSecretKey());
        actual.setSecretKey(settings.getSecretKey());
        assertEquals(actual, settings);
    }

    @Test
    public void jsonFieldsTest() throws Exception {
        JsonNode node = objectMapper.valueToTree(newSettings());
        assertEquals(node.size(), 9);
        assertEquals(node.get("endpoint").asText(), "http://127.0.0.1:9100");
        assertTrue(node.get("pathStyle").asBoolean());
        assertEquals(node.get("presignExpirySeconds").asInt(), 600);
    }

    @Test
    public void readWithDefaultsAndUnknownFieldsTest() throws Exception {
        S3StorageSettings settings = objectMapper.readValue(
            "{\"bucket\":\"media\",\"unknown\":1,\"secretKey\":\"leak\"}",
            S3StorageSettings.class
        );
        assertEquals(settings.getBucket(), "media");
        assertNull(settings.getSecretKey());
        assertTrue(settings.isPathStyle());
        assertEquals(settings.getPresignExpirySeconds(), 3600);
        assertEquals(settings.getPrefix(), "");
        assertFalse(settings.isEnabled());
    }

    @Test
    public void hasConnectionInfoTest() {
        S3StorageSettings settings = newSettings();
        assertTrue(settings.hasConnectionInfo());
        settings.setSecretKey(" ");
        assertFalse(settings.hasConnectionInfo());
        assertFalse(new S3StorageSettings().hasConnectionInfo());
    }

    @Test
    public void copyTest() {
        S3StorageSettings settings = newSettings();
        S3StorageSettings copy = settings.copy();
        assertEquals(copy, settings);
        copy.setBucket("other");
        assertEquals(settings.getBucket(), "media");
    }

    private static S3StorageSettings newSettings() {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setRegion("us-east-1");
        settings.setBucket("media");
        settings.setAccessKey("access");
        settings.setSecretKey("secret-value");
        settings.setPathStyle(true);
        settings.setPrefix("site");
        settings.setPresignExpirySeconds(600);
        settings.setPublicBaseUrl("https://cdn.example.com");
        settings.setEnabled(true);
        return settings;
    }
}
