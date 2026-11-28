package com.premisave.property.exception;

/** The picture folder cannot be read or written right now. Mapped to HTTP 503 by GlobalExceptionHandler. */
@SuppressWarnings("serial")
public class StorageUnavailableException extends RuntimeException {
    public StorageUnavailableException(String message) {
        super(message);
    }

    public StorageUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
