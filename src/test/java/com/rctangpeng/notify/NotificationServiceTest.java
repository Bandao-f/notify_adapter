package com.rctangpeng.notify;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class NotificationServiceTest {
    private static final class CapturedCall {
        String path;
        String body;
    }

    private static final class CaptureHandler implements HttpHandler {
        private final List<CapturedCall> calls = new ArrayList<CapturedCall>();
        private int statusCode = 200;

        public void handle(HttpExchange exchange) {
            try {
                CapturedCall call = new CapturedCall();
                call.path = exchange.getRequestURI().getPath();
                call.body = readBody(exchange);
                calls.add(call);
                byte[] response = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(statusCode, response.length);
                OutputStream out = exchange.getResponseBody();
                out.write(response);
                out.close();
            } catch (Exception exc) {
                throw new RuntimeException(exc);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        testDeliverySuccess();
        testIdempotencyKey();
        testRetryableFailure();
        System.out.println("all tests passed");
    }

    private static void testDeliverySuccess() throws Exception {
        CaptureServer capture = new CaptureServer();
        capture.start();
        try {
            NotificationStore store = tempStore();
            NotificationRequest request = request(capture.url("/hook"));
            request.headers.put("X-Source", "order-service");
            request.body = "{\"event\":\"paid\",\"order_id\":\"o-1\"}";
            request.headers.put("Content-Type", "application/json");
            CreateResult created = store.create(request);

            DeliveryWorker worker = new DeliveryWorker(store, new HttpDispatcher(1000), new SystemClock(), 5);
            assertEquals(1, worker.runOnce(), "worker should claim one notification");
            Notification saved = store.get(created.notification.id);

            assertEquals(NotificationStatus.DELIVERED, saved.status, "notification should be delivered");
            assertEquals(1, capture.handler.calls.size(), "supplier should receive one request");
            assertTrue(capture.handler.calls.get(0).body.contains("\"event\":\"paid\""), "body should be forwarded");
        } finally {
            capture.stop();
        }
    }

    private static void testIdempotencyKey() throws Exception {
        NotificationStore store = tempStore();
        NotificationRequest request = request("http://127.0.0.1:1/hook");
        request.idempotencyKey = "crm-contact-1001";
        CreateResult first = store.create(request);
        CreateResult second = store.create(request);

        assertTrue(first.created, "first call should create notification");
        assertTrue(!second.created, "second call should return existing notification");
        assertEquals(first.notification.id, second.notification.id, "idempotency should return same id");
    }

    private static void testRetryableFailure() throws Exception {
        CaptureServer capture = new CaptureServer();
        capture.handler.statusCode = 503;
        capture.start();
        try {
            NotificationStore store = tempStore();
            NotificationRequest request = request(capture.url("/hook"));
            request.maxAttempts = 3;
            CreateResult created = store.create(request);

            DeliveryWorker worker = new DeliveryWorker(store, new HttpDispatcher(1000), new SystemClock(), 5);
            worker.runOnce();
            Notification saved = store.get(created.notification.id);

            assertEquals(NotificationStatus.RETRY, saved.status, "503 should be retryable");
            assertEquals(1, saved.attempts, "attempt counter should be incremented");
            assertTrue(saved.nextAttemptAt > saved.createdAt, "next attempt should be delayed");
        } finally {
            capture.stop();
        }
    }

    private static NotificationRequest request(String url) {
        NotificationRequest request = new NotificationRequest();
        request.targetUrl = url;
        request.method = "POST";
        request.body = "hello";
        request.headers = new LinkedHashMap<String, String>();
        return request;
    }

    private static NotificationStore tempStore() throws Exception {
        File file = File.createTempFile("notify-test", ".json");
        file.deleteOnExit();
        return NotificationStore.file(file, new SystemClock());
    }

    private static String readBody(HttpExchange exchange) throws Exception {
        InputStream in = exchange.getRequestBody();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static final class CaptureServer {
        final CaptureHandler handler = new CaptureHandler();
        HttpServer server;

        void start() throws Exception {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/hook", handler);
            server.start();
        }

        String url(String path) {
            return "http://127.0.0.1:" + server.getAddress().getPort() + path;
        }

        void stop() {
            server.stop(0);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ". expected=" + expected + ", actual=" + actual);
        }
    }
}
