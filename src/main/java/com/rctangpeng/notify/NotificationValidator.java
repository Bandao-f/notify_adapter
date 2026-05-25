package com.rctangpeng.notify;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

public final class NotificationValidator {
    private NotificationValidator() {
    }

    @SuppressWarnings("unchecked")
    public static NotificationRequest fromJsonObject(Object value) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("request body must be a JSON object");
        }
        Map<String, Object> raw = (Map<String, Object>) value;
        NotificationRequest request = new NotificationRequest();
        request.targetUrl = requiredString(raw, "target_url");
        validateUrl(request.targetUrl);
        request.method = string(raw.get("method"), "POST").toUpperCase();
        if (!("POST".equals(request.method) || "PUT".equals(request.method)
                || "PATCH".equals(request.method) || "DELETE".equals(request.method))) {
            throw new IllegalArgumentException("method must be one of POST, PUT, PATCH, DELETE");
        }
        Object headers = raw.get("headers");
        if (headers instanceof Map) {
            for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) headers).entrySet()) {
                request.headers.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
        } else if (headers != null) {
            throw new IllegalArgumentException("headers must be an object");
        }
        Object body = raw.get("body");
        if (body instanceof Map || body instanceof Iterable) {
            request.body = SimpleJson.stringify(body);
            Map<String, String> withContentType = new LinkedHashMap<String, String>();
            withContentType.put("Content-Type", "application/json");
            withContentType.putAll(request.headers);
            request.headers = withContentType;
        } else if (body == null) {
            request.body = "";
        } else {
            request.body = String.valueOf(body);
        }
        Object idempotencyKey = raw.get("idempotency_key");
        if (idempotencyKey != null) {
            request.idempotencyKey = String.valueOf(idempotencyKey);
        }
        Object maxAttempts = raw.get("max_attempts");
        if (maxAttempts != null) {
            request.maxAttempts = maxAttempts instanceof Number
                    ? ((Number) maxAttempts).intValue()
                    : Integer.parseInt(String.valueOf(maxAttempts));
        }
        if (request.maxAttempts < 1 || request.maxAttempts > 20) {
            throw new IllegalArgumentException("max_attempts must be between 1 and 20");
        }
        return request;
    }

    private static void validateUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) || uri.getHost() == null) {
                throw new IllegalArgumentException("target_url must be a valid http(s) URL");
            }
        } catch (IllegalArgumentException exc) {
            throw new IllegalArgumentException("target_url must be a valid http(s) URL");
        }
    }

    private static String requiredString(Map<String, Object> raw, String key) {
        Object value = raw.get(key);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return (String) value;
    }

    private static String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }
}
