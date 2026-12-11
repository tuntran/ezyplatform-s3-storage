package com.tuntran.ezyplatform.s3storage.client;

import lombok.Getter;

import java.util.Map;
import java.util.TreeMap;

@Getter
public class S3Response {

    private final int status;
    private final Map<String, String> headers;
    private final String body;

    public S3Response(int status, Map<String, String> headers, String body) {
        this.status = status;
        this.headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null) {
                    this.headers.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.body = body;
    }

    public String getHeader(String name) {
        return headers.get(name);
    }
}
