package com.tuntran.ezyplatform.s3storage.admin.validator;

import com.tuntran.ezyplatform.s3storage.admin.request.AdminSaveS3StorageSettingsRequest;
import com.tuntran.ezyplatform.s3storage.util.S3StorageObjectKeys;
import com.tvd12.ezyfox.bean.annotation.EzySingleton;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MAX_PRESIGN_EXPIRY_SECONDS;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.MIN_PRESIGN_EXPIRY_SECONDS;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@EzySingleton
public class AdminS3StorageSettingsValidator {

    public static final String ERROR_REQUIRED = "required";
    public static final String ERROR_INVALID = "invalid";
    public static final String ERROR_TOO_LONG = "tooLong";
    public static final String ERROR_INVALID_ENDPOINT = "invalidEndpoint";
    public static final String ERROR_INVALID_URL = "invalidUrl";
    public static final String ERROR_INVALID_BUCKET_NAME = "invalidBucketName";
    public static final String ERROR_INVALID_PREFIX = "invalidPrefix";
    public static final String ERROR_OUT_OF_RANGE = "outOfRange";

    public static final int MAX_URL_LENGTH = 512;
    public static final int MAX_REGION_LENGTH = 64;
    public static final int MIN_BUCKET_LENGTH = 3;
    public static final int MAX_BUCKET_LENGTH = 63;
    public static final int MAX_ACCESS_KEY_LENGTH = 256;
    public static final int MAX_SECRET_KEY_LENGTH = 512;
    public static final int MAX_PREFIX_LENGTH = 200;

    private static final Pattern REGION_PATTERN = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern BUCKET_PATTERN = Pattern.compile("[a-z0-9][a-z0-9.-]*[a-z0-9]");
    private static final Pattern IP_ADDRESS_PATTERN = Pattern.compile("\\d+\\.\\d+\\.\\d+\\.\\d+");
    private static final Pattern PREFIX_PATTERN = Pattern.compile("[A-Za-z0-9._/-]*");
    private static final Pattern DIGITS_PATTERN = Pattern.compile("\\d{1,9}");

    public void validate(
        AdminSaveS3StorageSettingsRequest request,
        boolean secretKeyStored
    ) {
        Map<String, String> errors = new HashMap<>();
        validateEndpoint(request.getEndpoint(), errors);
        validateRegion(request.getRegion(), errors);
        validateBucket(request.getBucket(), errors);
        validateAccessKey(request.getAccessKey(), errors);
        validateSecretKey(request.getSecretKey(), secretKeyStored, errors);
        validatePrefix(request.getPrefix(), errors);
        validatePresignExpirySeconds(request.getPresignExpirySeconds(), errors);
        validatePublicBaseUrl(request.getPublicBaseUrl(), errors);
        if (!errors.isEmpty()) {
            throw new HttpBadRequestException(errors);
        }
    }

    private static void validateEndpoint(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            errors.put("endpoint", ERROR_REQUIRED);
        } else if (value.trim().length() > MAX_URL_LENGTH) {
            errors.put("endpoint", ERROR_TOO_LONG);
        } else {
            URI uri = parseHttpUri(value);
            if (uri == null || !isBlank(uri.getRawPath()) && !"/".equals(uri.getRawPath())) {
                errors.put("endpoint", ERROR_INVALID_ENDPOINT);
            }
        }
    }

    private static void validateRegion(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            return;
        }
        String region = value.trim();
        if (region.length() > MAX_REGION_LENGTH) {
            errors.put("region", ERROR_TOO_LONG);
        } else if (!REGION_PATTERN.matcher(region).matches()) {
            errors.put("region", ERROR_INVALID);
        }
    }

    private static void validateBucket(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            errors.put("bucket", ERROR_REQUIRED);
        } else if (!isValidBucketName(value.trim())) {
            errors.put("bucket", ERROR_INVALID_BUCKET_NAME);
        }
    }

    public static boolean isValidBucketName(String bucket) {
        return bucket.length() >= MIN_BUCKET_LENGTH
            && bucket.length() <= MAX_BUCKET_LENGTH
            && BUCKET_PATTERN.matcher(bucket).matches()
            && !bucket.contains("..")
            && !bucket.contains(".-")
            && !bucket.contains("-.")
            && !IP_ADDRESS_PATTERN.matcher(bucket).matches()
            && !bucket.startsWith("xn--")
            && !bucket.startsWith("sthree-")
            && !bucket.endsWith("-s3alias")
            && !bucket.endsWith("--ol-s3");
    }

    private static void validateAccessKey(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            errors.put("accessKey", ERROR_REQUIRED);
            return;
        }
        String accessKey = value.trim();
        if (accessKey.length() > MAX_ACCESS_KEY_LENGTH) {
            errors.put("accessKey", ERROR_TOO_LONG);
        } else if (containsWhitespace(accessKey)) {
            errors.put("accessKey", ERROR_INVALID);
        }
    }

    private static void validateSecretKey(
        String value,
        boolean secretKeyStored,
        Map<String, String> errors
    ) {
        if (isBlank(value)) {
            if (!secretKeyStored) {
                errors.put("secretKey", ERROR_REQUIRED);
            }
        } else if (value.length() > MAX_SECRET_KEY_LENGTH) {
            errors.put("secretKey", ERROR_TOO_LONG);
        }
    }

    private static void validatePrefix(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            return;
        }
        String prefix = value.trim();
        if (prefix.length() > MAX_PREFIX_LENGTH) {
            errors.put("prefix", ERROR_TOO_LONG);
            return;
        }
        if (!PREFIX_PATTERN.matcher(prefix).matches()) {
            errors.put("prefix", ERROR_INVALID_PREFIX);
            return;
        }
        try {
            S3StorageObjectKeys.normalizePath(prefix);
        } catch (IllegalArgumentException e) {
            errors.put("prefix", ERROR_INVALID_PREFIX);
        }
    }

    private static void validatePresignExpirySeconds(
        String value,
        Map<String, String> errors
    ) {
        if (isBlank(value)) {
            errors.put("presignExpirySeconds", ERROR_REQUIRED);
            return;
        }
        String text = value.trim();
        if (!DIGITS_PATTERN.matcher(text).matches()) {
            errors.put("presignExpirySeconds", ERROR_OUT_OF_RANGE);
            return;
        }
        int seconds = Integer.parseInt(text);
        if (seconds < MIN_PRESIGN_EXPIRY_SECONDS || seconds > MAX_PRESIGN_EXPIRY_SECONDS) {
            errors.put("presignExpirySeconds", ERROR_OUT_OF_RANGE);
        }
    }

    private static void validatePublicBaseUrl(String value, Map<String, String> errors) {
        if (isBlank(value)) {
            return;
        }
        if (value.trim().length() > MAX_URL_LENGTH) {
            errors.put("publicBaseUrl", ERROR_TOO_LONG);
        } else if (parseHttpUri(value) == null) {
            errors.put("publicBaseUrl", ERROR_INVALID_URL);
        }
    }

    private static URI parseHttpUri(String value) {
        String text = value.trim();
        if (containsWhitespace(text)) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = uri.getScheme();
        boolean http = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
        if (!http
            || isBlank(uri.getHost())
            || uri.getRawUserInfo() != null
            || uri.getRawQuery() != null
            || uri.getRawFragment() != null
        ) {
            return null;
        }
        return uri;
    }

    private static boolean containsWhitespace(String value) {
        for (int i = 0; i < value.length(); ++i) {
            if (Character.isWhitespace(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
