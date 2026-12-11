package com.tuntran.ezyplatform.s3storage.admin.test.converter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tuntran.ezyplatform.s3storage.admin.converter.AdminS3StorageModelToResponseConverter;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure;
import com.tuntran.ezyplatform.s3storage.admin.model.S3StoragePublicReadStatus;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageConnectionResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StoragePublicReadResponse;
import com.tuntran.ezyplatform.s3storage.admin.response.AdminS3StorageSettingsResponse;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import org.testng.annotations.Test;

import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class AdminS3StorageModelToResponseConverterTest {

    private static final String SECRET = "very-secret-value-123";

    private final AdminS3StorageModelToResponseConverter converter =
        new AdminS3StorageModelToResponseConverter();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void settingsResponseNeverContainsSecretTest() throws Exception {
        S3StorageSettings settings = newSettings();
        settings.setSecretKey(SECRET);

        AdminS3StorageSettingsResponse response = converter.toResponse(settings, true);
        String json = objectMapper.writeValueAsString(response);
        Map<?, ?> map = objectMapper.readValue(json, Map.class);

        assertFalse(json.contains(SECRET));
        assertFalse(map.containsKey("secretKey"));
        assertEquals(map.get("secretKeySet"), Boolean.TRUE);
        assertEquals(map.get("endpoint"), "http://127.0.0.1:9100");
        assertEquals(map.get("region"), "us-east-1");
        assertEquals(map.get("bucket"), "ezy-media");
        assertEquals(map.get("accessKey"), "access");
        assertEquals(map.get("pathStyle"), Boolean.TRUE);
        assertEquals(map.get("prefix"), "site");
        assertEquals(map.get("presignExpirySeconds"), 600);
        assertEquals(map.get("publicBaseUrl"), "https://cdn.example.com");
        assertEquals(map.get("complete"), Boolean.TRUE);
        assertEquals(map.get("active"), Boolean.TRUE);
    }

    @Test
    public void settingsResponseWithoutSecretTest() throws Exception {
        S3StorageSettings settings = newSettings();
        settings.setSecretKey(null);

        AdminS3StorageSettingsResponse response = converter.toResponse(settings, false);

        assertFalse(response.isSecretKeySet());
        assertFalse(response.isComplete());
        assertFalse(response.isActive());
        settings.setSecretKey("");
        assertFalse(converter.toResponse(settings, false).isSecretKeySet());
    }

    @Test
    public void connectionResponsesTest() {
        AdminS3StorageConnectionResponse success = converter.toConnectionSuccessResponse();
        assertTrue(success.isSuccess());
        assertNull(success.getReason());

        AdminS3StorageConnectionResponse failure = converter.toConnectionFailureResponse(
            new S3StorageFailure("invalidCredentials", "SignatureDoesNotMatch")
        );
        assertFalse(failure.isSuccess());
        assertEquals(failure.getReason(), "invalidCredentials");
        assertEquals(failure.getDetail(), "SignatureDoesNotMatch");
    }

    @Test
    public void publicReadResponseTest() {
        AdminS3StoragePublicReadResponse readable = converter.toPublicReadResponse(
            S3StoragePublicReadStatus.READABLE,
            "ezy-media/site/public/",
            null
        );
        assertEquals(readable.getStatus(), "READABLE");
        assertEquals(readable.getPublicPrefix(), "ezy-media/site/public/");
        assertNull(readable.getReason());

        AdminS3StoragePublicReadResponse unknown = converter.toPublicReadResponse(
            S3StoragePublicReadStatus.UNKNOWN,
            "ezy-media/public/",
            new S3StorageFailure("unreachable", "ConnectException")
        );
        assertEquals(unknown.getStatus(), "UNKNOWN");
        assertEquals(unknown.getReason(), "unreachable");
        assertEquals(unknown.getDetail(), "ConnectException");
    }

    private static S3StorageSettings newSettings() {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:9100");
        settings.setRegion("us-east-1");
        settings.setBucket("ezy-media");
        settings.setAccessKey("access");
        settings.setPathStyle(true);
        settings.setPrefix("site");
        settings.setPresignExpirySeconds(600);
        settings.setPublicBaseUrl("https://cdn.example.com");
        settings.setEnabled(true);
        return settings;
    }
}
