package com.tuntran.ezyplatform.s3storage.admin.util;

import com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import io.minio.errors.ErrorResponseException;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_ACCESS_DENIED;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_BUCKET_NOT_FOUND;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_FAILED;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_INVALID_CREDENTIALS;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_INVALID_SETTINGS;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_NOT_SUPPORTED;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_S3_ERROR;
import static com.tuntran.ezyplatform.s3storage.admin.model.S3StorageFailure.REASON_UNREACHABLE;

public final class AdminS3StorageFailures {

    public static final String BUCKET_NOT_FOUND_MESSAGE_PREFIX = "bucket not found";
    public static final int MAX_DETAIL_LENGTH = 64;

    private static final Set<String> INVALID_CREDENTIALS_CODES = Collections.unmodifiableSet(
        new HashSet<>(
            Arrays.asList(
                "InvalidAccessKeyId",
                "SignatureDoesNotMatch",
                "InvalidToken",
                "ExpiredToken"
            )
        )
    );
    private static final Set<String> ACCESS_DENIED_CODES = Collections.unmodifiableSet(
        new HashSet<>(
            Arrays.asList(
                "AccessDenied",
                "AllAccessDisabled"
            )
        )
    );

    private AdminS3StorageFailures() {}

    public static S3StorageFailure of(Throwable error) {
        Map<Throwable, Boolean> visited = new IdentityHashMap<>();
        boolean invalidSettings = false;
        Throwable ioError = null;
        for (Throwable it = error; it != null && !visited.containsKey(it); it = it.getCause()) {
            visited.put(it, Boolean.TRUE);
            if (it instanceof S3ErrorResponseException) {
                return ofErrorCode(((S3ErrorResponseException) it).getCode());
            }
            if (it instanceof ErrorResponseException) {
                return ofErrorCode(errorCodeOf((ErrorResponseException) it));
            }
            if (it instanceof S3StorageException
                && it.getCause() == null
                && startsWith(it.getMessage(), BUCKET_NOT_FOUND_MESSAGE_PREFIX)
            ) {
                return new S3StorageFailure(REASON_BUCKET_NOT_FOUND, null);
            }
            if (it instanceof IllegalArgumentException) {
                invalidSettings = true;
            }
            if (it instanceof IOException && ioError == null) {
                ioError = it;
            }
        }
        if (ioError != null) {
            return new S3StorageFailure(REASON_UNREACHABLE, ioError.getClass().getSimpleName());
        }
        if (invalidSettings) {
            return new S3StorageFailure(REASON_INVALID_SETTINGS, null);
        }
        return new S3StorageFailure(
            REASON_FAILED,
            error == null ? null : error.getClass().getSimpleName()
        );
    }

    public static S3StorageFailure ofErrorCode(String code) {
        String detail = sanitizeCode(code);
        if (detail == null) {
            return new S3StorageFailure(REASON_S3_ERROR, null);
        }
        if (INVALID_CREDENTIALS_CODES.contains(detail)) {
            return new S3StorageFailure(REASON_INVALID_CREDENTIALS, detail);
        }
        if (ACCESS_DENIED_CODES.contains(detail)) {
            return new S3StorageFailure(REASON_ACCESS_DENIED, detail);
        }
        if ("NotImplemented".equals(detail)) {
            return new S3StorageFailure(REASON_NOT_SUPPORTED, detail);
        }
        if ("NoSuchBucket".equals(detail)) {
            return new S3StorageFailure(REASON_BUCKET_NOT_FOUND, detail);
        }
        return new S3StorageFailure(REASON_S3_ERROR, detail);
    }

    private static String errorCodeOf(ErrorResponseException error) {
        return error.errorResponse() == null ? null : error.errorResponse().code();
    }

    private static String sanitizeCode(String code) {
        if (code == null) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < code.length() && builder.length() < MAX_DETAIL_LENGTH; ++i) {
            char ch = code.charAt(i);
            if ((ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9')
                || ch == '.'
                || ch == '_'
                || ch == '-'
            ) {
                builder.append(ch);
            }
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    private static boolean startsWith(String value, String prefix) {
        return value != null && value.startsWith(prefix);
    }
}
