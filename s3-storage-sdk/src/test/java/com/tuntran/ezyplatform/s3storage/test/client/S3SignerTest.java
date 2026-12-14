package com.tuntran.ezyplatform.s3storage.test.client;

import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.util.S3StorageUrls;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class S3SignerTest {

    private static final String S3_ACCESS_KEY = "AKIAIOSFODNN7EXAMPLE";
    private static final String S3_SECRET_KEY = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY";
    private static final String S3_HOST = "examplebucket.s3.amazonaws.com";
    private static final String REGION = "us-east-1";
    private static final Date S3_TIME = Date.from(Instant.parse("2013-05-24T00:00:00Z"));

    private final S3Signer s3Signer = new S3Signer(S3_ACCESS_KEY, S3_SECRET_KEY);

    @DataProvider
    public Object[][] suiteCases() {
        String[] names = {
            "get-vanilla",
            "get-vanilla-query",
            "get-vanilla-query-order-key-case",
            "get-vanilla-query-unreserved",
            "get-vanilla-utf8-query",
            "get-vanilla-empty-query-key",
            "get-header-key-duplicate",
            "get-header-value-order",
            "get-header-value-trim",
            "get-header-value-multiline",
            "post-vanilla",
            "post-header-key-sort",
            "post-x-www-form-urlencoded"
        };
        Object[][] answer = new Object[names.length][];
        for (int i = 0; i < names.length; ++i) {
            answer[i] = new Object[] {names[i]};
        }
        return answer;
    }

    @Test(dataProvider = "suiteCases")
    public void officialSuiteHeaderTest(String name) throws IOException {
        SuiteCase suite = new SuiteCase(name);
        Map<String, String> headers = new LinkedHashMap<>(suite.headers);
        if (suite.signBody) {
            headers.put("x-amz-content-sha256", suite.payloadHash);
        }
        S3Signer.SignResult result = suite.signer().sign(
            suite.method,
            suite.path,
            suite.query,
            headers,
            suite.payloadHash,
            suite.region,
            suite.timestamp
        );
        assertEquals(result.getCanonicalRequest(), resource(name, "header-canonical-request.txt"));
        assertEquals(result.getStringToSign(), resource(name, "header-string-to-sign.txt"));
        assertEquals(result.getSignature(), resource(name, "header-signature.txt"));
    }

    @Test(dataProvider = "suiteCases")
    public void officialSuiteQueryTest(String name) throws IOException {
        SuiteCase suite = new SuiteCase(name);
        S3Signer.SignResult result = suite.signer().presign(
            suite.method,
            suite.path,
            suite.query,
            suite.headers,
            suite.payloadHash,
            suite.region,
            suite.timestamp,
            suite.expires
        );
        assertEquals(result.getCanonicalRequest(), resource(name, "query-canonical-request.txt"));
        assertEquals(result.getStringToSign(), resource(name, "query-string-to-sign.txt"));
        assertEquals(result.getSignature(), resource(name, "query-signature.txt"));
    }

    @Test
    public void s3GetObjectWithRangeTest() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Range", "bytes=0-9");
        Map<String, String> signed = s3Signer.signHeaders(
            "GET", S3_HOST, "/test.txt", null, headers, S3Signer.EMPTY_SHA256, REGION, S3_TIME
        );
        assertEquals(signed.get("x-amz-date"), "20130524T000000Z");
        assertEquals(signed.get("x-amz-content-sha256"), S3Signer.EMPTY_SHA256);
        assertEquals(
            signed.get("Authorization"),
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, "
                + "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, Signature="
                + "f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41"
        );
    }

    @Test
    public void s3PutObjectTest() {
        byte[] body = "Welcome to Amazon S3.".getBytes(StandardCharsets.UTF_8);
        String payloadHash = S3Signer.sha256Hex(body);
        assertEquals(
            payloadHash,
            "44ce7dd67c959e0d3524ffac1771dfbba87d2b6b4b4e99e42034a8b803f8b072"
        );
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Date", "Fri, 24 May 2013 00:00:00 GMT");
        headers.put("x-amz-storage-class", "REDUCED_REDUNDANCY");
        Map<String, String> signed = s3Signer.signHeaders(
            "PUT",
            S3_HOST,
            S3StorageUrls.encodeKey("/test$file.text"),
            null,
            headers,
            payloadHash,
            REGION,
            S3_TIME
        );
        assertTrue(signed.get("Authorization").endsWith(
            "SignedHeaders=date;host;x-amz-content-sha256;x-amz-date;x-amz-storage-class, "
                + "Signature=98ad721746da40c64f1a55b78f14c238d841ea1380cd77a1b5971af0ece108bd"
        ));
    }

    @Test
    public void s3LifecycleQueryTest() {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("lifecycle", "");
        Map<String, String> signed = s3Signer.signHeaders(
            "GET", S3_HOST, "/", query, null, S3Signer.EMPTY_SHA256, REGION, S3_TIME
        );
        assertTrue(signed.get("Authorization").endsWith(
            "SignedHeaders=host;x-amz-content-sha256;x-amz-date, "
                + "Signature=fea454ca298b7da1c68078a5d1bdbfbbe0d65c699e0f91ac7a200a0136783543"
        ));
    }

    @Test
    public void s3ListQueryTest() {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("prefix", "J");
        query.put("max-keys", "2");
        Map<String, String> signed = s3Signer.signHeaders(
            "GET", S3_HOST, "/", query, null, S3Signer.EMPTY_SHA256, REGION, S3_TIME
        );
        assertTrue(signed.get("Authorization").endsWith(
            "Signature=34b48302e7b5fa45bde8084f4b7868a86f0a534bc59db6670ed5711ef69dc6f7"
        ));
    }

    @Test
    public void s3PresignTest() {
        String query = s3Signer.presign(
            "GET", S3_HOST, "/test.txt", null, REGION, S3_TIME, 86400
        );
        assertEquals(
            query,
            "X-Amz-Algorithm=AWS4-HMAC-SHA256"
                + "&X-Amz-Credential=AKIAIOSFODNN7EXAMPLE%2F20130524%2Fus-east-1%2Fs3%2Faws4_request"
                + "&X-Amz-Date=20130524T000000Z"
                + "&X-Amz-Expires=86400"
                + "&X-Amz-SignedHeaders=host"
                + "&X-Amz-Signature="
                + "aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404"
        );
    }

    @Test
    public void specialKeyIsEncodedOnceTest() {
        String uri = "/" + S3StorageUrls.encodeKey("a b+c/ä~*.txt");
        assertEquals(uri, "/a%20b%2Bc/%C3%A4~%2A.txt");
        S3Signer.SignResult result = signCanonical("GET", uri, null, S3_HOST);
        assertTrue(result.getCanonicalRequest().startsWith("GET\n/a%20b%2Bc/%C3%A4~%2A.txt\n\n"));
    }

    @Test
    public void doubleSlashIsKeptTest() {
        String uri = "/" + S3StorageUrls.encodeKey("a//b/../c");
        S3Signer.SignResult result = signCanonical("GET", uri, null, S3_HOST);
        assertTrue(result.getCanonicalRequest().startsWith("GET\n/a//b/../c\n\n"));
        result = signCanonical("GET", "//", null, S3_HOST);
        assertTrue(result.getCanonicalRequest().startsWith("GET\n//\n\n"));
    }

    @Test
    public void emptyQueryValueAndEncodingTest() {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("uploads", "");
        query.put("prefix", "a/b c");
        S3Signer.SignResult result = signCanonical("GET", "/", query, S3_HOST);
        assertTrue(result.getCanonicalRequest().startsWith(
            "GET\n/\nprefix=a%2Fb%20c&uploads=\n"
        ));
    }

    @Test
    public void nonDefaultPortInHostTest() {
        S3Signer.SignResult result = signCanonical("GET", "/b/k", null, "127.0.0.1:9000");
        assertTrue(result.getCanonicalRequest().contains("\nhost:127.0.0.1:9000\n"));
    }

    @Test
    public void headerValueWhitespaceIsCollapsedTest() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("host", S3_HOST);
        headers.put("Content-Type", "  image/png \t  ; q=1  ");
        S3Signer.SignResult result = s3Signer.sign(
            "PUT", "/k", null, headers, S3Signer.EMPTY_SHA256, REGION, S3_TIME
        );
        assertTrue(result.getCanonicalRequest().contains("\ncontent-type:image/png ; q=1\n"));
    }

    @Test
    public void sha256HexOfFileTest() throws IOException {
        File file = File.createTempFile("s3-signer", ".bin");
        try {
            Files.write(file.toPath(), "Welcome to Amazon S3.".getBytes(StandardCharsets.UTF_8));
            assertEquals(
                S3Signer.sha256Hex(file),
                "44ce7dd67c959e0d3524ffac1771dfbba87d2b6b4b4e99e42034a8b803f8b072"
            );
            Files.write(file.toPath(), new byte[0]);
            assertEquals(S3Signer.sha256Hex(file), S3Signer.EMPTY_SHA256);
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    private S3Signer.SignResult signCanonical(
        String method,
        String uri,
        Map<String, String> query,
        String host
    ) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("host", host);
        return s3Signer.sign(
            method, uri, query, headers, S3Signer.EMPTY_SHA256, REGION, S3_TIME
        );
    }

    private static String resource(String name, String file) throws IOException {
        String content = readResource("/sigv4/" + name + "/" + file);
        int end = content.length();
        while (end > 0 && content.charAt(end - 1) == '\n') {
            --end;
        }
        return content.substring(0, end);
    }

    private static String readResource(String path) throws IOException {
        try (InputStream stream = S3SignerTest.class.getResourceAsStream(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String extract(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*\"?([^\",\\s}]+)").matcher(json);
        assertTrue(matcher.find(), field);
        return matcher.group(1);
    }

    private static class SuiteCase {

        private final String method;
        private final String path;
        private final Map<String, String> query = new LinkedHashMap<>();
        private final Map<String, String> headers = new LinkedHashMap<>();
        private final String payloadHash;
        private final String accessKey;
        private final String secretKey;
        private final String service;
        private final String region;
        private final Date timestamp;
        private final int expires;
        private final boolean signBody;

        private SuiteCase(String name) throws IOException {
            String context = readResource("/sigv4/" + name + "/context.json");
            accessKey = extract(context, "access_key_id");
            secretKey = extract(context, "secret_access_key");
            service = extract(context, "service");
            region = extract(context, "region");
            expires = Integer.parseInt(extract(context, "expiration_in_seconds"));
            signBody = Boolean.parseBoolean(extract(context, "sign_body"));
            timestamp = Date.from(Instant.parse(extract(context, "timestamp")));
            String request = readResource("/sigv4/" + name + "/request.txt").replace("\r", "");
            int split = request.indexOf("\n\n");
            String head = split >= 0 ? request.substring(0, split) : request;
            String body = split >= 0 ? request.substring(split + 2) : "";
            String[] lines = head.split("\n", -1);
            String[] requestLine = lines[0].split(" ");
            method = requestLine[0];
            int mark = requestLine[1].indexOf('?');
            path = mark < 0 ? requestLine[1] : requestLine[1].substring(0, mark);
            if (mark >= 0) {
                for (String pair : requestLine[1].substring(mark + 1).split("&")) {
                    int eq = pair.indexOf('=');
                    query.put(pair.substring(0, eq), pair.substring(eq + 1));
                }
            }
            String last = null;
            for (int i = 1; i < lines.length; ++i) {
                String line = lines[i];
                if (line.isEmpty()) {
                    continue;
                }
                if (Character.isWhitespace(line.charAt(0))) {
                    headers.put(last, headers.get(last) + "\n" + line);
                    continue;
                }
                int colon = line.indexOf(':');
                String key = line.substring(0, colon).toLowerCase();
                String value = line.substring(colon + 1);
                last = key;
                headers.put(key, headers.containsKey(key) ? headers.get(key) + "," + value : value);
            }
            payloadHash = S3Signer.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
        }

        private S3Signer signer() {
            return new S3Signer(accessKey, secretKey, service);
        }
    }
}
