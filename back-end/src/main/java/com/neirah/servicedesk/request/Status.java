package com.neirah.servicedesk.request;

public enum Status {
    NEW, TRIAGED, ASSIGNED, RESOLVED, CLOSED;

    public boolean isDone() { return this == RESOLVED || this == CLOSED; }
}
