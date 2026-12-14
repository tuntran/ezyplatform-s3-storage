package com.tuntran.ezyplatform.s3storage.test.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3ErrorResponseException;
import com.tuntran.ezyplatform.s3storage.client.S3HttpClient;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClientFactory;
import com.tuntran.ezyplatform.s3storage.client.S3StorageException;
import com.tuntran.ezyplatform.s3storage.model.S3StorageObjectInfo;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.client.HttpClient;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TimeZone;
import java.util.TreeMap;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class S3HttpClientTest {

    private static final String ACCESS_KEY = "test-access";
    private static final String SECRET_KEY = "test-secret";

    private HttpServer server;
    private final List<Recorded> requests = new ArrayList<>();
    private volatile Responder responder;

    @BeforeMethod
    public void start() throws IOException {
        requests.clear();
        responder = exchange -> new Reply(200, null, new byte[0]);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterMethod(alwaysRun = true)
    public void stop() {
        server.stop(0);
    }

    @Test
    public void putBytesIsSignedAndBinarySafeTest() throws Exception {
        byte[] data = new byte[4096];
        new Random(7).nextBytes(data);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            client.putObject(data, "dir/a b.bin", "image/png", "max-age=60");
        }
        Recorded request = requests.get(0);
        assertEquals(request.method, "PUT");
        assertEquals(request.path, "/media/dir/a%20b.bin");
        assertEquals(request.body, data);
        assertEquals(request.headers.get("content-type"), "image/png");
        assertEquals(request.headers.get("cache-control"), "max-age=60");
        assertEquals(request.headers.get("content-length"), "4096");
        assertValidSignature(request, "us-east-1");
        assertEquals(request.headers.get("x-amz-content-sha256"), S3Signer.sha256Hex(data));
    }

    @Test
    public void putFileIsStreamedTest() throws Exception {
        byte[] data = new byte[200000];
        new Random(11).nextBytes(data);
        File file = File.createTempFile("s3-http-client", ".bin");
        try {
            Files.write(file.toPath(), data);
            try (S3StorageClient client = newClient("us-east-1", true)) {
                client.putObject(file, "k.bin", null, null);
            }
        } finally {
            file.delete();
        }
        Recorded request = requests.get(0);
        assertEquals(request.body, data);
        assertEquals(request.headers.get("x-amz-content-sha256"), S3Signer.sha256Hex(data));
        assertValidSignature(request, "us-east-1");
    }

    @Test
    public void copyObjectSendsEmptyBodyAndCopyHeadersTest() throws Exception {
        responder = exchange -> new Reply(
            200,
            null,
            "<CopyObjectResult><ETag>x</ETag></CopyObjectResult>".getBytes(StandardCharsets.UTF_8)
        );
        try (S3StorageClient client = newClient("us-east-1", true)) {
            client.copyObject("src/a b.png", "dst/a.png", "image/png", "no-cache");
        }
        Recorded request = requests.get(0);
        assertEquals(request.method, "PUT");
        assertEquals(request.path, "/media/dst/a.png");
        assertEquals(request.headers.get("content-length"), "0");
        assertEquals(request.body.length, 0);
        assertEquals(request.headers.get("x-amz-copy-source"), "/media/src/a%20b.png");
        assertEquals(request.headers.get("x-amz-metadata-directive"), "REPLACE");
        assertEquals(request.headers.get("content-type"), "image/png");
        assertEquals(request.headers.get("cache-control"), "no-cache");
        assertValidSignature(request, "us-east-1");
    }

    @Test
    public void copyObjectDetectsErrorInsideOkResponseTest() throws Exception {
        responder = exchange -> new Reply(
            200,
            null,
            ("<Error><Code>InternalError</Code><Message>boom</Message></Error>")
                .getBytes(StandardCharsets.UTF_8)
        );
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageException error = expectThrows(
                S3StorageException.class,
                () -> client.copyObject("a", "b", "text/plain", null)
            );
            assertTrue(error.getCause() instanceof S3ErrorResponseException);
            assertTrue(error.getMessage().contains("InternalError: boom"), error.getMessage());
        }
    }

    @Test
    public void copyObjectLooksUpContentTypeWhenMissingTest() throws Exception {
        responder = exchange -> {
            if ("HEAD".equals(exchange.getRequestMethod())) {
                Map<String, String> headers = new LinkedHashMap<>();
                headers.put("Content-Type", "image/webp");
                return new Reply(200, headers, new byte[0]);
            }
            return new Reply(200, null, "<CopyObjectResult/>".getBytes(StandardCharsets.UTF_8));
        };
        try (S3StorageClient client = newClient("us-east-1", true)) {
            client.copyObject("a", "b", null, null);
        }
        assertEquals(requests.get(0).method, "HEAD");
        assertEquals(requests.get(1).headers.get("content-type"), "image/webp");
    }

    @Test
    public void statObjectReadsHeadersTest() throws Exception {
        responder = exchange -> {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("content-type", "image/png");
            headers.put("cache-control", "max-age=5");
            headers.put("etag", "\"abc123\"");
            return new Reply(200, headers, new byte[0], 321);
        };
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageObjectInfo info = client.statObject("k.png");
            assertEquals(info.getKey(), "k.png");
            assertEquals(info.getSize(), 321L);
            assertEquals(info.getContentType(), "image/png");
            assertEquals(info.getCacheControl(), "max-age=5");
            assertEquals(info.getEtag(), "abc123");
        }
        assertEquals(requests.get(0).method, "HEAD");
        assertValidSignature(requests.get(0), "us-east-1");
    }

    @Test
    public void statObjectReturnsNullOnNotFoundTest() throws Exception {
        responder = exchange -> new Reply(404, null, new byte[0]);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            assertNull(client.statObject("missing"));
        }
    }

    @Test
    public void statObjectForbiddenIsAccessDeniedTest() throws Exception {
        responder = exchange -> new Reply(403, null, new byte[0]);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageException error = expectThrows(
                S3StorageException.class,
                () -> client.statObject("k")
            );
            S3ErrorResponseException cause = (S3ErrorResponseException) error.getCause();
            assertEquals(cause.getCode(), "AccessDenied");
            assertEquals(cause.getStatusCode(), 403);
            assertTrue(error.getMessage().startsWith("can not stat object: k in bucket: media, "));
        }
    }

    @Test
    public void removeObjectTest() throws Exception {
        responder = exchange -> new Reply(204, null, new byte[0]);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            client.removeObject("dir/k");
        }
        assertEquals(requests.get(0).method, "DELETE");
        assertEquals(requests.get(0).path, "/media/dir/k");
        assertValidSignature(requests.get(0), "us-east-1");
    }

    @Test
    public void xmlErrorIsParsedTest() throws Exception {
        responder = exchange -> new Reply(
            403,
            null,
            ("<Error><Code>SignatureDoesNotMatch</Code><Message>bad sig</Message>"
                + "<Resource>/media/k</Resource><RequestId>req-9</RequestId></Error>")
                .getBytes(StandardCharsets.UTF_8)
        );
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageException error = expectThrows(
                S3StorageException.class,
                () -> client.removeObject("k")
            );
            S3ErrorResponseException cause = (S3ErrorResponseException) error.getCause();
            assertEquals(cause.getCode(), "SignatureDoesNotMatch");
            assertEquals(cause.getMessage(), "bad sig");
            assertEquals(cause.getRequestId(), "req-9");
            assertEquals(cause.getResource(), "/media/k");
            assertTrue(error.getMessage().endsWith("SignatureDoesNotMatch: bad sig"));
        }
    }

    @Test
    public void testConnectionTest() throws Exception {
        try (S3StorageClient client = newClient("us-east-1", true)) {
            client.testConnection();
        }
        assertEquals(requests.get(0).method, "HEAD");
        assertEquals(requests.get(0).path, "/media");
        assertEquals(requests.get(1).method, "PUT");
        assertEquals(requests.get(2).method, "DELETE");
    }

    @Test
    public void testConnectionBucketNotFoundHasNoCauseTest() throws Exception {
        responder = exchange -> new Reply(404, null, new byte[0]);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageException error = expectThrows(
                S3StorageException.class,
                client::testConnection
            );
            assertEquals(error.getMessage(), "bucket not found: media");
            assertNull(error.getCause());
        }
    }

    @Test
    public void testConnectionForbiddenIsConnectErrorTest() throws Exception {
        responder = exchange -> new Reply(403, null, new byte[0]);
        try (S3StorageClient client = newClient("us-east-1", true)) {
            S3StorageException error = expectThrows(
                S3StorageException.class,
                client::testConnection
            );
            assertTrue(error.getMessage().startsWith("can not connect to bucket: media, "));
            assertTrue(error.getCause() instanceof S3ErrorResponseException);
        }
    }

    @Test
    public void emptyRegionLooksUpLocationOnceTest() throws Exception {
        responder = exchange -> {
            if ("location=".equals(exchange.getRequestURI().getRawQuery())) {
                return new Reply(
                    200,
                    null,
                    ("<LocationConstraint xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">"
                        + "ap-southeast-1</LocationConstraint>").getBytes(StandardCharsets.UTF_8)
                );
            }
            return new Reply(204, null, new byte[0]);
        };
        try (S3StorageClient client = newClient("", true)) {
            client.removeObject("a");
            client.removeObject("b");
        }
        assertEquals(requests.size(), 3);
        assertEquals(requests.get(0).query, "location=");
        assertValidSignature(requests.get(0), "us-east-1");
        assertValidSignature(requests.get(1), "ap-southeast-1");
        assertValidSignature(requests.get(2), "ap-southeast-1");
    }

    @Test
    public void emptyRegionFallsBackToDefaultOnLocationErrorTest() throws Exception {
        responder = exchange -> "location=".equals(exchange.getRequestURI().getRawQuery())
            ? new Reply(403, null, new byte[0])
            : new Reply(204, null, new byte[0]);
        try (S3StorageClient client = newClient("", true)) {
            client.removeObject("a");
            client.removeObject("b");
        }
        assertEquals(requests.size(), 3);
        assertValidSignature(requests.get(1), "us-east-1");
        assertValidSignature(requests.get(2), "us-east-1");
    }

    @Test
    public void virtualHostRequestUsesBucketHostTest() throws Exception {
        S3StorageSettings settings = newSettings("us-east-1", false);
        settings.setEndpoint("http://localhost:" + server.getAddress().getPort());
        try (S3StorageClient client = new S3StorageClientFactory().create(settings)) {
            responder = exchange -> new Reply(204, null, new byte[0]);
            client.removeObject("dir/k");
        }
        Recorded request = requests.get(0);
        assertEquals(request.path, "/dir/k");
        assertEquals(
            request.headers.get("host"),
            "media.localhost:" + server.getAddress().getPort()
        );
        assertValidSignature(request, "us-east-1");
    }

    @Test
    public void downloadObjectIsSignedAndBinarySafeTest() throws Exception {
        byte[] data = new byte[150000];
        new Random(13).nextBytes(data);
        responder = exchange -> new Reply(200, null, data);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        newHttpClient().download("dir/a b.bin", out);
        assertEquals(out.toByteArray(), data);
        Recorded request = requests.get(0);
        assertEquals(request.method, "GET");
        assertEquals(request.path, "/media/dir/a%20b.bin");
        assertValidSignature(request, "us-east-1");
    }

    @Test
    public void downloadObjectNotFoundIsParsedTest() throws Exception {
        responder = exchange -> new Reply(
            404,
            null,
            "<Error><Code>NoSuchKey</Code><Message>gone</Message></Error>"
                .getBytes(StandardCharsets.UTF_8)
        );
        S3ErrorResponseException error = expectThrows(
            S3ErrorResponseException.class,
            () -> newHttpClient().download("missing", new ByteArrayOutputStream())
        );
        assertEquals(error.getCode(), "NoSuchKey");
        assertEquals(error.getStatusCode(), 404);
    }

    private S3HttpClient newHttpClient() {
        S3StorageSettings settings = newSettings("us-east-1", true);
        return new S3HttpClient(
            HttpClient.builder().connectTimeout(5000).readTimeout(5000).build(),
            new S3Endpoint(settings),
            new S3Signer(ACCESS_KEY, SECRET_KEY),
            "us-east-1",
            5000,
            5000
        );
    }

    private S3StorageClient newClient(String region, boolean pathStyle) {
        return new S3StorageClientFactory().create(newSettings(region, pathStyle));
    }

    private S3StorageSettings newSettings(String region, boolean pathStyle) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:" + server.getAddress().getPort());
        settings.setRegion(region);
        settings.setBucket("media");
        settings.setAccessKey(ACCESS_KEY);
        settings.setSecretKey(SECRET_KEY);
        settings.setPathStyle(pathStyle);
        return settings;
    }

    private void handle(HttpExchange exchange) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (InputStream in = exchange.getRequestBody()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                body.write(buffer, 0, read);
            }
        }
        Map<String, String> headers = new TreeMap<>();
        exchange.getRequestHeaders().forEach((name, values) -> headers.put(
            name.toLowerCase(), values.get(0)
        ));
        synchronized (requests) {
            requests.add(new Recorded(
                exchange.getRequestMethod(),
                exchange.getRequestURI().getRawPath(),
                exchange.getRequestURI().getRawQuery(),
                headers,
                body.toByteArray()
            ));
        }
        Reply reply = responder.reply(exchange);
        if (reply.headers != null) {
            reply.headers.forEach((k, v) -> exchange.getResponseHeaders().add(k, v));
        }
        boolean head = "HEAD".equals(exchange.getRequestMethod());
        if (head) {
            exchange.getResponseHeaders().set(
                "Content-Length",
                String.valueOf(reply.headLength)
            );
            exchange.sendResponseHeaders(reply.status, -1);
        } else if (reply.body.length == 0) {
            exchange.sendResponseHeaders(reply.status, -1);
        } else {
            exchange.sendResponseHeaders(reply.status, reply.body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(reply.body);
            }
        }
        exchange.close();
    }

    private static void assertValidSignature(Recorded request, String region)
        throws ParseException {
        String authorization = request.headers.get("authorization");
        assertNotNull(authorization);
        String signedHeaders = authorization
            .substring(authorization.indexOf("SignedHeaders=") + "SignedHeaders=".length());
        signedHeaders = signedHeaders.substring(0, signedHeaders.indexOf(','));
        Map<String, String> toSign = new LinkedHashMap<>();
        for (String name : signedHeaders.split(";")) {
            if (!"host".equals(name)
                && !"x-amz-content-sha256".equals(name)
                && !"x-amz-date".equals(name)
            ) {
                toSign.put(name, request.headers.get(name));
            }
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'");
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        Date date = format.parse(request.headers.get("x-amz-date"));
        Map<String, String> query = new LinkedHashMap<>();
        if (request.query != null) {
            for (String pair : request.query.split("&")) {
                String[] parts = pair.split("=", 2);
                query.put(parts[0], parts.length > 1 ? parts[1] : "");
            }
        }
        Map<String, String> expected = new S3Signer(ACCESS_KEY, SECRET_KEY).signHeaders(
            request.method,
            request.headers.get("host"),
            request.path,
            query,
            toSign,
            request.headers.get("x-amz-content-sha256"),
            region,
            date
        );
        assertEquals(authorization, expected.get("Authorization"));
        assertTrue(authorization.contains("/" + region + "/s3/aws4_request"));
    }

    private interface Responder {
        Reply reply(HttpExchange exchange) throws IOException;
    }

    private static class Reply {
        private final int status;
        private final Map<String, String> headers;
        private final byte[] body;
        private final long headLength;

        private Reply(int status, Map<String, String> headers, byte[] body) {
            this(status, headers, body, 0);
        }

        private Reply(int status, Map<String, String> headers, byte[] body, long headLength) {
            this.status = status;
            this.headers = headers;
            this.body = body;
            this.headLength = headLength;
        }
    }

    private static class Recorded {
        private final String method;
        private final String path;
        private final String query;
        private final Map<String, String> headers;
        private final byte[] body;

        private Recorded(
            String method,
            String path,
            String query,
            Map<String, String> headers,
            byte[] body
        ) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.body = body;
        }
    }
}
