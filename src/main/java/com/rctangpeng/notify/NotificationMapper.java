package com.rctangpeng.notify;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class NotificationMapper {
    private NotificationMapper() {
    }

    public static Map<String, Object> toMap(Notification item) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", item.id);
        map.put("idempotency_key", item.idempotencyKey);
        map.put("method", item.method);
        map.put("target_url", item.targetUrl);
        map.put("headers", new LinkedHashMap<String, String>(item.headers));
        map.put("body", item.body);
        map.put("status", item.status.name());
        map.put("attempts", item.attempts);
        map.put("max_attempts", item.maxAttempts);
        map.put("next_attempt_at", item.nextAttemptAt);
        map.put("last_error", item.lastError);
        map.put("response_status", item.responseStatus);
        map.put("created_at", item.createdAt);
        map.put("updated_at", item.updatedAt);
        map.put("delivered_at", item.deliveredAt);
        List<Object> attempts = new ArrayList<Object>();
        for (DeliveryAttempt attempt : item.deliveryAttempts) {
            attempts.add(attemptToMap(attempt));
        }
        map.put("delivery_attempts", attempts);
        return map;
    }

    @SuppressWarnings("unchecked")
    public static Notification fromMap(Map<String, Object> map) {
        Notification item = new Notification();
        item.id = string(map.get("id"));
        item.idempotencyKey = string(map.get("idempotency_key"));
        item.method = string(map.get("method"));
        item.targetUrl = string(map.get("target_url"));
        item.headers = new LinkedHashMap<String, String>();
        Object headers = map.get("headers");
        if (headers instanceof Map) {
            for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) headers).entrySet()) {
                item.headers.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
        }
        item.body = string(map.get("body"));
        item.status = NotificationStatus.valueOf(string(map.get("status")));
        item.attempts = integer(map.get("attempts"));
        item.maxAttempts = integer(map.get("max_attempts"));
        item.nextAttemptAt = lng(map.get("next_attempt_at"));
        item.lastError = string(map.get("last_error"));
        item.responseStatus = map.get("response_status") == null ? null : integer(map.get("response_status"));
        item.createdAt = lng(map.get("created_at"));
        item.updatedAt = lng(map.get("updated_at"));
        item.deliveredAt = map.get("delivered_at") == null ? null : lng(map.get("delivered_at"));
        item.deliveryAttempts = new ArrayList<DeliveryAttempt>();
        Object attempts = map.get("delivery_attempts");
        if (attempts instanceof List) {
            for (Object attempt : (List<Object>) attempts) {
                if (attempt instanceof Map) {
                    item.deliveryAttempts.add(attemptFromMap((Map<String, Object>) attempt));
                }
            }
        }
        return item;
    }

    public static Map<String, Object> response(Notification item, boolean created) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("notification_id", item.id);
        map.put("created", created);
        map.put("status", item.status.name());
        return map;
    }

    private static Map<String, Object> attemptToMap(DeliveryAttempt attempt) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("attempt_no", attempt.attemptNo);
        map.put("started_at", attempt.startedAt);
        map.put("finished_at", attempt.finishedAt);
        map.put("success", attempt.success);
        map.put("status_code", attempt.statusCode);
        map.put("error", attempt.error);
        return map;
    }

    private static DeliveryAttempt attemptFromMap(Map<String, Object> map) {
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.attemptNo = integer(map.get("attempt_no"));
        attempt.startedAt = lng(map.get("started_at"));
        attempt.finishedAt = lng(map.get("finished_at"));
        attempt.success = Boolean.TRUE.equals(map.get("success"));
        attempt.statusCode = map.get("status_code") == null ? null : integer(map.get("status_code"));
        attempt.error = string(map.get("error"));
        return attempt;
    }

    private static String string(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static int integer(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : Integer.parseInt(String.valueOf(value));
    }

    private static long lng(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : Long.parseLong(String.valueOf(value));
    }
}
