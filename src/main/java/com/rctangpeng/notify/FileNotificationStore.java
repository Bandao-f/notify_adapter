package com.rctangpeng.notify;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class FileNotificationStore implements NotificationStore {
    private final File file;
    private final Clock clock;
    private final Map<String, Notification> byId = new LinkedHashMap<String, Notification>();
    private final Map<String, String> byIdempotencyKey = new LinkedHashMap<String, String>();

    FileNotificationStore(File file, Clock clock) throws IOException {
        this.file = file;
        this.clock = clock;
        load();
    }

    public synchronized CreateResult create(NotificationRequest request) throws IOException {
        if (request.idempotencyKey != null) {
            String existingId = byIdempotencyKey.get(request.idempotencyKey);
            if (existingId != null) {
                return new CreateResult(copy(byId.get(existingId)), false);
            }
        }
        Notification item = Notification.fromRequest(request, clock);
        byId.put(item.id, item);
        if (item.idempotencyKey != null) {
            byIdempotencyKey.put(item.idempotencyKey, item.id);
        }
        persist();
        return new CreateResult(copy(item), true);
    }

    public synchronized Notification get(String id) {
        Notification item = byId.get(id);
        return item == null ? null : copy(item);
    }

    public synchronized List<Notification> listRecent(int limit) {
        List<Notification> items = new ArrayList<Notification>();
        for (Notification item : byId.values()) {
            items.add(copy(item));
        }
        Collections.sort(items, new Comparator<Notification>() {
            public int compare(Notification left, Notification right) {
                return Long.compare(right.createdAt, left.createdAt);
            }
        });
        if (items.size() > limit) {
            return new ArrayList<Notification>(items.subList(0, limit));
        }
        return items;
    }

    public synchronized List<Notification> claimDue(int limit, long nowMillis) throws IOException {
        List<Notification> due = new ArrayList<Notification>();
        for (Notification item : byId.values()) {
            if ((item.status == NotificationStatus.PENDING || item.status == NotificationStatus.RETRY)
                    && item.nextAttemptAt <= nowMillis) {
                due.add(item);
            }
        }
        Collections.sort(due, new Comparator<Notification>() {
            public int compare(Notification left, Notification right) {
                return Long.compare(left.nextAttemptAt, right.nextAttemptAt);
            }
        });
        List<Notification> claimed = new ArrayList<Notification>();
        for (Notification item : due) {
            if (claimed.size() >= limit) {
                break;
            }
            item.status = NotificationStatus.PROCESSING;
            item.updatedAt = nowMillis;
            claimed.add(copy(item));
        }
        if (!claimed.isEmpty()) {
            persist();
        }
        return claimed;
    }

    public synchronized void markDelivered(String id, DeliveryAttempt attempt, int statusCode, long nowMillis) throws IOException {
        Notification item = require(id);
        item.attempts = attempt.attemptNo;
        item.status = NotificationStatus.DELIVERED;
        item.responseStatus = statusCode;
        item.lastError = null;
        item.deliveredAt = nowMillis;
        item.updatedAt = nowMillis;
        item.deliveryAttempts.add(attempt);
        persist();
    }

    public synchronized void markFailed(String id, DeliveryAttempt attempt, DeliveryResult result, long nowMillis) throws IOException {
        Notification item = require(id);
        item.attempts = attempt.attemptNo;
        item.responseStatus = result.statusCode;
        item.lastError = result.error;
        if (result.retryable && item.attempts < item.maxAttempts) {
            item.status = NotificationStatus.RETRY;
            item.nextAttemptAt = nowMillis + Backoff.nextDelayMillis(item.attempts);
        } else if (result.retryable) {
            item.status = NotificationStatus.DEAD_LETTER;
        } else {
            item.status = NotificationStatus.FAILED;
        }
        item.updatedAt = nowMillis;
        item.deliveryAttempts.add(attempt);
        persist();
    }

    @SuppressWarnings("unchecked")
    private void load() throws IOException {
        if (!file.exists() || file.length() == 0) {
            return;
        }
        byte[] bytes = readAllBytes(file);
        Object parsed = SimpleJson.parse(new String(bytes, StandardCharsets.UTF_8));
        if (!(parsed instanceof List)) {
            throw new IOException("store file must contain a JSON array");
        }
        for (Object value : (List<Object>) parsed) {
            if (!(value instanceof Map)) {
                continue;
            }
            Notification item = NotificationMapper.fromMap((Map<String, Object>) value);
            byId.put(item.id, item);
            if (item.idempotencyKey != null) {
                byIdempotencyKey.put(item.idempotencyKey, item.id);
            }
        }
    }

    private void persist() throws IOException {
        File parent = file.getParentFile();
        if (parent != null) {
            Files.createDirectories(parent.toPath());
        }
        List<Object> payload = new ArrayList<Object>();
        for (Notification item : byId.values()) {
            payload.add(NotificationMapper.toMap(item));
        }
        File tmp = new File(file.getAbsolutePath() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(SimpleJson.stringify(payload).getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
        if (file.exists() && !file.delete()) {
            throw new IOException("failed to replace store file: " + file);
        }
        if (!tmp.renameTo(file)) {
            throw new IOException("failed to move temp store file into place: " + file);
        }
    }

    private Notification require(String id) {
        Notification item = byId.get(id);
        if (item == null) {
            throw new IllegalArgumentException("notification not found: " + id);
        }
        return item;
    }

    private Notification copy(Notification item) {
        return NotificationMapper.fromMap(NotificationMapper.toMap(item));
    }

    private static byte[] readAllBytes(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int read = in.read(data, offset, data.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
            return data;
        } finally {
            in.close();
        }
    }
}
