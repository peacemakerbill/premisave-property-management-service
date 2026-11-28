package com.premisave.property.service;

import com.premisave.property.dto.technician.TechnicianDtos.EventView;
import com.premisave.property.dto.technician.TechnicianDtos.JobView;
import com.premisave.property.dto.technician.TechnicianDtos.OfferView;
import com.premisave.property.entity.JobOffer;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.enums.JobParty;
import com.premisave.property.enums.JobPaymentStatus;
import com.premisave.property.enums.JobStatus;

import java.util.ArrayList;
import java.util.List;

/** Turns a job into what one side of it sees, including the actions that side can take right now. */
final class TechnicianJobMapper {

    private TechnicianJobMapper() {
    }

    /** The side of the job a user is on, or null for anyone else (an administrator reading it). */
    static JobParty partyOf(TechnicianJob job, String userId) {
        if (userId == null) {
            return null;
        }
        if (userId.equals(job.getCustomerUserId())) {
            return JobParty.CUSTOMER;
        }
        if (userId.equals(job.getTechnicianUserId())) {
            return JobParty.TECHNICIAN;
        }
        return null;
    }

    /** The newest offer that has not been answered, if any. */
    static JobOffer pendingOffer(TechnicianJob job) {
        for (int i = job.getOffers().size() - 1; i >= 0; i--) {
            JobOffer offer = job.getOffers().get(i);
            if (offer.getState() == JobOffer.State.PENDING) {
                return offer;
            }
        }
        return null;
    }

    static List<String> actions(TechnicianJob job, JobParty party) {
        List<String> out = new ArrayList<>();
        if (party == null) {
            return out;
        }
        JobOffer pending = pendingOffer(job);
        boolean otherMadePending = pending != null && pending.getBy() != party;
        JobStatus status = job.getStatus();

        if (party == JobParty.CUSTOMER) {
            switch (status) {
                case REQUESTED -> {
                    out.add("COUNTER");
                    out.add("CANCEL");
                }
                case NEGOTIATING -> {
                    if (otherMadePending) {
                        out.add("ACCEPT_OFFER");
                    }
                    out.add("COUNTER");
                    out.add("CANCEL");
                }
                case AGREED -> out.add("CANCEL");
                case WORK_DONE -> out.add("PAY");
                case COMPLETED -> {
                    if (job.getRatingStars() == null) {
                        out.add("RATE");
                    }
                }
                default -> {
                }
            }
        } else {
            switch (status) {
                case REQUESTED -> {
                    out.add("QUOTE");
                    out.add("DECLINE");
                }
                case NEGOTIATING -> {
                    if (otherMadePending) {
                        out.add("ACCEPT_OFFER");
                    }
                    out.add("QUOTE");
                    out.add("DECLINE");
                }
                case AGREED -> {
                    out.add("START");
                    out.add("DONE");
                    out.add("DECLINE");
                }
                case IN_PROGRESS -> out.add("DONE");
                default -> {
                }
            }
        }
        return out;
    }

    static JobView view(TechnicianJob job, JobParty party) {
        List<OfferView> offers = job.getOffers().stream().map(o -> offer(job, o)).toList();
        JobOffer pending = pendingOffer(job);
        OfferView latest = pending != null ? offer(job, pending)
                : offers.isEmpty() ? null : offers.get(offers.size() - 1);
        List<EventView> events = job.getEvents().stream()
                .map(e -> new EventView(e.getStatus(), e.getText(), e.getActorName(), e.getAt()))
                .toList();

        String otherId = party == JobParty.CUSTOMER ? job.getTechnicianUserId()
                : party == JobParty.TECHNICIAN ? job.getCustomerUserId() : null;
        String otherName = party == JobParty.CUSTOMER ? job.getTechnicianName()
                : party == JobParty.TECHNICIAN ? job.getCustomerName() : null;

        return new JobView(
                job.getId(),
                job.getReference(),
                job.getStatus(),
                job.getStatus().getLabel(),
                job.getStatus().getDescription(),
                party,
                otherId,
                otherName,
                job.getCustomerUserId(),
                job.getCustomerName(),
                job.getCustomerType(),
                job.getTechnicianUserId(),
                job.getTechnicianName(),
                job.getCategory(),
                job.getTitle(),
                job.getDescription(),
                job.getUrgency(),
                job.getUrgency() == null ? null : job.getUrgency().getLabel(),
                job.getPreferredAt(),
                job.getBudget(),
                job.getPropertyId(),
                job.getPropertyTitle(),
                job.getRentalUnitId(),
                job.getUnitNumber(),
                job.getMaintenanceId(),
                job.getAddress(),
                job.getLatitude(),
                job.getLongitude(),
                offers,
                latest,
                events,
                job.getAgreedAmount(),
                job.getCurrency(),
                job.getPaymentStatus() == null ? JobPaymentStatus.NONE : job.getPaymentStatus(),
                job.getPaymentFailureReason(),
                job.getPaidAt(),
                job.getCompletionNote(),
                job.getDeclineReason(),
                job.getCancelReason(),
                job.getRatingStars(),
                job.getRatingComment(),
                actions(job, party),
                job.getCreatedAt(),
                job.getAgreedAt(),
                job.getStartedAt(),
                job.getDoneAt(),
                job.getUpdatedAt());
    }

    private static OfferView offer(TechnicianJob job, JobOffer o) {
        String name = o.getBy() == JobParty.CUSTOMER ? job.getCustomerName() : job.getTechnicianName();
        return new OfferView(o.getId(), o.getBy(), name, o.getAmount(), o.getMessage(), o.getState().name(), o.getAt());
    }
}
