package com.rctangpeng.notify;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class NotifyHttpServer {
    private final HttpServer server;
    private final NotificationStore store;
    private final DeliveryWorker worker;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public NotifyHttpServer(int port, NotificationStore store, DeliveryWorker worker) throws IOException {
        this.store = store;
        this.worker = worker;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.createContext("/health", new HealthHandler());
        this.server.createContext("/notifications", new NotificationsHandler());
        this.server.setExecutor(Executors.newCachedThreadPool());
    }

    public void start() {
        server.start();
        scheduler.scheduleWithFixedDelay(new Runnable() {
            public void run() {
                try {
                    worker.runOnce();
                } catch (Exception exc) {
                    System.err.println("worker tick failed: " + exc.getMessage());
                }
            }
        }, 200L, 500L, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        scheduler.shutdownNow();
        server.stop(0);
    }

    private final class HealthHandler implements HttpHandler {
        public void handle(HttpExchange exchange) throws IOException {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("status", "ok");
            writeJson(exchange, 200, body);
        }
    }

    private final class NotificationsHandler implements HttpHandler {
        public void handle(HttpExchange exchange) throws IOException {
            try {
                String method = exchange.getRequestMethod();
                String path = exchange.getRequestURI().getPath();
                if ("POST".equals(method) && "/notifications".equals(path)) {
                    create(exchange);
                    return;
                }
                if ("GET".equals(method) && "/notifications".equals(path)) {
                    list(exchange);
                    return;
                }
                if ("GET".equals(method) && path.startsWith("/notifications/")) {
                    get(exchange, path.substring("/notifications/".length()));
                    return;
                }
                error(exchange, 404, "not found");
            } catch (IllegalArgumentException exc) {
                error(exchange, 400, exc.getMessage());
            } catch (Exception exc) {
                error(exchange, 500, exc.getMessage());
            }
        }

        private void create(HttpExchange exchange) throws IOException {
            Object parsed = SimpleJson.parse(readBody(exchange));
            NotificationRequest request = NotificationValidator.fromJsonObject(parsed);
            CreateResult result = store.create(request);
            writeJson(exchange, result.created ? 202 : 200, NotificationMapper.response(result.notification, result.created));
        }

        private void list(HttpExchange exchange) throws IOException {
            List<Object> items = new ArrayList<Object>();
            for (Notification item : store.listRecent(50)) {
                items.add(NotificationMapper.toMap(item));
            }
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("items", items);
            writeJson(exchange, 200, body);
        }

        private void get(HttpExchange exchange, String id) throws IOException {
            Notification item = store.get(id);
            if (item == null) {
                error(exchange, 404, "notification not found");
                return;
            }
            writeJson(exchange, 200, NotificationMapper.toMap(item));
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        InputStream in = exchange.getRequestBody();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            out.write(buffer, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("error", message == null ? "unknown error" : message);
        writeJson(exchange, status, body);
    }

    private static void writeJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = SimpleJson.stringify(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        OutputStream out = exchange.getResponseBody();
        try {
            out.write(bytes);
        } finally {
            out.close();
        }
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getProperty("port", "8080"));
        File dataFile = new File(System.getProperty("data", "data/notifications.json"));
        Clock clock = new SystemClock();
        NotificationStore store = NotificationStore.file(dataFile, clock);
        DeliveryWorker worker = new DeliveryWorker(store, new HttpDispatcher(3000), clock, 10);
        NotifyHttpServer server = new NotifyHttpServer(port, store, worker);
        server.start();
        System.out.println("notify service started on http://127.0.0.1:" + port);
    }
}
