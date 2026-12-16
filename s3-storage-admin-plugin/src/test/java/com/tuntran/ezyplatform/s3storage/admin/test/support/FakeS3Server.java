package com.tuntran.ezyplatform.s3storage.admin.test.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public class FakeS3Server implements AutoCloseable {

    public enum PolicyMode {
        NORMAL,
        NOT_IMPLEMENTED,
        DENIED,
        ACCEPT_AND_IGNORE
    }

    public enum AnonymousMode {
        DENY,
        PUBLIC_ONLY,
        ALL
    }

    private final String bucket;
    private final HttpServer server;
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private volatile PolicyMode policyMode = PolicyMode.NORMAL;
    private volatile AnonymousMode anonymousMode = AnonymousMode.DENY;
    private volatile String policy;

    public FakeS3Server(String bucket) throws IOException {
        this.bucket = bucket;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void setPolicyMode(PolicyMode policyMode) {
        this.policyMode = policyMode;
    }

    public void setAnonymousMode(AnonymousMode anonymousMode) {
        this.anonymousMode = anonymousMode;
    }

    public String getPolicy() {
        return policy;
    }

    public void setPolicy(String policy) {
        this.policy = policy;
    }

    public Map<String, byte[]> objects() {
        return objects;
    }

    public List<String> requests() {
        synchronized (requests) {
            return new ArrayList<>(requests);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        byte[] body = readAll(exchange.getRequestBody());
        String method = exchange.getRequestMethod();
        String rawQuery = exchange.getRequestURI().getRawQuery();
        String path = URLDecoder.decode(
            exchange.getRequestURI().getRawPath().replace("+", "%2B"),
            "UTF-8"
        );
        requests.add(method + " " + path + (rawQuery == null ? "" : "?" + rawQuery));
        boolean signed = exchange.getRequestHeaders().getFirst("Authorization") != null
            || (rawQuery != null && rawQuery.contains("X-Amz-Signature="));
        Map<String, String> query = parseQuery(rawQuery);
        String bucketPath = "/" + bucket;
        if (!path.equals(bucketPath) && !path.startsWith(bucketPath + "/")) {
            error(exchange, 404, "NoSuchBucket", "no such bucket");
            return;
        }
        String key = path.length() > bucketPath.length() + 1
            ? path.substring(bucketPath.length() + 1)
            : null;
        if (key == null) {
            handleBucket(exchange, method, query, signed, body);
        } else {
            handleObject(exchange, method, key, signed, body);
        }
    }

    private void handleBucket(
        HttpExchange exchange,
        String method,
        Map<String, String> query,
        boolean signed,
        byte[] body
    ) throws IOException {
        if (!signed) {
            error(exchange, 403, "AccessDenied", "access denied");
            return;
        }
        if (query.containsKey("policy")) {
            handlePolicy(exchange, method, body);
            return;
        }
        if ("HEAD".equals(method)) {
            reply(exchange, 200, new byte[0], null);
            return;
        }
        if ("GET".equals(method) && query.containsKey("location")) {
            reply(exchange, 200, "<LocationConstraint/>".getBytes(StandardCharsets.UTF_8), null);
            return;
        }
        if ("GET".equals(method) && "2".equals(query.get("list-type"))) {
            list(exchange, query);
            return;
        }
        error(exchange, 501, "NotImplemented", "not implemented");
    }

    private void handlePolicy(HttpExchange exchange, String method, byte[] body)
        throws IOException {
        if (policyMode == PolicyMode.NOT_IMPLEMENTED) {
            error(exchange, 501, "NotImplemented", "A header you provided implies functionality "
                + "that is not implemented");
            return;
        }
        if (policyMode == PolicyMode.DENIED) {
            error(exchange, 403, "AccessDenied", "access denied");
            return;
        }
        if ("GET".equals(method)) {
            if (policy == null) {
                error(exchange, 404, "NoSuchBucketPolicy", "the bucket policy does not exist");
            } else {
                reply(exchange, 200, policy.getBytes(StandardCharsets.UTF_8), null);
            }
            return;
        }
        if ("PUT".equals(method)) {
            if (policyMode == PolicyMode.NORMAL) {
                policy = new String(body, StandardCharsets.UTF_8);
            }
            reply(exchange, 204, new byte[0], null);
            return;
        }
        if ("DELETE".equals(method)) {
            policy = null;
            reply(exchange, 204, new byte[0], null);
            return;
        }
        error(exchange, 405, "MethodNotAllowed", "method not allowed");
    }

    private void handleObject(
        HttpExchange exchange,
        String method,
        String key,
        boolean signed,
        byte[] body
    ) throws IOException {
        if ("PUT".equals(method)) {
            if (!signed) {
                error(exchange, 403, "AccessDenied", "access denied");
                return;
            }
            objects.put(key, body);
            reply(exchange, 200, new byte[0], null);
            return;
        }
        if ("DELETE".equals(method)) {
            if (!signed) {
                error(exchange, 403, "AccessDenied", "access denied");
                return;
            }
            objects.remove(key);
            reply(exchange, 204, new byte[0], null);
            return;
        }
        boolean allowed = signed
            || anonymousMode == AnonymousMode.ALL
            || (anonymousMode == AnonymousMode.PUBLIC_ONLY && key.contains("/public/"));
        if (!allowed) {
            error(exchange, 403, "AccessDenied", "access denied");
            return;
        }
        byte[] content = objects.get(key);
        if (content == null) {
            error(exchange, 404, "NoSuchKey", "no such key");
            return;
        }
        reply(exchange, 200, content, "application/octet-stream");
    }

    private void list(HttpExchange exchange, Map<String, String> query) throws IOException {
        String prefix = query.getOrDefault("prefix", "");
        int max = Integer.parseInt(query.getOrDefault("max-keys", "1000"));
        String after = query.get("continuation-token");
        List<String> keys = new ArrayList<>();
        for (String key : new TreeSet<>(objects.keySet())) {
            if (key.startsWith(prefix) && (after == null || key.compareTo(after) > 0)) {
                keys.add(key);
            }
        }
        boolean truncated = keys.size() > max;
        List<String> page = truncated ? keys.subList(0, max) : keys;
        StringBuilder xml = new StringBuilder("<ListBucketResult>");
        xml.append("<IsTruncated>").append(truncated).append("</IsTruncated>");
        for (String key : page) {
            xml.append("<Contents><Key>").append(escape(key)).append("</Key><Size>")
                .append(objects.get(key).length).append("</Size></Contents>");
        }
        if (truncated) {
            xml.append("<NextContinuationToken>").append(escape(page.get(page.size() - 1)))
                .append("</NextContinuationToken>");
        }
        xml.append("</ListBucketResult>");
        reply(exchange, 200, xml.toString().getBytes(StandardCharsets.UTF_8), "application/xml");
    }

    private static void error(HttpExchange exchange, int status, String code, String message)
        throws IOException {
        String xml = "<Error><Code>" + code + "</Code><Message>" + message
            + "</Message></Error>";
        reply(exchange, status, xml.getBytes(StandardCharsets.UTF_8), "application/xml");
    }

    private static void reply(HttpExchange exchange, int status, byte[] body, String type)
        throws IOException {
        if (type != null) {
            exchange.getResponseHeaders().set("Content-Type", type);
        }
        if ("HEAD".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Content-Length", String.valueOf(body.length));
            exchange.sendResponseHeaders(status, -1);
        } else if (body.length == 0) {
            exchange.sendResponseHeaders(status, -1);
        } else {
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
        exchange.close();
    }

    private static Map<String, String> parseQuery(String rawQuery) throws IOException {
        Map<String, String> answer = new TreeMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return answer;
        }
        for (String pair : rawQuery.split("&")) {
            int index = pair.indexOf('=');
            String name = index < 0 ? pair : pair.substring(0, index);
            String value = index < 0 ? "" : pair.substring(index + 1);
            answer.put(
                URLDecoder.decode(name, "UTF-8"),
                URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
            );
        }
        return answer;
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
