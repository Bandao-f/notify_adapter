package com.rctangpeng.notify;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class HttpDispatcher {
    private final int timeoutMillis;

    public HttpDispatcher(int timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    public DeliveryResult deliver(Notification item) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(item.targetUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(timeoutMillis);
            conn.setReadTimeout(timeoutMillis);
            conn.setRequestMethod(item.method);
            conn.setInstanceFollowRedirects(false);
            for (Map.Entry<String, String> header : item.headers.entrySet()) {
                conn.setRequestProperty(header.getKey(), header.getValue());
            }
            byte[] body = item.body == null ? new byte[0] : item.body.getBytes(StandardCharsets.UTF_8);
            if (body.length > 0 && !"GET".equals(item.method)) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Length", String.valueOf(body.length));
                OutputStream out = conn.getOutputStream();
                try {
                    out.write(body);
                } finally {
                    out.close();
                }
            }
            int status = conn.getResponseCode();
            if (status >= 200 && status < 300) {
                return DeliveryResult.success(status);
            }
            if (isRetryable(status)) {
                return DeliveryResult.retryable(status, "retryable HTTP status: " + status);
            }
            return DeliveryResult.failed(status, "non-retryable HTTP status: " + status);
        } catch (IOException exc) {
            return DeliveryResult.retryable(null, exc.getClass().getSimpleName() + ": " + exc.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private boolean isRetryable(int status) {
        return status == 408 || status == 425 || status == 429 || status >= 500;
    }
}
