package com.neirah.servicedesk.request;

import java.time.Instant;

public record RequestView(
        long id, String reference, String clientRequestId,
        long customerId, String customerName, long locationId, String locationLabel, String locationAddress,
        Category category, String title, String description, Priority priority, Status status,
        Long technicianId, String technicianName,
        Instant createdAt, Instant dueAt, Instant resolvedAt, String resolutionNotes, Instant closedAt,
        SlaState slaState, boolean overdue, int version) {}
