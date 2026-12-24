package com.neirah.servicedesk.request;

import java.time.Duration;
import java.time.Instant;

/** SLA policy: calendar hours counted from creation time (UTC), including nights and weekends. */
public enum Priority {
    URGENT(4), NORMAL(24), LOW(72);

    private final Duration allowed;

    Priority(int hours) { this.allowed = Duration.ofHours(hours); }

    public Instant dueAt(Instant createdAt) { return createdAt.plus(allowed); }
}
