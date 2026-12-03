package com.premisave.property.exception;

/** The picture folder cannot be read or written right now. Mapped to HTTP 503 by GlobalExceptionHandler. */
public class StorageUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public StorageUnavailableException(String message) {
        super(message);
    }

    public StorageUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
