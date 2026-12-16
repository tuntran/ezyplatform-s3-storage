package com.tuntran.ezyplatform.s3storage.client;

import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import lombok.Getter;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

@Getter
public class S3Request {

    private final HttpMethod method;
    private final String key;
    private final Map<String, String> query = new LinkedHashMap<>();
    private final Map<String, String> headers = new LinkedHashMap<>();
    private byte[] bytes;
    private File file;
    private boolean checkErrorBody;
    private int timeoutMillis;

    public S3Request(HttpMethod method, String key) {
        this.method = method;
        this.key = key;
    }

    public S3Request query(String name, String value) {
        query.put(name, value == null ? "" : value);
        return this;
    }

    public S3Request header(String name, String value) {
        headers.put(name, value);
        return this;
    }

    public S3Request body(byte[] bytes) {
        this.bytes = bytes;
        return this;
    }

    public S3Request body(File file) {
        this.file = file;
        return this;
    }

    public S3Request checkErrorBody(boolean checkErrorBody) {
        this.checkErrorBody = checkErrorBody;
        return this;
    }

    public S3Request timeoutMillis(int timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
        return this;
    }

    public String queryString() {
        Map<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : query.entrySet()) {
            sorted.put(
                S3StorageUrls.encodeSegment(entry.getKey()),
                S3StorageUrls.encodeSegment(entry.getValue())
            );
        }
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return builder.toString();
    }
}
