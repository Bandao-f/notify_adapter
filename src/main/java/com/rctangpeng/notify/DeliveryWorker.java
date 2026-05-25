package com.rctangpeng.notify;

import java.io.IOException;
import java.util.List;

public final class DeliveryWorker {
    private final NotificationStore store;
    private final HttpDispatcher dispatcher;
    private final Clock clock;
    private final int batchSize;

    public DeliveryWorker(NotificationStore store, HttpDispatcher dispatcher, Clock clock, int batchSize) {
        this.store = store;
        this.dispatcher = dispatcher;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    public int runOnce() throws IOException {
        List<Notification> due = store.claimDue(batchSize, clock.nowMillis());
        for (Notification item : due) {
            deliverOne(item);
        }
        return due.size();
    }

    private void deliverOne(Notification item) throws IOException {
        long startedAt = clock.nowMillis();
        DeliveryResult result = dispatcher.deliver(item);
        long finishedAt = clock.nowMillis();
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.attemptNo = item.attempts + 1;
        attempt.startedAt = startedAt;
        attempt.finishedAt = finishedAt;
        attempt.success = result.success;
        attempt.statusCode = result.statusCode;
        attempt.error = result.error;
        if (result.success) {
            store.markDelivered(item.id, attempt, result.statusCode, finishedAt);
        } else {
            store.markFailed(item.id, attempt, result, finishedAt);
        }
    }
}
