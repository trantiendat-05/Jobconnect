package com.jobconnect.common.service;

/** An expected domain failure that an API exception handler can map to its HTTP status. */
public class DomainException extends RuntimeException {
    private final int status;

    public DomainException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
