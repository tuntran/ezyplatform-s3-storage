package com.tuntran.ezyplatform.s3storage.client;

import com.tuntran.ezyplatform.s3storage.client.S3StoragePublicReadMemo.Outcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.UUID;

import static com.tuntran.ezyplatform.s3storage.client.S3StorageClient.HEADER_CACHE_CONTROL;
import static com.tuntran.ezyplatform.s3storage.client.S3StorageClient.HEADER_CONTENT_TYPE;
import static com.tuntran.ezyplatform.s3storage.client.S3StorageClient.MAX_PROBE_BODY_LENGTH;
import static com.tuntran.ezyplatform.s3storage.constant.S3StorageConstants.PROBE_OBJECT_NAME_PREFIX;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

final class S3ClientUtils {

    private static final int TOO_MANY_REQUESTS = 429;
    private static final Logger LOGGER = LoggerFactory.getLogger(S3ClientUtils.class);

    private S3ClientUtils() {}

    static String describe(Exception e) {
        if (e instanceof S3ErrorResponseException) {
            S3ErrorResponseException error = (S3ErrorResponseException) e;
            return error.getCode() + ": " + error.getMessage();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    static Outcome anonymousRead(String url, byte[] expected, int timeoutMillis) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(timeoutMillis);
            connection.setReadTimeout(timeoutMillis);
            connection.setUseCaches(false);
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_OK) {
                try (InputStream inputStream = connection.getInputStream()) {
                    return Arrays.equals(expected, readAtMost(inputStream))
                        ? Outcome.READABLE
                        : Outcome.DENIED;
                }
            }
            if (status == TOO_MANY_REQUESTS || status >= HttpURLConnection.HTTP_INTERNAL_ERROR) {
                LOGGER.info("anonymous get: {} status: {}", url, status);
                return Outcome.UNKNOWN;
            }
            return Outcome.DENIED;
        } catch (IOException e) {
            LOGGER.info("anonymous get: {} error: {}", url, e.getMessage());
            return Outcome.UNKNOWN;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    static byte[] readAtMost(InputStream inputStream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] buffer = new byte[256];
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, read);
            if (outputStream.size() > MAX_PROBE_BODY_LENGTH) {
                break;
            }
        }
        return outputStream.toByteArray();
    }

    static S3Request withHeaders(
        S3Request request,
        String contentType,
        String cacheControl
    ) {
        if (!isBlank(contentType)) {
            request.header(HEADER_CONTENT_TYPE, contentType);
        }
        if (!isBlank(cacheControl)) {
            request.header(HEADER_CACHE_CONTROL, cacheControl);
        }
        return request;
    }

    static String unquote(String etag) {
        if (etag == null) {
            return null;
        }
        String answer = etag.trim();
        if (answer.length() >= 2 && answer.startsWith("\"") && answer.endsWith("\"")) {
            return answer.substring(1, answer.length() - 1);
        }
        return answer;
    }

    static String newProbeName() {
        return PROBE_OBJECT_NAME_PREFIX + UUID.randomUUID() + ".txt";
    }
}
