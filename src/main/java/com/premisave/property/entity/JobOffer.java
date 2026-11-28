package com.premisave.property.entity;

import com.premisave.property.enums.JobParty;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** One price put forward by the customer or the technician while they agree a price. */
@Data
public class JobOffer {

    public enum State {
        /** The latest offer, waiting for the other side. */
        PENDING,
        ACCEPTED,
        /** Replaced by a newer offer. */
        SUPERSEDED
    }

    private String id = UUID.randomUUID().toString();
    private JobParty by;
    private BigDecimal amount;
    private String message;
    private State state = State.PENDING;
    private LocalDateTime at = LocalDateTime.now();
}
