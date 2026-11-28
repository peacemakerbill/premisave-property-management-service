package com.premisave.property.enums;

public enum JobPaymentStatus {
    NONE,
    /** A payment was started and its result is not confirmed. A retry is safe: the wallet pays once per job. */
    PENDING,
    PAID,
    FAILED
}
