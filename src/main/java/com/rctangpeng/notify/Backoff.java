package com.rctangpeng.notify;

import java.util.concurrent.ThreadLocalRandom;

public final class Backoff {
    private Backoff() {
    }

    public static long nextDelayMillis(int attempts) {
        long baseSeconds = Math.min(300L, 1L << Math.min(attempts, 8));
        long jitterMillis = ThreadLocalRandom.current().nextLong(0L, 500L);
        return baseSeconds * 1000L + jitterMillis;
    }
}
