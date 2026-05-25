package com.rctangpeng.notify;

public final class CreateResult {
    public final Notification notification;
    public final boolean created;

    public CreateResult(Notification notification, boolean created) {
        this.notification = notification;
        this.created = created;
    }
}
