package com.rctangpeng.notify;

import java.io.File;
import java.io.IOException;
import java.util.List;

public interface NotificationStore {
    CreateResult create(NotificationRequest request) throws IOException;

    Notification get(String id);

    List<Notification> listRecent(int limit);

    List<Notification> claimDue(int limit, long nowMillis) throws IOException;

    void markDelivered(String id, DeliveryAttempt attempt, int statusCode, long nowMillis) throws IOException;

    void markFailed(String id, DeliveryAttempt attempt, DeliveryResult result, long nowMillis) throws IOException;

    static NotificationStore file(File file, Clock clock) throws IOException {
        return new FileNotificationStore(file, clock);
    }
}
