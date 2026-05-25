package com.rctangpeng.notify;

import java.util.LinkedHashMap;
import java.util.Map;

public final class NotificationRequest {
    public String idempotencyKey;
    public String method = "POST";
    public String targetUrl;
    public Map<String, String> headers = new LinkedHashMap<String, String>();
    public String body = "";
    public int maxAttempts = 8;
}
