package com.premisave.property.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Where a technician job is. The usual path is
 * REQUESTED, NEGOTIATING, AGREED, IN_PROGRESS, WORK_DONE, COMPLETED.
 */
public enum JobStatus {
    /** The customer asked a technician. Waiting for a price. */
    REQUESTED("Waiting for the technician", "The technician has been asked and will reply with a price."),
    /** Offers are going back and forth. */
    NEGOTIATING("Agreeing a price", "A price is being agreed. Message or call to settle it faster."),
    /** Both sides accepted the same price. */
    AGREED("Price agreed", "The price is agreed. The technician will start the work."),
    IN_PROGRESS("Work in progress", "The technician is doing the work."),
    /** The technician says it is finished and waits for the customer to check and pay. */
    WORK_DONE("Waiting for payment", "The work is done. Check it, then pay the technician."),
    /** Paid. The customer can now rate the work. */
    COMPLETED("Completed and paid", "The technician has been paid."),
    DECLINED("Declined", "The technician could not take this job."),
    CANCELLED("Cancelled", "The customer cancelled this job.");

    private final String label;
    private final String description;

    JobStatus(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    /** Jobs that still need someone to do something. */
    public static final Set<JobStatus> OPEN = EnumSet.of(REQUESTED, NEGOTIATING, AGREED, IN_PROGRESS, WORK_DONE);

    /** Jobs where a technician has committed time to the work. */
    public static final Set<JobStatus> COMMITTED = EnumSet.of(AGREED, IN_PROGRESS, WORK_DONE);

    public boolean isOpen() {
        return OPEN.contains(this);
    }
}
