package com.tuntran.ezyplatform.s3storage.client;

import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import lombok.Getter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public class S3Signer {

    public static final String EMPTY_SHA256 =
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    public static final String UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD";
    public static final String ALGORITHM = "AWS4-HMAC-SHA256";

    private static final String DEFAULT_SERVICE = "s3";
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final DateTimeFormatter DATE_TIME_FORMAT =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_FORMAT =
        DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final String accessKey;
    private final String secretKey;
    private final String service;

    public S3Signer(String accessKey, String secretKey) {
        this(accessKey, secretKey, DEFAULT_SERVICE);
    }

    public S3Signer(String accessKey, String secretKey, String service) {
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.service = service;
    }

    public Map<String, String> signHeaders(
        String method,
        String host,
        String canonicalUri,
        Map<String, String> query,
        Map<String, String> headers,
        String payloadHash,
        String region,
        Date now
    ) {
        Map<String, String> toSign = new LinkedHashMap<>();
        if (headers != null) {
            toSign.putAll(headers);
        }
        toSign.put("host", host);
        toSign.put("x-amz-content-sha256", payloadHash);
        SignResult result = sign(
            method,
            canonicalUri,
            query,
            toSign,
            payloadHash,
            region,
            now
        );
        Map<String, String> answer = new LinkedHashMap<>();
        answer.put("x-amz-date", result.getAmzDate());
        answer.put("x-amz-content-sha256", payloadHash);
        answer.put("Authorization", result.getAuthorization());
        return answer;
    }

    public SignResult sign(
        String method,
        String canonicalUri,
        Map<String, String> query,
        Map<String, String> headers,
        String payloadHash,
        String region,
        Date now
    ) {
        String amzDate = DATE_TIME_FORMAT.format(now.toInstant());
        Map<String, String> toSign = new LinkedHashMap<>(headers);
        toSign.put("x-amz-date", amzDate);
        Map<String, String> canonicalHeaders = canonicalizeHeaders(toSign);
        String signedHeaders = String.join(";", canonicalHeaders.keySet());
        String canonicalRequest = canonicalRequest(
            method,
            canonicalUri,
            canonicalQuery(query),
            canonicalHeaders,
            signedHeaders,
            payloadHash
        );
        String scope = scope(now, region);
        String stringToSign = stringToSign(amzDate, scope, canonicalRequest);
        String signature = signature(now, region, stringToSign);
        String authorization = ALGORITHM
            + " Credential=" + accessKey + "/" + scope
            + ", SignedHeaders=" + signedHeaders
            + ", Signature=" + signature;
        return new SignResult(
            amzDate,
            canonicalRequest,
            stringToSign,
            signature,
            signedHeaders,
            authorization,
            null
        );
    }

    public String presign(
        String method,
        String host,
        String canonicalUri,
        Map<String, String> query,
        String region,
        Date now,
        int expirySeconds
    ) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("host", host);
        return presign(
            method,
            canonicalUri,
            query,
            headers,
            UNSIGNED_PAYLOAD,
            region,
            now,
            expirySeconds
        ).getQuery();
    }

    public SignResult presign(
        String method,
        String canonicalUri,
        Map<String, String> query,
        Map<String, String> headers,
        String payloadHash,
        String region,
        Date now,
        int expirySeconds
    ) {
        Map<String, String> canonicalHeaders = canonicalizeHeaders(headers);
        final String signedHeaders = String.join(";", canonicalHeaders.keySet());
        final String amzDate = DATE_TIME_FORMAT.format(now.toInstant());
        String scope = scope(now, region);
        Map<String, String> params = new LinkedHashMap<>();
        if (query != null) {
            params.putAll(query);
        }
        params.put("X-Amz-Algorithm", ALGORITHM);
        params.put("X-Amz-Credential", accessKey + "/" + scope);
        params.put("X-Amz-Date", amzDate);
        params.put("X-Amz-Expires", String.valueOf(expirySeconds));
        params.put("X-Amz-SignedHeaders", signedHeaders);
        String canonicalQuery = canonicalQuery(params);
        String canonicalRequest = canonicalRequest(
            method,
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash
        );
        String stringToSign = stringToSign(amzDate, scope, canonicalRequest);
        String signature = signature(now, region, stringToSign);
        return new SignResult(
            amzDate,
            canonicalRequest,
            stringToSign,
            signature,
            signedHeaders,
            null,
            canonicalQuery + "&X-Amz-Signature=" + signature
        );
    }

    public static String sha256Hex(byte[] data) {
        return toHex(newSha256().digest(data));
    }

    public static String sha256Hex(File file) throws IOException {
        MessageDigest digest = newSha256();
        byte[] buffer = new byte[64 * 1024];
        try (InputStream stream = Files.newInputStream(file.toPath())) {
            int read;
            while ((read = stream.read(buffer)) >= 0) {
                digest.update(buffer, 0, read);
            }
        }
        return toHex(digest.digest());
    }

    private static String canonicalRequest(
        String method,
        String canonicalUri,
        String canonicalQuery,
        Map<String, String> canonicalHeaders,
        String signedHeaders,
        String payloadHash
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append(method).append('\n')
            .append(canonicalUri).append('\n')
            .append(canonicalQuery).append('\n');
        for (Map.Entry<String, String> entry : canonicalHeaders.entrySet()) {
            builder.append(entry.getKey()).append(':').append(entry.getValue()).append('\n');
        }
        builder.append('\n').append(signedHeaders).append('\n').append(payloadHash);
        return builder.toString();
    }

    private static String canonicalQuery(Map<String, String> query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        List<String[]> pairs = new ArrayList<>();
        for (Map.Entry<String, String> entry : query.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue();
            pairs.add(new String[] {
                S3StorageUrls.encodeSegment(entry.getKey()),
                S3StorageUrls.encodeSegment(value)
            });
        }
        Collections.sort(pairs, (a, b) -> {
            int byName = a[0].compareTo(b[0]);
            return byName != 0 ? byName : a[1].compareTo(b[1]);
        });
        StringBuilder builder = new StringBuilder();
        for (String[] pair : pairs) {
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(pair[0]).append('=').append(pair[1]);
        }
        return builder.toString();
    }

    private static Map<String, String> canonicalizeHeaders(Map<String, String> headers) {
        Map<String, String> answer = new TreeMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            answer.put(
                entry.getKey().trim().toLowerCase(Locale.ROOT),
                entry.getValue().trim().replaceAll("\\s+", " ")
            );
        }
        return answer;
    }

    private String scope(Date now, String region) {
        return DATE_FORMAT.format(now.toInstant()) + "/" + region + "/" + service + "/aws4_request";
    }

    private static String stringToSign(String amzDate, String scope, String canonicalRequest) {
        return ALGORITHM + "\n" + amzDate + "\n" + scope + "\n"
            + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));
    }

    private String signature(Date now, String region, String stringToSign) {
        byte[] key = hmac(
            ("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8),
            DATE_FORMAT.format(now.toInstant())
        );
        key = hmac(key, region);
        key = hmac(key, service);
        key = hmac(key, "aws4_request");
        return toHex(hmac(key, stringToSign));
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(key, HMAC_SHA256));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; ++i) {
            int value = bytes[i] & 0xff;
            chars[i * 2] = HEX[value >>> 4];
            chars[i * 2 + 1] = HEX[value & 0x0f];
        }
        return new String(chars);
    }

    @Getter
    public static class SignResult {

        private final String amzDate;
        private final String canonicalRequest;
        private final String stringToSign;
        private final String signature;
        private final String signedHeaders;
        private final String authorization;
        private final String query;

        SignResult(
            String amzDate,
            String canonicalRequest,
            String stringToSign,
            String signature,
            String signedHeaders,
            String authorization,
            String query
        ) {
            this.amzDate = amzDate;
            this.canonicalRequest = canonicalRequest;
            this.stringToSign = stringToSign;
            this.signature = signature;
            this.signedHeaders = signedHeaders;
            this.authorization = authorization;
            this.query = query;
        }
    }
}
