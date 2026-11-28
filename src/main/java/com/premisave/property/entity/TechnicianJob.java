package com.premisave.property.entity;

import com.premisave.property.enums.JobCustomerType;
import com.premisave.property.enums.JobPaymentStatus;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.enums.JobUrgency;
import lombok.Data;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A repair or maintenance job that a home owner or a tenant gives to a technician.
 *
 * The technician quotes a price, the customer accepts or counters (by message or call as well), and when the work is
 * done the customer pays the technician straight from their Premisave wallet. Technician accounts, skills and ratings
 * live in the auth service; only the technician's user id is kept here.
 */
@Data
@Document(collection = "technician_jobs")
public class TechnicianJob {

    @Id
    private String id;

    @Version
    private Long version;

    /** Short reference to quote in messages, for example MJ-4F8K2Q. */
    private String reference;

    // People
    private String customerUserId;
    private String customerName;
    private JobCustomerType customerType = JobCustomerType.OTHER;
    private String technicianUserId;
    private String technicianName;

    // The work
    private String category;
    private String title;
    private String description;
    private JobUrgency urgency = JobUrgency.NORMAL;
    private LocalDateTime preferredAt;
    /** What the customer hopes to pay, if they said. */
    private BigDecimal budget;

    // Where
    private String propertyId;
    private String propertyTitle;
    private String rentalUnitId;
    private String unitNumber;
    /** The tenant's maintenance request this job answers, if any. */
    private String maintenanceId;
    private String address;
    private Double latitude;
    private Double longitude;

    // Progress
    private JobStatus status = JobStatus.REQUESTED;
    private List<JobOffer> offers = new ArrayList<>();
    private List<JobEvent> events = new ArrayList<>();
    private String declineReason;
    private String cancelReason;
    private String completionNote;
    private LocalDateTime agreedAt;
    private LocalDateTime startedAt;
    private LocalDateTime doneAt;

    // Money
    private BigDecimal agreedAmount;
    private String currency;
    private JobPaymentStatus paymentStatus = JobPaymentStatus.NONE;
    /** Wallet reference: PRJ-{job id}. One per job, so a retry can never pay twice. */
    private String paymentReference;
    private String walletTransactionId;
    private String paymentFailureReason;
    private LocalDateTime paidAt;
    /** The technician's job counter in the auth service has been increased for this job. */
    private boolean completionCounted;

    // Rating
    private Integer ratingStars;
    private String ratingComment;
    private LocalDateTime ratedAt;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;
}
