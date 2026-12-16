package com.tuntran.ezyplatform.s3storage.test.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tuntran.ezyplatform.s3storage.client.S3Endpoint;
import com.tuntran.ezyplatform.s3storage.client.S3HttpClient;
import com.tuntran.ezyplatform.s3storage.client.S3Signer;
import com.tuntran.ezyplatform.s3storage.client.S3StorageClient;
import com.tuntran.ezyplatform.s3storage.model.S3StorageSettings;
import com.tvd12.ezyhttp.client.HttpClient;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class S3StoragePublicReadBackgroundTest {

    private static final long RESULT_TTL = 5 * 60 * 1000L;
    private static final long RETRY_TTL = 60 * 1000L;
    private static final int REQUESTS = 20;
    private static final String BUCKET = "media";

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final AtomicInteger puts = new AtomicInteger();
    private final AtomicInteger deletes = new AtomicInteger();
    private final AtomicInteger locations = new AtomicInteger();
    private final AtomicInteger cdnHits = new AtomicInteger();
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final List<S3StorageClient> clients = new ArrayList<>();
    private final List<ExecutorService> executors = new ArrayList<>();
    private volatile boolean anonymousOpen;
    private volatile int cdnStatus;
    private volatile long putDelayMillis;
    private volatile boolean hung;
    private HttpServer s3Server;
    private HttpServer cdnServer;

    @BeforeMethod
    public void start() throws IOException {
        objects.clear();
        puts.set(0);
        deletes.set(0);
        locations.set(0);
        cdnHits.set(0);
        now.set(1_000_000L);
        clients.clear();
        executors.clear();
        anonymousOpen = true;
        cdnStatus = 200;
        putDelayMillis = 0;
        hung = false;
        s3Server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s3Server.setExecutor(newExecutor(200));
        s3Server.createContext("/", this::handleS3);
        s3Server.start();
        cdnServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        cdnServer.setExecutor(newExecutor(50));
        cdnServer.createContext("/", this::handleCdn);
        cdnServer.start();
    }

    @AfterMethod(alwaysRun = true)
    public void stop() {
        for (S3StorageClient client : clients) {
            client.close();
        }
        s3Server.stop(0);
        cdnServer.stop(0);
        for (ExecutorService executor : executors) {
            executor.shutdownNow();
        }
    }

    @Test(timeOut = 60000)
    public void openStoreWithPublicBaseUrlGivesPublicLinkToConcurrentRequestsTest()
        throws Exception {
        putDelayMillis = 300;
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        assertAllServePublicUrl(client, "first load");
        awaitProbes(1);

        now.addAndGet(RETRY_TTL);
        assertAllServePublicUrl(client, "within ttl");
        assertEquals(puts.get(), 1);

        now.addAndGet(RESULT_TTL);
        assertAllServePublicUrl(client, "just expired");
        awaitProbes(2);
        assertAllServePublicUrl(client, "after second probe");
    }

    @Test(timeOut = 60000)
    public void openStoreStaysPublicWhenCdnAnswersServerErrorLaterTest() throws Exception {
        S3StorageClient client = newClient("us-east-1", cdnUrl());
        assertAllServePublicUrl(client, "first load");
        awaitProbes(1);
        assertTrue(client.canServePublicUrl());

        cdnStatus = 503;
        now.addAndGet(RESULT_TTL + 1);
        assertAllServePublicUrl(client, "cdn failing, expired");
        awaitProbes(2);
        assertAllServePublicUrl(client, "after failed probe");

        now.addAndGet(RETRY_TTL + 1);
        assertAllServePublicUrl(client, "retry after one minute");
        awaitProbes(3);
        assertAllServePublicUrl(client, "after retry");
    }

    @Test(timeOut = 60000)
    public void openStaysPublicWhenServerCanNotResolveCdnHostTest() throws Exception {
        S3StorageClient client = newClient("us-east-1", "http://cdn.s3-storage-test.invalid");

        assertAllServePublicUrl(client, "first load");
        awaitProbes(1);
        assertAllServePublicUrl(client, "after unresolved probe");
        now.addAndGet(RETRY_TTL + 1);
        assertAllServePublicUrl(client, "after retry time");
    }

    @Test(timeOut = 60000)
    public void closedStoreWithoutPublicBaseUrlGivesSignedLinkToAllRequestsTest()
        throws Exception {
        anonymousOpen = false;
        putDelayMillis = 300;
        S3StorageClient client = newClient("us-east-1", "");

        assertNoneServePublicUrl(client, "first load");
        awaitProbes(1);
        now.addAndGet(RETRY_TTL);
        assertNoneServePublicUrl(client, "within ttl");
        assertEquals(puts.get(), 1);
        now.addAndGet(RESULT_TTL);
        assertNoneServePublicUrl(client, "just expired");
        awaitProbes(2);
        assertNoneServePublicUrl(client, "after second probe");
    }

    @Test(timeOut = 60000)
    public void closedStoreWithPublicBaseUrlSwitchesToSignedLinkAfterProbeTest()
        throws Exception {
        cdnStatus = 403;
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        assertAllServePublicUrl(client, "no verdict yet");
        awaitProbes(1);
        assertNoneServePublicUrl(client, "denied");
    }

    @Test(timeOut = 60000)
    public void storeClosedAfterBeingOpenSwitchesToSignedLinkAfterProbeTest() throws Exception {
        S3StorageClient client = newClient("us-east-1", cdnUrl());
        assertAllServePublicUrl(client, "open");
        awaitProbes(1);

        cdnStatus = 403;
        now.addAndGet(RESULT_TTL + 1);
        client.canServePublicUrl();
        awaitProbes(2);
        awaitCondition(() -> !client.canServePublicUrl());
        assertNoneServePublicUrl(client, "closed");
    }

    @Test(timeOut = 60000)
    public void storeOpenWithoutPublicBaseUrlIsRecognizedAfterProbeTest() throws Exception {
        S3StorageClient client = newClient("us-east-1", "");
        client.canServePublicUrl();
        awaitProbes(1);

        awaitCondition(client::canServePublicUrl);
        assertAllServePublicUrl(client, "open without cdn");
    }

    @Test(timeOut = 60000)
    public void hungStoreDoesNotHoldRequestsWithRegionTest() throws Exception {
        hung = true;
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        long started = System.currentTimeMillis();
        assertAllServePublicUrl(client, "hung store");
        assertTrue(System.currentTimeMillis() - started < 3000);
    }

    @Test(timeOut = 60000)
    public void hungStoreDoesNotHoldRequestsWithoutPublicBaseUrlTest() throws Exception {
        hung = true;
        S3StorageClient client = newClient("us-east-1", "");

        long started = System.currentTimeMillis();
        assertNoneServePublicUrl(client, "hung store");
        assertTrue(System.currentTimeMillis() - started < 3000);
    }

    @Test(timeOut = 60000)
    public void hungStoreWithBlankRegionAsksRegionOnceWithShortTimeoutTest() throws Exception {
        hung = true;
        S3StorageClient client = newClient("", "");

        long started = System.currentTimeMillis();
        List<Future<Object>> futures = runConcurrently(
            () -> {
                try {
                    return client.presignedGetUrl("site/public/a.png");
                } catch (RuntimeException e) {
                    return e;
                }
            }
        );
        for (Future<Object> future : futures) {
            future.get(12, TimeUnit.SECONDS);
        }
        assertTrue(System.currentTimeMillis() - started < 12000);
        assertEquals(locations.get(), 1);
    }

    @Test(timeOut = 60000)
    public void closingClientStopsBackgroundProbeTest() throws Exception {
        hung = true;
        S3StorageClient client = newClient("us-east-1", cdnUrl());
        client.canServePublicUrl();
        awaitCondition(() -> probeThreads() > 0);

        client.close();

        awaitCondition(() -> probeThreads() == 0);
        int putsAfterClose = puts.get();
        now.addAndGet(RESULT_TTL * 2);
        client.canServePublicUrl();
        Thread.sleep(300);
        assertEquals(puts.get(), putsAfterClose);
        assertEquals(probeThreads(), 0);
    }

    @Test(timeOut = 60000)
    public void probeObjectWrittenAfterTimeoutIsStillRemovedTest() throws Exception {
        putDelayMillis = 4500;
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        long started = System.currentTimeMillis();
        assertTrue(client.canServePublicUrl());
        assertTrue(System.currentTimeMillis() - started < 1000);

        awaitCondition(() -> deletes.get() >= 1);
        Thread.sleep(300);
        assertTrue(objects.isEmpty(), "probe objects left: " + objects.keySet());
    }

    @Test(timeOut = 60000)
    public void privatePrefixCheckIsNotRelaxedTest() throws Exception {
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        anonymousOpen = true;
        cdnStatus = 403;
        assertTrue(client.isPrivatePrefixReadable());

        anonymousOpen = false;
        assertFalse(client.isPrivatePrefixReadable());

        cdnStatus = 503;
        assertFalse(client.isPrivatePrefixReadable());
    }

    @Test(timeOut = 60000)
    public void adminCheckRecordsVerdictForServingTest() throws Exception {
        anonymousOpen = false;
        cdnStatus = 403;
        S3StorageClient client = newClient("us-east-1", cdnUrl());

        assertFalse(client.isPublicPrefixReadable());
        int putsAfterAdminCheck = puts.get();

        assertFalse(client.canServePublicUrl());
        assertEquals(puts.get(), putsAfterAdminCheck);
    }

    private void assertAllServePublicUrl(S3StorageClient client, String step) throws Exception {
        for (Future<Boolean> future : runConcurrently(client::canServePublicUrl)) {
            assertTrue(future.get(6, TimeUnit.SECONDS), step);
        }
    }

    private void assertNoneServePublicUrl(S3StorageClient client, String step) throws Exception {
        for (Future<Boolean> future : runConcurrently(client::canServePublicUrl)) {
            assertFalse(future.get(6, TimeUnit.SECONDS), step);
        }
    }

    private <T> List<Future<T>> runConcurrently(java.util.concurrent.Callable<T> task) {
        ExecutorService executor = newExecutor(REQUESTS);
        CountDownLatch ready = new CountDownLatch(REQUESTS);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (int i = 0; i < REQUESTS; ++i) {
            futures.add(
                executor.submit(
                    () -> {
                        ready.countDown();
                        go.await();
                        return task.call();
                    }
                )
            );
        }
        try {
            ready.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        go.countDown();
        return futures;
    }

    private void awaitProbes(int count) throws Exception {
        awaitCondition(() -> deletes.get() >= count);
        Thread.sleep(300);
    }

    private void awaitCondition(Supplier<Boolean> condition) throws Exception {
        long deadline = System.currentTimeMillis() + 15000;
        while (!condition.get()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("condition not met in time");
            }
            Thread.sleep(25);
        }
    }

    private int probeThreads() {
        int count = 0;
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && thread.getName().startsWith("s3-storage-public-read")) {
                ++count;
            }
        }
        return count;
    }

    private String cdnUrl() {
        return "http://127.0.0.1:" + cdnServer.getAddress().getPort();
    }

    private S3StorageClient newClient(String region, String publicBaseUrl) {
        S3StorageSettings settings = new S3StorageSettings();
        settings.setEndpoint("http://127.0.0.1:" + s3Server.getAddress().getPort());
        settings.setRegion(region);
        settings.setBucket(BUCKET);
        settings.setAccessKey("test-access");
        settings.setSecretKey("test-secret");
        settings.setPathStyle(true);
        settings.setPublicBaseUrl(publicBaseUrl);
        int timeout = (int) TimeUnit.MINUTES.toMillis(5);
        S3HttpClient httpClient = new S3HttpClient(
            HttpClient.builder().connectTimeout(10000).readTimeout(timeout).build(),
            new S3Endpoint(settings),
            new S3Signer("test-access", "test-secret"),
            region,
            10000,
            timeout
        );
        S3StorageClient client = new S3StorageClient(
            httpClient,
            settings,
            new ObjectMapper(),
            now::get
        );
        clients.add(client);
        return client;
    }

    private ExecutorService newExecutor(int threads) {
        ExecutorService executor = Executors.newFixedThreadPool(
            threads,
            runnable -> {
                Thread thread = new Thread(runnable, "s3-storage-test-server");
                thread.setDaemon(true);
                return thread;
            }
        );
        executors.add(executor);
        return executor;
    }

    private void handleS3(HttpExchange exchange) throws IOException {
        byte[] body = readAll(exchange.getRequestBody());
        try {
            if (hung) {
                if (exchange.getRequestURI().getQuery() != null
                    && exchange.getRequestURI().getQuery().contains("location")) {
                    locations.incrementAndGet();
                }
                if ("PUT".equals(exchange.getRequestMethod())) {
                    puts.incrementAndGet();
                }
                sleep(20000);
                exchange.close();
                return;
            }
            String query = exchange.getRequestURI().getQuery();
            if (query != null && query.contains("location")) {
                locations.incrementAndGet();
                reply(exchange, 200, "<LocationConstraint>us-east-1</LocationConstraint>");
                return;
            }
            String key = keyOf(exchange);
            String method = exchange.getRequestMethod();
            if ("PUT".equals(method)) {
                objects.put(key, body);
                puts.incrementAndGet();
                sleep(putDelayMillis);
                reply(exchange, 200, "");
            } else if ("DELETE".equals(method)) {
                objects.remove(key);
                deletes.incrementAndGet();
                reply(exchange, 204, "");
            } else if (isSigned(exchange)) {
                reply(exchange, objects.containsKey(key) ? 200 : 404, text(objects.get(key)));
            } else if (anonymousOpen && objects.containsKey(key)) {
                reply(exchange, 200, text(objects.get(key)));
            } else {
                reply(exchange, 403, "<Error><Code>AccessDenied</Code></Error>");
            }
        } finally {
            exchange.close();
        }
    }

    private void handleCdn(HttpExchange exchange) throws IOException {
        readAll(exchange.getRequestBody());
        try {
            cdnHits.incrementAndGet();
            String key = exchange.getRequestURI().getPath().substring(1);
            if (cdnStatus != 200) {
                reply(exchange, cdnStatus, "cdn status " + cdnStatus);
            } else if (objects.containsKey(BUCKET + "/" + key)) {
                reply(exchange, 200, text(objects.get(BUCKET + "/" + key)));
            } else if (objects.containsKey(key)) {
                reply(exchange, 200, text(objects.get(key)));
            } else {
                reply(exchange, 404, "");
            }
        } finally {
            exchange.close();
        }
    }

    private static boolean isSigned(HttpExchange exchange) {
        return exchange.getRequestHeaders().containsKey("Authorization");
    }

    private static String keyOf(HttpExchange exchange) {
        return exchange.getRequestURI().getPath().substring(1);
    }

    private static String text(byte[] bytes) {
        return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
        if (status != 204) {
            exchange.getResponseBody().write(bytes);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
