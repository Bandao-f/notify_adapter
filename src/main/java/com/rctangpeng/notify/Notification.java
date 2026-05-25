package com.rctangpeng.notify;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Notification {
    public String id = UUID.randomUUID().toString();
    public String idempotencyKey;
    public String method;
    public String targetUrl;
    public Map<String, String> headers = new LinkedHashMap<String, String>();
    public String body;
    public NotificationStatus status = NotificationStatus.PENDING;
    public int attempts;
    public int maxAttempts;
    public long nextAttemptAt;
    public String lastError;
    public Integer responseStatus;
    public long createdAt;
    public long updatedAt;
    public Long deliveredAt;
    public List<DeliveryAttempt> deliveryAttempts = new ArrayList<DeliveryAttempt>();

    public static Notification fromRequest(NotificationRequest request, Clock clock) {
        Notification item = new Notification();
        long now = clock.nowMillis();
        item.idempotencyKey = request.idempotencyKey;
        item.method = request.method;
        item.targetUrl = request.targetUrl;
        item.headers.putAll(request.headers);
        item.body = request.body;
        item.maxAttempts = request.maxAttempts;
        item.nextAttemptAt = now;
        item.createdAt = now;
        item.updatedAt = now;
        return item;
    }
}
