package com.neirah.servicedesk.request;

import java.time.Instant;

public enum SlaState {
    ON_TRACK, DUE_NOW, OVERDUE, MET, MISSED;

    /** At the exact due instant a request is due, not overdue. Finished work is never overdue. */
    public static SlaState of(Status status, Instant dueAt, Instant resolvedAt, Instant now) {
        if (status.isDone()) return resolvedAt.isAfter(dueAt) ? MISSED : MET;
        if (now.isAfter(dueAt)) return OVERDUE;
        return now.equals(dueAt) ? DUE_NOW : ON_TRACK;
    }
}
