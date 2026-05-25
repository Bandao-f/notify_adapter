package com.rctangpeng.notify;

public final class DeliveryResult {
    public final boolean success;
    public final boolean retryable;
    public final Integer statusCode;
    public final String error;

    private DeliveryResult(boolean success, boolean retryable, Integer statusCode, String error) {
        this.success = success;
        this.retryable = retryable;
        this.statusCode = statusCode;
        this.error = error;
    }

    public static DeliveryResult success(int statusCode) {
        return new DeliveryResult(true, false, statusCode, null);
    }

    public static DeliveryResult retryable(Integer statusCode, String error) {
        return new DeliveryResult(false, true, statusCode, error);
    }

    public static DeliveryResult failed(Integer statusCode, String error) {
        return new DeliveryResult(false, false, statusCode, error);
    }
}
