package com.tuntran.ezyplatform.s3storage.util;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PRIVATE_FOLDER;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_FOLDER;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public final class S3StorageObjectKeys {

    public static final int VERSION_SUFFIX_LENGTH = 8;
    private static final DateTimeFormatter VERSION_TIME_FORMATTER =
        DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private S3StorageObjectKeys() {}

    public static String newVersion() {
        return newVersion(
            LocalDateTime.now(ZoneOffset.UTC),
            UUID.randomUUID().toString().replace("-", "")
        );
    }

    public static String newVersion(LocalDateTime time, String randomText) {
        String suffix = randomText.length() > VERSION_SUFFIX_LENGTH
            ? randomText.substring(0, VERSION_SUFFIX_LENGTH)
            : randomText;
        return VERSION_TIME_FORMATTER.format(time) + "-" + suffix;
    }

    public static boolean isPublicKey(String prefix, String key) {
        return key != null && key.startsWith(publicKeyPrefix(prefix));
    }

    public static boolean isPrivateKey(String prefix, String key) {
        return isUnderVisibility(prefix, key, false);
    }

    public static boolean isUnderVisibility(String prefix, String key, boolean publicMedia) {
        return key != null && key.startsWith(visibilityPrefix(prefix, publicMedia) + "/");
    }

    public static String moveKey(
        String prefix,
        String key,
        boolean publicMedia,
        String mediaFolder,
        String newVersion
    ) {
        if (getVisibilityOrNull(prefix, key) != null) {
            return changeVisibility(prefix, key, publicMedia, newVersion);
        }
        return buildObjectKey(
            prefix,
            publicMedia,
            mediaFolder,
            newVersion,
            getFileName(key)
        );
    }

    public static String getParentPath(String key) {
        int index = key.lastIndexOf('/');
        return index < 0 ? "" : key.substring(0, index);
    }

    public static String getFileName(String key) {
        return key.substring(key.lastIndexOf('/') + 1);
    }

    public static Boolean getVisibilityOrNull(String prefix, String key) {
        if (key == null) {
            return null;
        }
        if (key.startsWith(publicKeyPrefix(prefix))) {
            return Boolean.TRUE;
        }
        if (key.startsWith(visibilityPrefix(prefix, false) + "/")) {
            return Boolean.FALSE;
        }
        return null;
    }

    public static String getVersion(String key) {
        String[] segments = key.split("/");
        if (segments.length < 2) {
            throw new IllegalArgumentException("key has no version segment: " + key);
        }
        return segments[segments.length - 2];
    }

    public static String changeVisibility(
        String prefix,
        String key,
        boolean publicMedia,
        String newVersion
    ) {
        Boolean visibility = getVisibilityOrNull(prefix, key);
        if (visibility == null) {
            throw new IllegalArgumentException(
                "key is not under prefix: " + prefix + ", key: " + key
            );
        }
        String relativeKey = key.substring(
            visibilityPrefix(prefix, visibility).length() + 1
        );
        String[] segments = relativeKey.split("/");
        if (segments.length < 2) {
            throw new IllegalArgumentException("key has no version segment: " + key);
        }
        segments[segments.length - 2] = requireSegment("version", newVersion);
        return join(
            visibilityPrefix(prefix, publicMedia),
            String.join("/", segments)
        );
    }

    public static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        List<String> segments = new ArrayList<>();
        for (String segment : path.replace('\\', '/').split("/")) {
            String trimmed = segment.trim();
            if (trimmed.isEmpty() || ".".equals(trimmed)) {
                continue;
            }
            if ("..".equals(trimmed)) {
                throw new IllegalArgumentException(
                    "path must not contain '..': " + path
                );
            }
            segments.add(trimmed);
        }
        return String.join("/", segments);
    }

    public static String buildObjectKey(
        String prefix,
        boolean publicMedia,
        String mediaFolder,
        String version,
        String mediaName
    ) {
        return join(
            visibilityPrefix(prefix, publicMedia),
            normalizePath(mediaFolder),
            requireSegment("version", version),
            requireSegment("mediaName", mediaName)
        );
    }

    public static String visibilityPrefix(String prefix, boolean publicMedia) {
        return join(
            normalizePath(prefix),
            publicMedia ? PUBLIC_FOLDER : PRIVATE_FOLDER
        );
    }

    public static String publicKeyPrefix(String prefix) {
        return visibilityPrefix(prefix, true) + "/";
    }

    public static String join(String... parts) {
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (isBlank(part)) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('/');
            }
            builder.append(part);
        }
        return builder.toString();
    }

    private static String requireSegment(String name, String value) {
        if (isBlank(value)) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        String trimmed = value.trim();
        if (trimmed.contains("/")
            || trimmed.contains("\\")
            || ".".equals(trimmed)
            || "..".equals(trimmed)
        ) {
            throw new IllegalArgumentException(
                name + " must be a single path segment: " + value
            );
        }
        return trimmed;
    }
}
