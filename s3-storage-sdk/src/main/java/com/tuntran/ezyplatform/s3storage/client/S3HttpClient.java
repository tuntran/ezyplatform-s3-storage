package com.tuntran.ezyplatform.s3storage.client;

import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.client.request.DownloadRequest;
import com.tvd12.ezyhttp.client.request.RequestEntity;
import com.tvd12.ezyhttp.client.request.UploadRequest;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.data.MultiValueMap;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.core.response.ResponseEntity;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class S3HttpClient {

    public static final String DEFAULT_REGION = "us-east-1";
    public static final String HEADER_BUCKET_REGION = "x-amz-bucket-region";
    public static final int REGION_LOOKUP_TIMEOUT_MILLIS = 3000;
    public static final long REGION_LOOKUP_RETRY_MILLIS = 10000L;

    private final HttpClient httpClient;
    private final S3Endpoint endpoint;
    private final S3Signer signer;
    private final String configuredRegion;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final Object regionLock = new Object();
    private volatile String detectedRegion;
    private long regionLookupFailedAt;
    private String regionLookupFailure;

    public S3HttpClient(
        HttpClient httpClient,
        S3Endpoint endpoint,
        S3Signer signer,
        String region,
        int connectTimeoutMillis,
        int readTimeoutMillis
    ) {
        this.httpClient = httpClient;
        this.endpoint = endpoint;
        this.signer = signer;
        this.configuredRegion = region == null ? "" : region.trim();
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.readTimeoutMillis = readTimeoutMillis;
    }

    public S3Response execute(S3Request request) throws S3ErrorResponseException, IOException {
        return send(request, resolveRegion());
    }

    public void download(String key, OutputStream outputStream)
        throws S3ErrorResponseException, IOException {
        S3Request request = new S3Request(HttpMethod.GET, key);
        Map<String, String> headers = signedHeaders(
            request,
            S3Signer.EMPTY_SHA256,
            resolveRegion()
        );
        DownloadRequest downloadRequest = new DownloadRequest(
            endpoint.url(key, request.queryString())
        )
            .setHeaders(toMultiValueMap(headers))
            .setConnectTimeout(connectTimeoutMillis)
            .setReadTimeout(readTimeoutMillis);
        try {
            httpClient.download(downloadRequest, outputStream);
        } catch (HttpRequestException e) {
            Object data = e.getData();
            throw newError(e.getCode(), data == null ? null : data.toString(), null, key, request);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    public S3Endpoint getEndpoint() {
        return endpoint;
    }

    public String presign(HttpMethod method, String key, Date now, int expirySeconds)
        throws IOException {
        return signer.presign(
            method.name(),
            endpoint.hostHeader(),
            endpoint.canonicalUri(key),
            null,
            resolveRegion(),
            now,
            expirySeconds
        );
    }

    public String resolveRegion() throws IOException {
        if (!isBlank(configuredRegion)) {
            return configuredRegion;
        }
        String answer = detectedRegion;
        if (answer != null) {
            return answer;
        }
        synchronized (regionLock) {
            answer = detectedRegion;
            if (answer != null) {
                return answer;
            }
            long now = System.currentTimeMillis();
            if (regionLookupFailure != null
                && now - regionLookupFailedAt < REGION_LOOKUP_RETRY_MILLIS) {
                throw new IOException(
                    "can not look up region of bucket just now: " + regionLookupFailure
                );
            }
            try {
                answer = lookupRegion();
            } catch (IOException e) {
                regionLookupFailedAt = now;
                regionLookupFailure = e.getMessage();
                throw e;
            }
            regionLookupFailure = null;
            detectedRegion = answer;
            return answer;
        }
    }

    private String lookupRegion() throws IOException {
        try {
            S3Response response = send(
                new S3Request(HttpMethod.GET, null)
                    .query("location", "")
                    .timeoutMillis(REGION_LOOKUP_TIMEOUT_MILLIS),
                DEFAULT_REGION
            );
            String location = S3Xml.parseLocationConstraint(response.getBody());
            if (isBlank(location)) {
                return DEFAULT_REGION;
            }
            return "EU".equals(location) ? "eu-west-1" : location;
        } catch (S3ErrorResponseException e) {
            return DEFAULT_REGION;
        }
    }

    private S3Response send(S3Request request, String region)
        throws S3ErrorResponseException, IOException {
        byte[] bytes = request.getBytes();
        File file = request.getFile();
        String payloadHash;
        if (bytes != null) {
            payloadHash = S3Signer.sha256Hex(bytes);
        } else if (file != null) {
            payloadHash = S3Signer.sha256Hex(file);
        } else {
            payloadHash = S3Signer.EMPTY_SHA256;
        }
        Map<String, String> headers = signedHeaders(request, payloadHash, region);
        String url = endpoint.url(request.getKey(), request.queryString());
        ResponseEntity entity = sendToServer(request, url, headers);
        Object body = entity.getBody();
        S3Response response = new S3Response(
            entity.getStatus(),
            toHeaderMap(entity.getHeaders()),
            body == null ? null : body.toString()
        );
        if (response.getStatus() >= 300) {
            throw newError(
                response.getStatus(),
                response.getBody(),
                response.getHeader(HEADER_BUCKET_REGION),
                request.getKey(),
                request
            );
        }
        if (request.isCheckErrorBody() && S3Xml.isError(response.getBody())) {
            throw newError(
                response.getStatus(),
                response.getBody(),
                response.getHeader(HEADER_BUCKET_REGION),
                request.getKey(),
                request
            );
        }
        return response;
    }

    private ResponseEntity sendToServer(
        S3Request request,
        String url,
        Map<String, String> headers
    ) throws IOException {
        int timeout = request.getTimeoutMillis();
        int connectTimeout = timeout > 0 ? timeout : connectTimeoutMillis;
        int readTimeout = timeout > 0 ? timeout : readTimeoutMillis;
        try {
            if (request.getMethod() == HttpMethod.PUT) {
                return httpClient.upload(
                    newUploadRequest(request, url, headers, connectTimeout, readTimeout)
                );
            }
            return httpClient.request(
                request.getMethod(),
                url,
                RequestEntity.builder().headers(headers).build(),
                new StringResponseTypes(),
                connectTimeout,
                readTimeout
            );
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private UploadRequest newUploadRequest(
        S3Request request,
        String url,
        Map<String, String> headers,
        int connectTimeout,
        int readTimeout
    ) {
        UploadRequest uploadRequest = new UploadRequest()
            .setURL(url)
            .setMethod(HttpMethod.PUT)
            .setMultipart(false)
            .setHeaders(toMultiValueMap(headers))
            .setConnectTimeout(connectTimeout)
            .setReadTimeout(readTimeout)
            .setResponseType(String.class);
        if (request.getFile() != null) {
            return uploadRequest
                .setFilePath(request.getFile().getAbsolutePath())
                .setContentLength(request.getFile().length());
        }
        byte[] bytes = request.getBytes() == null ? new byte[0] : request.getBytes();
        return uploadRequest
            .setInputStream(new ByteArrayInputStream(bytes))
            .setContentLength(bytes.length);
    }

    private Map<String, String> signedHeaders(
        S3Request request,
        String payloadHash,
        String region
    ) {
        Map<String, String> headers = new LinkedHashMap<>(request.getHeaders());
        Map<String, String> signed = signer.signHeaders(
            request.getMethod().name(),
            endpoint.hostHeader(),
            endpoint.canonicalUri(request.getKey()),
            request.getQuery(),
            request.getHeaders(),
            payloadHash,
            region,
            new Date()
        );
        headers.putAll(signed);
        return headers;
    }

    private S3ErrorResponseException newError(
        int status,
        String body,
        String bucketRegion,
        String key,
        S3Request request
    ) {
        Map<String, String> fields = S3Xml.parseError(body);
        String code;
        String message;
        String requestId = null;
        String resource = null;
        if (fields != null && !isBlank(fields.get("Code"))) {
            code = fields.get("Code");
            message = fields.get("Message");
            requestId = fields.get("RequestId");
            resource = fields.get("Resource");
        } else {
            code = codeOf(status, key, request);
            message = "http status " + status;
        }
        if (isBlank(message)) {
            message = code;
        }
        if (!isBlank(bucketRegion)) {
            message = message + " (bucket region: " + bucketRegion + ")";
        }
        return new S3ErrorResponseException(
            status,
            code,
            message,
            requestId,
            resource,
            bucketRegion
        );
    }

    private static String codeOf(int status, String key, S3Request request) {
        switch (status) {
            case 301:
                return "PermanentRedirect";
            case 307:
                return "Redirect";
            case 400:
                return "BadRequest";
            case 403:
                return "AccessDenied";
            case 404:
                if (key != null) {
                    return "NoSuchKey";
                }
                return request.getQuery().containsKey("policy")
                    ? "NoSuchBucketPolicy"
                    : "NoSuchBucket";
            case 405:
                return "MethodNotAllowed";
            case 409:
                return "Conflict";
            case 501:
                return "NotImplemented";
            default:
                return "UnknownError";
        }
    }

    private static MultiValueMap toMultiValueMap(Map<String, String> headers) {
        MultiValueMap.Builder builder = MultiValueMap.builder();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            builder.setValue(entry.getKey(), entry.getValue());
        }
        return builder.build();
    }

    private static Map<String, String> toHeaderMap(MultiValueMap headers) {
        Map<String, String> answer = new HashMap<>();
        if (headers == null) {
            return answer;
        }
        for (String name : headers.keySets()) {
            if (name != null) {
                answer.put(name, headers.getValue(name));
            }
        }
        return answer;
    }

    private static class StringResponseTypes extends HashMap<Integer, Class<?>> {
        private static final long serialVersionUID = 4152894633705462971L;

        @Override
        public Class<?> get(Object key) {
            return String.class;
        }

        @Override
        public boolean containsKey(Object key) {
            return true;
        }
    }
}
