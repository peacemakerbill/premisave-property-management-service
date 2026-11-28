package com.premisave.property.dto.technician;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.premisave.property.enums.JobCustomerType;
import com.premisave.property.enums.JobParty;
import com.premisave.property.enums.JobPaymentStatus;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.enums.JobUrgency;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Everything the technician and job endpoints send and receive. */
public final class TechnicianDtos {

    private TechnicianDtos() {
    }

    // ------------------------------------------------------------------
    // What the auth service sends about technicians
    // ------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SkillDto(String name, String level, String levelLabel, Integer years) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TechnicianDto(
            String userId,
            String fullName,
            String profilePictureUrl,
            boolean identityVerified,
            String headline,
            String bio,
            String businessName,
            Integer yearsExperience,
            List<String> categories,
            List<SkillDto> skills,
            String city,
            String country,
            Integer serviceRadiusKm,
            String availability,
            String availabilityLabel,
            String availabilityNote,
            BigDecimal callOutFee,
            BigDecimal hourlyRate,
            String currency,
            double ratingAverage,
            int ratingCount,
            int jobsCompleted,
            Double distanceKm,
            boolean withinServiceArea,
            LocalDateTime memberSince) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PageDto<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TechnicianReviewDto(String id, String raterName, int stars, String comment, LocalDateTime createdAt) {
    }

    /** Body sent to the auth service when a customer rates a job. */
    public record RatingCall(String jobId, String raterId, String raterName, int stars, String comment) {
    }

    // ------------------------------------------------------------------
    // Finding technicians
    // ------------------------------------------------------------------

    /**
     * A technician as a customer sees them in search: who they are, how far, and whether they can start soon.
     * {@code readyNow} means available and not already committed to too many jobs.
     */
    public record TechnicianCard(TechnicianDto technician, int activeJobs, boolean readyNow, String readyLabel) {
    }

    public record TechnicianDetail(TechnicianCard card, List<TechnicianReviewDto> reviews) {
    }

    // ------------------------------------------------------------------
    // Requests
    // ------------------------------------------------------------------

    public record CreateJobRequest(
            @NotBlank String technicianId,
            @NotBlank @Size(max = 40) String category,
            @NotBlank @Size(min = 3, max = 120) String title,
            @Size(max = 1500) String description,
            JobUrgency urgency,
            LocalDateTime preferredAt,
            @DecimalMin(value = "0.01") BigDecimal budget,
            /* Set when this job answers a tenant's maintenance request */
            String maintenanceId,
            String propertyId,
            String rentalUnitId,
            @Size(max = 200) String address,
            @Min(-90) @Max(90) Double latitude,
            @Min(-180) @Max(180) Double longitude) {
    }

    public record OfferRequest(
            @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
            @Size(max = 500) String message) {
    }

    public record ReasonRequest(@Size(max = 500) String reason) {
    }

    public record DoneRequest(@Size(max = 500) String note) {
    }

    public record RateRequest(
            @Min(1) @Max(5) int stars,
            @Size(max = 600) String comment) {
    }

    // ------------------------------------------------------------------
    // Jobs
    // ------------------------------------------------------------------

    public record OfferView(String id, JobParty by, String byName, BigDecimal amount, String message, String state,
                            LocalDateTime at) {
    }

    public record EventView(JobStatus status, String text, String actorName, LocalDateTime at) {
    }

    /**
     * One job, for either side. {@code actions} lists what the caller can do right now, using the names QUOTE (send or
     * revise a price), COUNTER (the customer's version of the same), ACCEPT_OFFER, DECLINE, CANCEL, START, DONE, PAY and
     * RATE, so the app never has to repeat the rules.
     */
    public record JobView(
            String id,
            String reference,
            JobStatus status,
            String statusLabel,
            String statusDescription,
            JobParty yourParty,
            String otherPartyId,
            String otherPartyName,
            String customerUserId,
            String customerName,
            JobCustomerType customerType,
            String technicianUserId,
            String technicianName,
            String category,
            String title,
            String description,
            JobUrgency urgency,
            String urgencyLabel,
            LocalDateTime preferredAt,
            BigDecimal budget,
            String propertyId,
            String propertyTitle,
            String rentalUnitId,
            String unitNumber,
            String maintenanceId,
            String address,
            Double latitude,
            Double longitude,
            List<OfferView> offers,
            OfferView latestOffer,
            List<EventView> events,
            BigDecimal agreedAmount,
            String currency,
            JobPaymentStatus paymentStatus,
            String paymentFailureReason,
            LocalDateTime paidAt,
            String completionNote,
            String declineReason,
            String cancelReason,
            Integer ratingStars,
            String ratingComment,
            List<String> actions,
            LocalDateTime createdAt,
            LocalDateTime agreedAt,
            LocalDateTime startedAt,
            LocalDateTime doneAt,
            LocalDateTime updatedAt) {
    }

    // ------------------------------------------------------------------
    // The technician's dashboard
    // ------------------------------------------------------------------

    public record MonthEarning(String month, String label, BigDecimal amount, int jobs) {
    }

    public record TechnicianDashboard(
            String availability,
            String availabilityLabel,
            double ratingAverage,
            int ratingCount,
            int jobsCompleted,
            int newRequests,
            int negotiating,
            int toStart,
            int inProgress,
            int awaitingPayment,
            int completed,
            BigDecimal earningsTotal,
            BigDecimal earningsThisMonth,
            BigDecimal awaitingAmount,
            String currency,
            List<MonthEarning> months,
            List<JobView> upNext,
            List<TechnicianReviewDto> recentReviews) {
    }

    /** The customer's side: how many jobs and what they need to act on. */
    public record CustomerSummary(int open, int needsYourReply, int waitingToBePaid, int toRate, int completed,
                                  BigDecimal totalPaid, String currency) {
    }
}
