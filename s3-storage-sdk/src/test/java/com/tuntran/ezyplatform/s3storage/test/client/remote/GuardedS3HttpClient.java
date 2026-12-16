package com.tuntran.ezyplatform.s3storage.test.client.remote;

import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3HttpClient;
import com.tuntran.ezyplatform.s3storage.client.S3Request;
import com.tuntran.ezyplatform.s3storage.client.S3Response;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.core.constant.HttpMethod;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public class GuardedS3HttpClient extends S3HttpClient {

    private final String runPrefix;
    private final Set<String> writtenKeys = Collections.synchronizedSet(new LinkedHashSet<>());
    private final Map<String, Integer> requestKinds =
        Collections.synchronizedMap(new TreeMap<>());
    private final List<String> refused = Collections.synchronizedList(new ArrayList<>());

    public GuardedS3HttpClient(
        HttpClient httpClient,
        S3Endpoint endpoint,
        S3Signer signer,
        String region,
        int connectTimeoutMillis,
        int readTimeoutMillis,
        String runPrefix
    ) {
        super(httpClient, endpoint, signer, region, connectTimeoutMillis, readTimeoutMillis);
        this.runPrefix = runPrefix;
    }

    @Override
    public S3Response execute(S3Request request) throws S3ErrorResponseException, IOException {
        check(request);
        return super.execute(request);
    }

    @Override
    public void download(String key, OutputStream outputStream)
        throws S3ErrorResponseException, IOException {
        check(new S3Request(HttpMethod.GET, key));
        super.download(key, outputStream);
    }

    public void track(String key) {
        requireInsidePrefix(key);
        writtenKeys.add(key);
    }

    public List<String> writtenKeys() {
        synchronized (writtenKeys) {
            return new ArrayList<>(writtenKeys);
        }
    }

    public Map<String, Integer> requestKinds() {
        synchronized (requestKinds) {
            return new TreeMap<>(requestKinds);
        }
    }

    public List<String> refusedRequests() {
        synchronized (refused) {
            return new ArrayList<>(refused);
        }
    }

    public static String classify(S3Request request) {
        String method = request.getMethod().name();
        Map<String, String> query = request.getQuery();
        if (request.getKey() != null) {
            return method + " object";
        }
        if (query.isEmpty()) {
            return method + " bucket";
        }
        if (query.containsKey("policy")) {
            return method + " bucket?policy";
        }
        if (query.containsKey("list-type")) {
            return method + " bucket?list-type";
        }
        if (query.containsKey("location")) {
            return method + " bucket?location";
        }
        return method + " bucket?" + String.join("&", query.keySet());
    }

    private void check(S3Request request) {
        String kind = classify(request);
        String key = request.getKey();
        boolean allowed;
        if (key != null) {
            allowed = isInsidePrefix(key);
        } else {
            switch (kind) {
                case "HEAD bucket":
                case "GET bucket?location":
                case "GET bucket?policy":
                case "PUT bucket?policy":
                case "DELETE bucket?policy":
                    allowed = true;
                    break;
                case "GET bucket?list-type":
                    allowed = isInsidePrefix(request.getQuery().get("prefix"));
                    break;
                default:
                    allowed = false;
            }
        }
        if (!allowed) {
            refused.add(kind);
            throw new IllegalStateException("request refused by the e2e guard: " + kind);
        }
        synchronized (requestKinds) {
            Integer count = requestKinds.get(kind);
            requestKinds.put(kind, count == null ? 1 : count + 1);
        }
        if (key != null && request.getMethod() == HttpMethod.PUT) {
            writtenKeys.add(key);
        }
    }

    private void requireInsidePrefix(String key) {
        if (!isInsidePrefix(key)) {
            throw new IllegalStateException("key is outside of the run prefix");
        }
    }

    private boolean isInsidePrefix(String key) {
        return key != null && key.startsWith(runPrefix + "/");
    }
}
