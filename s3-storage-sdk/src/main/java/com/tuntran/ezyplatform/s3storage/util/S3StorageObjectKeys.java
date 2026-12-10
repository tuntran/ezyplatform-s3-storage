package com.tuntran.ezyplatform.s3storage.util;

import java.util.ArrayList;
import java.util.List;

import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PRIVATE_FOLDER;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PUBLIC_FOLDER;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public final class S3StorageObjectKeys {

    private S3StorageObjectKeys() {}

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
