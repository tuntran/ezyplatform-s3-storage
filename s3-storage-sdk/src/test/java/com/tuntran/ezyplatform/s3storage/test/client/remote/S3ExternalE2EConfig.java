package com.tuntran.ezyplatform.s3storage.test.client.remote;

import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class S3ExternalE2EConfig {

    public static final String ENV_PROFILE = "S3_E2E_PROFILE";
    public static final String ENV_FILE = "S3_E2E_ENV_FILE";
    public static final String PROFILE_R2 = "r2";
    public static final String PROFILE_CUSTOM = "custom";
    public static final String REQUIRED_BUCKET = "s3-storage-plugin-e2e";
    public static final String R2_REGION = "auto";

    public static final String R2_ACCOUNT_ID = "R2_ACCOUNT_ID";
    public static final String R2_BUCKET = "R2_BUCKET";
    public static final String R2_ACCESS_KEY_ID = "R2_ACCESS_KEY_ID";
    public static final String R2_SECRET_ACCESS_KEY = "R2_SECRET_ACCESS_KEY";

    public static final String CUSTOM_ENDPOINT = "S3_E2E_ENDPOINT";
    public static final String CUSTOM_REGION = "S3_E2E_REGION";
    public static final String CUSTOM_BUCKET = "S3_E2E_BUCKET";
    public static final String CUSTOM_ACCESS_KEY_ID = "S3_E2E_ACCESS_KEY_ID";
    public static final String CUSTOM_SECRET_ACCESS_KEY = "S3_E2E_SECRET_ACCESS_KEY";
    public static final String CUSTOM_PATH_STYLE = "S3_E2E_PATH_STYLE";

    private final String profile;
    private final String endpoint;
    private final String region;
    private final String bucket;
    private final String accessKey;
    private final String secretKey;
    private final boolean pathStyle;
    private final List<String> sensitiveValues;

    private S3ExternalE2EConfig(
        String profile,
        String endpoint,
        String region,
        String bucket,
        String accessKey,
        String secretKey,
        boolean pathStyle,
        List<String> sensitiveValues
    ) {
        this.profile = profile;
        this.endpoint = endpoint;
        this.region = region;
        this.bucket = bucket;
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.pathStyle = pathStyle;
        this.sensitiveValues = Collections.unmodifiableList(sensitiveValues);
    }

    public static boolean isRequested(Map<String, String> environment) {
        return !isBlank(environment.get(ENV_PROFILE));
    }

    public static S3ExternalE2EConfig load(Map<String, String> environment) {
        String profile = environment.get(ENV_PROFILE);
        String path = environment.get(ENV_FILE);
        Map<String, String> values = new LinkedHashMap<>(environment);
        if (!isBlank(path)) {
            values.putAll(parseEnvFile(path));
        }
        return from(profile, values);
    }

    public static S3ExternalE2EConfig from(String profile, Map<String, String> values) {
        List<String> missing = new ArrayList<>();
        String endpoint;
        String region;
        String bucket;
        String accessKey;
        String secretKey;
        boolean pathStyle = true;
        List<String> sensitive = new ArrayList<>();
        if (PROFILE_R2.equals(profile)) {
            String accountId = required(values, R2_ACCOUNT_ID, missing);
            bucket = required(values, R2_BUCKET, missing);
            accessKey = required(values, R2_ACCESS_KEY_ID, missing);
            secretKey = required(values, R2_SECRET_ACCESS_KEY, missing);
            region = R2_REGION;
            endpoint = accountId == null
                ? null
                : "https://" + accountId + ".r2.cloudflarestorage.com";
            addSensitive(sensitive, accountId);
        } else if (PROFILE_CUSTOM.equals(profile)) {
            endpoint = required(values, CUSTOM_ENDPOINT, missing);
            region = required(values, CUSTOM_REGION, missing);
            bucket = required(values, CUSTOM_BUCKET, missing);
            accessKey = required(values, CUSTOM_ACCESS_KEY_ID, missing);
            secretKey = required(values, CUSTOM_SECRET_ACCESS_KEY, missing);
            String style = values.get(CUSTOM_PATH_STYLE);
            pathStyle = isBlank(style) || !"false".equalsIgnoreCase(style.trim());
        } else {
            throw new IllegalStateException(
                ENV_PROFILE + " must be " + PROFILE_R2 + " or " + PROFILE_CUSTOM
            );
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("missing variables: " + String.join(", ", missing));
        }
        if (!REQUIRED_BUCKET.equals(bucket)) {
            throw new IllegalStateException(
                "bucket variable must be exactly " + REQUIRED_BUCKET + ", nothing was sent"
            );
        }
        addSensitive(sensitive, secretKey);
        addSensitive(sensitive, accessKey);
        return new S3ExternalE2EConfig(
            profile,
            endpoint,
            region,
            bucket,
            accessKey,
            secretKey,
            pathStyle,
            sensitive
        );
    }

    public static Map<String, String> parseEnvFile(String path) {
        List<String> lines;
        try {
            lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("can not read the env file", e);
        }
        Map<String, String> answer = new LinkedHashMap<>();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int index = line.indexOf('=');
            if (index <= 0) {
                continue;
            }
            String name = line.substring(0, index).trim();
            if (name.startsWith("export ")) {
                name = name.substring("export ".length()).trim();
            }
            answer.put(name, unquote(line.substring(index + 1).trim()));
        }
        return answer;
    }

    public S3StorageSettings toSettings(String prefix) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint(endpoint);
        settings.setRegion(region);
        settings.setBucket(bucket);
        settings.setAccessKey(accessKey);
        settings.setSecretKey(secretKey);
        settings.setPathStyle(pathStyle);
        settings.setPrefix(prefix);
        settings.setPresignExpirySeconds(300);
        return settings;
    }

    public String getProfile() {
        return profile;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getRegion() {
        return region;
    }

    public String getBucket() {
        return bucket;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public boolean isPathStyle() {
        return pathStyle;
    }

    public boolean isR2() {
        return PROFILE_R2.equals(profile);
    }

    public List<String> getSensitiveValues() {
        return sensitiveValues;
    }

    private static String required(
        Map<String, String> values,
        String name,
        List<String> missing
    ) {
        String value = values.get(name);
        if (isBlank(value)) {
            missing.add(name);
            return null;
        }
        return value.trim();
    }

    private static void addSensitive(List<String> sensitive, String value) {
        if (!isBlank(value)) {
            sensitive.add(value);
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' || first == '\'') && first == last) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
