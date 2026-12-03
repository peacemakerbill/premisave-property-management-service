package com.premisave.property.exception;

// The caller is signed in but is not allowed to touch this record (HTTP 403).
// UnauthorizedException (401) stays for "not signed in".
public class ForbiddenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ForbiddenException(String message) {
        super(message);
    }
}
