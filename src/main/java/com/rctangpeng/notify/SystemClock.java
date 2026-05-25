package com.rctangpeng.notify;

public final class SystemClock implements Clock {
    public long nowMillis() {
        return System.currentTimeMillis();
    }
}
