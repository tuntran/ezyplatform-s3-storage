package com.tuntran.ezyplatform.s3storage.admin.test.validator;

import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.admin.validator.AdminS3StorageSettingsValidator;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import org.testng.annotations.Test;

import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

public class AdminS3StorageSettingsValidatorTest {

    private final AdminS3StorageSettingsValidator validator = new AdminS3StorageSettingsValidator();

    @Test
    public void validRequestTest() {
        validator.validate(newRequest(), false);
    }

    @Test
    public void optionalFieldsMayBeBlankTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setRegion(" ");
        request.setPrefix("");
        request.setPublicBaseUrl(null);

        validator.validate(request, false);
    }

    @Test
    public void blankSecretKeyAllowedWhenStoredTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setSecretKey("");

        validator.validate(request, true);
    }

    @Test
    public void blankSecretKeyRequiredWhenNotStoredTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setSecretKey("  ");

        assertError(request, "secretKey", "required");
    }

    @Test
    public void requiredFieldsTest() {
        AdminSaveS3StorageSettingsRequest request = new AdminSaveS3StorageSettingsRequest();

        Map<String, Object> errors = validate(request, false);

        assertEquals(errors.get("endpoint"), "required");
        assertEquals(errors.get("bucket"), "required");
        assertEquals(errors.get("accessKey"), "required");
        assertEquals(errors.get("secretKey"), "required");
        assertEquals(errors.get("presignExpirySeconds"), "required");
        assertFalse(errors.containsKey("region"));
        assertFalse(errors.containsKey("prefix"));
        assertFalse(errors.containsKey("publicBaseUrl"));
    }

    @Test
    public void endpointRulesTest() {
        String[] invalids = {
            "127.0.0.1:9000",
            "ftp://s3.example.com",
            "http://",
            "https://s3.example.com/bucket",
            "https://s3.example.com?a=b",
            "https://user:pass@s3.example.com",
            "https://s3 example.com"
        };
        for (String endpoint : invalids) {
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setEndpoint(endpoint);
            assertError(request, "endpoint", "invalidEndpoint");
        }
        String[] valids = {
            "http://127.0.0.1:9100",
            "https://s3.us-east-1.amazonaws.com/",
            " HTTPS://storage.example.com "
        };
        for (String endpoint : valids) {
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setEndpoint(endpoint);
            validator.validate(request, false);
        }
    }

    @Test
    public void publicBaseUrlRulesTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setPublicBaseUrl("cdn.example.com");
        assertError(request, "publicBaseUrl", "invalidUrl");

        request.setPublicBaseUrl("https://cdn.example.com/media#x");
        assertError(request, "publicBaseUrl", "invalidUrl");

        request.setPublicBaseUrl("https://cdn.example.com/media/");
        validator.validate(request, false);
    }

    @Test
    public void bucketNameRulesTest() {
        String[] invalids = {
            "ab",
            "Bucket",
            "-bucket",
            "bucket-",
            "bu..cket",
            "bu.-cket",
            "bu_cket",
            "192.168.1.1",
            "xn--bucket",
            "sthree-bucket",
            "bucket-s3alias",
            "bucket--ol-s3",
            repeat('a', 64)
        };
        for (String bucket : invalids) {
            assertFalse(AdminS3StorageSettingsValidator.isValidBucketName(bucket), bucket);
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setBucket(bucket);
            assertError(request, "bucket", "invalidBucketName");
        }
        String[] valids = {"ezy-media", "my.bucket.1", "abc", repeat('a', 63)};
        for (String bucket : valids) {
            assertTrue(AdminS3StorageSettingsValidator.isValidBucketName(bucket), bucket);
        }
    }

    @Test
    public void regionAndAccessKeyRulesTest() {
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setRegion("us east");
        assertError(request, "region", "invalid");

        request = newRequest();
        request.setRegion(repeat('a', 65));
        assertError(request, "region", "tooLong");

        request = newRequest();
        request.setAccessKey("access key");
        assertError(request, "accessKey", "invalid");

        request = newRequest();
        request.setAccessKey(repeat('k', 257));
        assertError(request, "accessKey", "tooLong");

        request = newRequest();
        request.setSecretKey(repeat('s', 513));
        assertError(request, "secretKey", "tooLong");
    }

    @Test
    public void prefixRulesTest() {
        String[] invalids = {"media/../x", "me dia", "media?", "media%"};
        for (String prefix : invalids) {
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setPrefix(prefix);
            assertError(request, "prefix", "invalidPrefix");
        }
        AdminSaveS3StorageSettingsRequest request = newRequest();
        request.setPrefix(repeat('p', 201));
        assertError(request, "prefix", "tooLong");

        String[] valids = {"/site/media/", "site", "a.b_c-d/e"};
        for (String prefix : valids) {
            request = newRequest();
            request.setPrefix(prefix);
            validator.validate(request, false);
        }
    }

    @Test
    public void presignExpirySecondsRangeTest() {
        String[] invalids = {"0", "-1", "1", "59", "604801", "abc", "1.5", "99999999999"};
        for (String value : invalids) {
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setPresignExpirySeconds(value);
            assertError(request, "presignExpirySeconds", "outOfRange");
        }
        String[] valids = {"60", " 3600 ", "604800"};
        for (String value : valids) {
            AdminSaveS3StorageSettingsRequest request = newRequest();
            request.setPresignExpirySeconds(value);
            validator.validate(request, false);
        }
    }

    public static AdminSaveS3StorageSettingsRequest newRequest() {
        AdminSaveS3StorageSettingsRequest request = new AdminSaveS3StorageSettingsRequest();
        request.setEndpoint("http://127.0.0.1:9100");
        request.setRegion("us-east-1");
        request.setBucket("ezy-media");
        request.setAccessKey("access");
        request.setSecretKey("secret-value");
        request.setPathStyle(true);
        request.setPrefix("site");
        request.setPresignExpirySeconds("600");
        request.setPublicBaseUrl("");
        return request;
    }

    private void assertError(
        AdminSaveS3StorageSettingsRequest request,
        String field,
        String code
    ) {
        assertEquals(validate(request, false).get(field), code, field);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> validate(
        AdminSaveS3StorageSettingsRequest request,
        boolean secretKeyStored
    ) {
        try {
            validator.validate(request, secretKeyStored);
        } catch (HttpBadRequestException e) {
            return (Map<String, Object>) e.getData();
        }
        fail("must throw HttpBadRequestException");
        return null;
    }

    private static String repeat(char ch, int length) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < length; ++i) {
            builder.append(ch);
        }
        return builder.toString();
    }
}
