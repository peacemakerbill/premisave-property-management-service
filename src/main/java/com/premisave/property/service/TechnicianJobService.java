package com.premisave.property.service;

import com.premisave.property.dto.response.UserDto;
import com.premisave.property.dto.technician.TechnicianDtos.CreateJobRequest;
import com.premisave.property.dto.technician.TechnicianDtos.JobView;
import com.premisave.property.dto.technician.TechnicianDtos.OfferRequest;
import com.premisave.property.dto.technician.TechnicianDtos.RateRequest;
import com.premisave.property.dto.technician.TechnicianDtos.RatingCall;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDto;
import com.premisave.property.entity.Address;
import com.premisave.property.entity.GeoLocation;
import com.premisave.property.entity.JobEvent;
import com.premisave.property.entity.JobOffer;
import com.premisave.property.entity.Maintenance;
import com.premisave.property.entity.Property;
import com.premisave.property.entity.RentalUnit;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.enums.JobCustomerType;
import com.premisave.property.enums.JobParty;
import com.premisave.property.enums.JobPaymentStatus;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.enums.JobUrgency;
import com.premisave.property.enums.MaintenanceStatus;
import com.premisave.property.exception.BadRequestException;
import com.premisave.property.exception.ConflictException;
import com.premisave.property.exception.ForbiddenException;
import com.premisave.property.exception.ResourceNotFoundException;
import com.premisave.property.exception.ServiceOfflineException;
import com.premisave.property.exception.WalletServiceException;
import com.premisave.property.repository.MaintenanceRequestRepository;
import com.premisave.property.repository.PropertyRepository;
import com.premisave.property.repository.RentalUnitRepository;
import com.premisave.property.repository.TechnicianJobRepository;
import com.premisave.property.security.AccessGuard;
import com.premisave.property.util.MoneyUtils;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * The life of a technician job, from the customer's request to the technician's payment and the customer's rating.
 *
 * Every rule about who may do what, and when, is here. A customer is a home owner or a tenant. The technician and the
 * customer agree a price by trading offers (and by messaging or calling each other), the technician does the work and
 * says it is done, and the customer pays from their wallet straight to the technician.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TechnicianJobService {

    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("100000000");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TechnicianJobRepository jobs;
    private final MaintenanceRequestRepository maintenanceRepository;
    private final RentalUnitRepository rentalUnitRepository;
    private final PropertyRepository propertyRepository;
    private final AccessGuard guard;
    private final TechnicianAuthGateway gateway;
    private final JobPaymentService payments;
    private final JobNotificationService notifications;

    // ------------------------------------------------------------------
    // Creating and reading
    // ------------------------------------------------------------------

    public JobView create(CreateJobRequest r) {
        String userId = guard.currentUserId();
        if (guard.isTechnician()) {
            throw new ForbiddenException("Technician accounts take jobs, they can't hire. Use a client or home owner account to request work.");
        }
        if (userId.equals(r.technicianId())) {
            throw new BadRequestException("You can't give a job to yourself");
        }

        Place place = resolvePlace(r);
        if (place.latitude == null && place.longitude == null && isBlank(place.address)) {
            throw new BadRequestException("Say where the work is: choose the property, drop a pin or type an address");
        }

        TechnicianDto technician = gateway.technician(r.technicianId(), place.latitude, place.longitude);
        String category = r.category().trim().toUpperCase(Locale.ROOT);
        if ("OFFLINE".equals(technician.availability())) {
            throw new BadRequestException(technician.fullName() + " isn't taking jobs right now. Choose another technician.");
        }
        if (technician.categories() == null || !technician.categories().contains(category)) {
            throw new BadRequestException(technician.fullName() + " doesn't do this kind of work. Choose a technician who does.");
        }

        UserDto customer = gateway.user(userId);
        String customerName = customer != null && !isBlank(customer.getFullName()) ? customer.getFullName() : "A customer";

        TechnicianJob job = new TechnicianJob();
        job.setCustomerUserId(userId);
        job.setCustomerName(customerName);
        job.setCustomerType(place.customerType);
        job.setTechnicianUserId(technician.userId());
        job.setTechnicianName(technician.fullName());
        job.setCategory(category);
        job.setTitle(clean(r.title(), 120));
        job.setDescription(clean(r.description(), 1500));
        job.setUrgency(r.urgency() == null ? JobUrgency.NORMAL : r.urgency());
        job.setPreferredAt(r.preferredAt());
        job.setBudget(r.budget() == null ? null : cleanAmount(r.budget()));
        job.setPropertyId(place.propertyId);
        job.setPropertyTitle(place.propertyTitle);
        job.setRentalUnitId(place.unitId);
        job.setUnitNumber(place.unitNumber);
        job.setMaintenanceId(place.maintenanceId);
        job.setAddress(place.address);
        job.setLatitude(place.latitude);
        job.setLongitude(place.longitude);
        job.setCurrency(MoneyUtils.CURRENCY);
        job.setStatus(JobStatus.REQUESTED);
        job.getEvents().add(new JobEvent(JobStatus.REQUESTED, "Job requested", customerName));

        TechnicianJob saved = saveNew(job);
        notifications.newRequest(saved);
        return TechnicianJobMapper.view(saved, JobParty.CUSTOMER);
    }

    public JobView get(String id) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        JobParty party = TechnicianJobMapper.partyOf(job, userId);
        if (party == null && !guard.isAdmin()) {
            throw new ForbiddenException("You do not have access to this job");
        }
        return TechnicianJobMapper.view(job, party);
    }

    /**
     * My jobs, newest first.
     *
     * @param as technician (jobs given to me), customer (jobs I asked for) or all (administrators). By default a
     *           technician sees their own work and everyone else sees what they asked for.
     */
    public List<JobView> list(String as, JobStatus status) {
        String userId = guard.currentUserId();
        String mode = as == null ? "" : as.trim().toLowerCase(Locale.ROOT);
        if (mode.isEmpty()) {
            mode = guard.isTechnician() ? "technician" : "customer";
        }
        List<TechnicianJob> found;
        switch (mode) {
            case "technician" -> found = jobs.findByTechnicianUserIdOrderByCreatedAtDesc(userId);
            case "customer" -> found = jobs.findByCustomerUserIdOrderByCreatedAtDesc(userId);
            case "all" -> {
                guard.requireAdmin();
                found = jobs.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
            }
            default -> throw new BadRequestException("as must be technician, customer or all");
        }
        return found.stream()
                .filter(j -> status == null || j.getStatus() == status)
                .map(j -> TechnicianJobMapper.view(j, TechnicianJobMapper.partyOf(j, userId)))
                .toList();
    }

    // ------------------------------------------------------------------
    // Agreeing a price
    // ------------------------------------------------------------------

    /** Either side proposes a price. A new offer replaces the one waiting. */
    public JobView offer(String id, OfferRequest r) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        JobParty party = requireParty(job, userId);
        requireStatus(job, "A price can only be proposed while the job is being arranged.",
                JobStatus.REQUESTED, JobStatus.NEGOTIATING);

        BigDecimal amount = cleanAmount(r.amount());
        JobOffer pending = TechnicianJobMapper.pendingOffer(job);
        if (pending != null) {
            pending.setState(JobOffer.State.SUPERSEDED);
        }
        JobOffer offer = new JobOffer();
        offer.setBy(party);
        offer.setAmount(amount);
        offer.setMessage(clean(r.message(), 500));
        job.getOffers().add(offer);
        job.setStatus(JobStatus.NEGOTIATING);
        job.getEvents().add(new JobEvent(JobStatus.NEGOTIATING, nameOf(job, party) + " proposed " + MoneyUtils.format(amount),
                nameOf(job, party)));

        TechnicianJob saved = save(job);
        notifications.offer(saved, party == JobParty.CUSTOMER, amount, offer.getMessage());
        return TechnicianJobMapper.view(saved, party);
    }

    /** The side that did not make the waiting offer accepts it. The price is then agreed. */
    public JobView acceptOffer(String id) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        JobParty party = requireParty(job, userId);
        requireStatus(job, "There is no price waiting to be accepted.", JobStatus.NEGOTIATING);

        JobOffer pending = TechnicianJobMapper.pendingOffer(job);
        if (pending == null) {
            throw new ConflictException("There is no price waiting to be accepted.");
        }
        if (pending.getBy() == party) {
            throw new ConflictException("You made this offer. Wait for the other side to answer, or send a new price.");
        }
        pending.setState(JobOffer.State.ACCEPTED);
        job.setAgreedAmount(MoneyUtils.round(pending.getAmount()));
        job.setAgreedAt(LocalDateTime.now());
        job.setStatus(JobStatus.AGREED);
        job.getEvents().add(new JobEvent(JobStatus.AGREED,
                "Price agreed at " + MoneyUtils.format(job.getAgreedAmount()), nameOf(job, party)));

        TechnicianJob saved = save(job);
        syncMaintenance(saved, MaintenanceStatus.IN_PROGRESS, MaintenanceStatus.PENDING);
        notifications.agreed(saved);
        return TechnicianJobMapper.view(saved, party);
    }

    // ------------------------------------------------------------------
    // Doing the work
    // ------------------------------------------------------------------

    public JobView decline(String id, String reason) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.TECHNICIAN, "Only the technician can decline this job.");
        requireStatus(job, "This job can no longer be declined.", JobStatus.REQUESTED, JobStatus.NEGOTIATING, JobStatus.AGREED);

        boolean wasAgreed = job.getStatus() == JobStatus.AGREED;
        closeOffers(job);
        job.setDeclineReason(clean(reason, 500));
        job.setStatus(JobStatus.DECLINED);
        job.getEvents().add(new JobEvent(JobStatus.DECLINED, "The technician can't take this job", job.getTechnicianName()));

        TechnicianJob saved = save(job);
        if (wasAgreed) {
            syncMaintenance(saved, MaintenanceStatus.PENDING, MaintenanceStatus.IN_PROGRESS);
        }
        notifications.declined(saved);
        return TechnicianJobMapper.view(saved, JobParty.TECHNICIAN);
    }

    public JobView cancel(String id, String reason) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.CUSTOMER, "Only the person who asked for this job can cancel it.");
        requireStatus(job, "The work has started, so this job can no longer be cancelled here. Talk to the technician.",
                JobStatus.REQUESTED, JobStatus.NEGOTIATING, JobStatus.AGREED);

        boolean wasAgreed = job.getStatus() == JobStatus.AGREED;
        closeOffers(job);
        job.setCancelReason(clean(reason, 500));
        job.setStatus(JobStatus.CANCELLED);
        job.getEvents().add(new JobEvent(JobStatus.CANCELLED, "Cancelled by " + job.getCustomerName(), job.getCustomerName()));

        TechnicianJob saved = save(job);
        if (wasAgreed) {
            syncMaintenance(saved, MaintenanceStatus.PENDING, MaintenanceStatus.IN_PROGRESS);
        }
        notifications.cancelled(saved);
        return TechnicianJobMapper.view(saved, JobParty.CUSTOMER);
    }

    public JobView start(String id) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.TECHNICIAN, "Only the technician can start this job.");
        requireStatus(job, "The job can only be started once the price is agreed.", JobStatus.AGREED);

        job.setStatus(JobStatus.IN_PROGRESS);
        job.setStartedAt(LocalDateTime.now());
        job.getEvents().add(new JobEvent(JobStatus.IN_PROGRESS, "Work started", job.getTechnicianName()));
        return TechnicianJobMapper.view(save(job), JobParty.TECHNICIAN);
    }

    /** The technician says the work is finished. The customer is asked to check it and pay. */
    public JobView done(String id, String note) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.TECHNICIAN, "Only the technician can mark this job as done.");
        requireStatus(job, "The job can only be marked done once the price is agreed and before it is paid.",
                JobStatus.AGREED, JobStatus.IN_PROGRESS);

        if (job.getStartedAt() == null) {
            job.setStartedAt(LocalDateTime.now());
        }
        job.setStatus(JobStatus.WORK_DONE);
        job.setDoneAt(LocalDateTime.now());
        job.setCompletionNote(clean(note, 500));
        job.getEvents().add(new JobEvent(JobStatus.WORK_DONE, "Work done. Waiting for the customer to check and pay",
                job.getTechnicianName()));

        TechnicianJob saved = save(job);
        notifications.workDone(saved);
        return TechnicianJobMapper.view(saved, JobParty.TECHNICIAN);
    }

    // ------------------------------------------------------------------
    // Paying and rating
    // ------------------------------------------------------------------

    /**
     * The customer pays the agreed price to the technician. Safe to repeat: a job is paid once, and a retry after a
     * timeout is matched against the wallet's own record.
     */
    public JobView pay(String id) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.CUSTOMER, "Only the person who asked for this job can pay for it.");
        if (job.getStatus() == JobStatus.COMPLETED && job.getPaymentStatus() == JobPaymentStatus.PAID) {
            return TechnicianJobMapper.view(job, JobParty.CUSTOMER);
        }
        requireStatus(job, "You can pay once the technician says the work is done.", JobStatus.WORK_DONE);

        job.setPaymentStatus(JobPaymentStatus.PENDING);
        job.setPaymentReference(JobPaymentService.referenceFor(job.getId()));
        job.setPaymentFailureReason(null);
        job = save(job);

        String transactionId;
        try {
            transactionId = payments.pay(job);
        } catch (BadRequestException e) {
            // The wallet refused (not enough money, for example). Nothing moved, and the customer can try again.
            job.setPaymentStatus(JobPaymentStatus.FAILED);
            job.setPaymentFailureReason(e.getMessage());
            saveQuietly(job);
            throw e;
        } catch (ServiceOfflineException e) {
            job.setPaymentStatus(JobPaymentStatus.NONE);
            saveQuietly(job);
            throw e;
        }
        // A WalletServiceException means the result is unknown: the job stays PENDING and a retry sorts it out.

        job.setPaymentStatus(JobPaymentStatus.PAID);
        job.setWalletTransactionId(transactionId);
        job.setPaidAt(LocalDateTime.now());
        job.setStatus(JobStatus.COMPLETED);
        job.getEvents().add(new JobEvent(JobStatus.COMPLETED,
                MoneyUtils.format(job.getAgreedAmount()) + " paid to " + job.getTechnicianName(), job.getCustomerName()));

        TechnicianJob saved;
        try {
            saved = jobs.save(job);
        } catch (RuntimeException e) {
            log.error("MONEY MOVED BUT JOB NOT UPDATED: job {} was paid (wallet reference {}). A retry completes it.",
                    job.getId(), job.getPaymentReference(), e);
            throw new WalletServiceException("Your payment went through, but we couldn't finish recording it. Tap pay again "
                    + "to complete it. You will not be charged twice.", "PAYMENT_NOT_RECORDED", e);
        }

        syncMaintenance(saved, MaintenanceStatus.COMPLETED, MaintenanceStatus.IN_PROGRESS, MaintenanceStatus.PENDING);
        saved = countCompletion(saved);
        notifications.paid(saved);
        return TechnicianJobMapper.view(saved, JobParty.CUSTOMER);
    }

    /** The customer rates the technician's work, once, after paying. */
    public JobView rate(String id, RateRequest r) {
        String userId = guard.currentUserId();
        TechnicianJob job = load(id);
        requireSpecificParty(job, userId, JobParty.CUSTOMER, "Only the person who asked for this job can rate it.");
        requireStatus(job, "You can rate the work once it is paid.", JobStatus.COMPLETED);
        if (job.getRatingStars() != null) {
            throw new ConflictException("You have already rated this job.");
        }

        try {
            gateway.rate(job.getTechnicianUserId(),
                    new RatingCall(job.getId(), job.getCustomerUserId(), job.getCustomerName(), r.stars(), clean(r.comment(), 600)));
        } catch (FeignException.Conflict e) {
            throw new ConflictException("This job has already been rated.");
        } catch (FeignException.BadRequest e) {
            throw new BadRequestException("That rating could not be saved. Choose between 1 and 5 stars.");
        }
        job.setRatingStars(r.stars());
        job.setRatingComment(clean(r.comment(), 600));
        job.setRatedAt(LocalDateTime.now());
        job.getEvents().add(new JobEvent(JobStatus.COMPLETED, "Rated " + r.stars() + " out of 5", job.getCustomerName()));

        TechnicianJob saved = save(job);
        saved = countCompletion(saved);
        notifications.rated(saved);
        return TechnicianJobMapper.view(saved, JobParty.CUSTOMER);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Where the work is, worked out from the maintenance request, the unit, the property or what the customer typed. */
    private Place resolvePlace(CreateJobRequest r) {
        Place place = new Place();
        place.customerType = JobCustomerType.OTHER;

        Maintenance maintenance = null;
        String unitId = r.rentalUnitId();
        if (!isBlank(r.maintenanceId())) {
            maintenance = guard.requireMaintenanceViewer(r.maintenanceId());
            if (jobs.existsByMaintenanceIdAndStatusIn(maintenance.getId(), JobStatus.OPEN)) {
                throw new ConflictException("A technician is already working on this maintenance request");
            }
            place.maintenanceId = maintenance.getId();
            place.customerType = guard.isSelf(maintenance.getTenantId()) ? JobCustomerType.TENANT : JobCustomerType.OWNER;
            unitId = maintenance.getRentalUnitId();
        }

        RentalUnit unit = null;
        Property property = null;
        if (!isBlank(unitId)) {
            unit = maintenance != null
                    ? rentalUnitRepository.findById(unitId).orElseThrow(() -> new ResourceNotFoundException("Rental unit not found"))
                    : guard.requireUnitParticipant(unitId);
            property = propertyRepository.findById(unit.getPropertyId()).orElse(null);
            place.unitId = unit.getId();
            place.unitNumber = unit.getUnitNumber();
        } else if (!isBlank(r.propertyId())) {
            property = guard.requirePropertyParticipant(r.propertyId());
        }

        if (property != null) {
            place.propertyId = property.getId();
            place.propertyTitle = property.getTitle();
            if (place.customerType == JobCustomerType.OTHER) {
                place.customerType = guard.isAdmin() || guard.ownedPropertyIds().contains(property.getId())
                        ? JobCustomerType.OWNER : JobCustomerType.TENANT;
            }
        }

        // What the customer typed wins over what the property says
        place.address = clean(r.address(), 200);
        place.latitude = r.latitude();
        place.longitude = r.longitude();
        if (property != null) {
            if (isBlank(place.address)) {
                place.address = describe(property.getAddress(), property.getTitle());
            }
            GeoLocation geo = property.getLocation();
            if (place.latitude == null && place.longitude == null && geo != null) {
                place.latitude = geo.getLatitude();
                place.longitude = geo.getLongitude();
            }
        }
        if ((place.latitude == null) != (place.longitude == null)) {
            place.latitude = null;
            place.longitude = null;
        }
        return place;
    }

    private static String describe(Address address, String fallback) {
        if (address == null) {
            return fallback;
        }
        StringBuilder sb = new StringBuilder();
        for (String part : new String[] {address.getStreet(), address.getLandmark(), address.getCity()}) {
            if (!isBlank(part)) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(part.trim());
            }
        }
        return sb.length() == 0 ? fallback : sb.toString();
    }

    private static final class Place {
        JobCustomerType customerType;
        String propertyId;
        String propertyTitle;
        String unitId;
        String unitNumber;
        String maintenanceId;
        String address;
        Double latitude;
        Double longitude;
    }

    private TechnicianJob load(String id) {
        return jobs.findById(id).orElseThrow(() -> new ResourceNotFoundException("Job not found"));
    }

    private JobParty requireParty(TechnicianJob job, String userId) {
        JobParty party = TechnicianJobMapper.partyOf(job, userId);
        if (party == null) {
            throw new ForbiddenException("You do not have access to this job");
        }
        return party;
    }

    private void requireSpecificParty(TechnicianJob job, String userId, JobParty expected, String message) {
        JobParty party = TechnicianJobMapper.partyOf(job, userId);
        if (party == null) {
            throw new ForbiddenException("You do not have access to this job");
        }
        if (party != expected) {
            throw new ForbiddenException(message);
        }
    }

    private void requireStatus(TechnicianJob job, String message, JobStatus... allowed) {
        for (JobStatus s : allowed) {
            if (job.getStatus() == s) {
                return;
            }
        }
        throw new ConflictException(message + " This job is \"" + job.getStatus().getLabel() + "\".");
    }

    private static String nameOf(TechnicianJob job, JobParty party) {
        return party == JobParty.CUSTOMER ? job.getCustomerName() : job.getTechnicianName();
    }

    private static void closeOffers(TechnicianJob job) {
        for (JobOffer o : job.getOffers()) {
            if (o.getState() == JobOffer.State.PENDING) {
                o.setState(JobOffer.State.SUPERSEDED);
            }
        }
    }

    /** Keeps the tenant's maintenance request in step with its job. Never blocks the job if it cannot. */
    private void syncMaintenance(TechnicianJob job, MaintenanceStatus to, MaintenanceStatus... onlyFrom) {
        if (isBlank(job.getMaintenanceId())) {
            return;
        }
        try {
            maintenanceRepository.findById(job.getMaintenanceId()).ifPresent(m -> {
                for (MaintenanceStatus from : onlyFrom) {
                    if (m.getStatus() == from) {
                        m.setStatus(to);
                        maintenanceRepository.save(m);
                        return;
                    }
                }
            });
        } catch (RuntimeException e) {
            log.warn("Could not update maintenance request {} for job {}: {}", job.getMaintenanceId(), job.getId(), e.getMessage());
        }
    }

    /** Counts the finished job on the technician's profile, once. A failure is logged and tried again on the next step. */
    private TechnicianJob countCompletion(TechnicianJob job) {
        if (job.isCompletionCounted()) {
            return job;
        }
        try {
            gateway.jobCompleted(job.getTechnicianUserId());
            job.setCompletionCounted(true);
            return jobs.save(job);
        } catch (RuntimeException e) {
            log.warn("Could not add job {} to the technician's completed count: {}", job.getId(), e.getMessage());
            return job;
        }
    }

    private TechnicianJob saveNew(TechnicianJob job) {
        for (int attempt = 0; attempt < 5; attempt++) {
            job.setReference(newReference());
            try {
                return jobs.save(job);
            } catch (DuplicateKeyException e) {
                // A reference clash is a one in a billion event; draw another
            }
        }
        throw new ConflictException("We couldn't create the job. Please try again.");
    }

    private TechnicianJob save(TechnicianJob job) {
        try {
            return jobs.save(job);
        } catch (OptimisticLockingFailureException e) {
            throw new ConflictException("This job was just updated by the other side. Refresh and try again.");
        }
    }

    private void saveQuietly(TechnicianJob job) {
        try {
            jobs.save(job);
        } catch (RuntimeException e) {
            log.warn("Could not record the payment state of job {}: {}", job.getId(), e.getMessage());
        }
    }

    private static String newReference() {
        StringBuilder sb = new StringBuilder("MJ-");
        for (int i = 0; i < 6; i++) {
            sb.append(REFERENCE_ALPHABET.charAt(RANDOM.nextInt(REFERENCE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static BigDecimal cleanAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("The amount must be more than zero");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("The amount can have at most 2 decimal places");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new BadRequestException("That amount is too large");
        }
        return MoneyUtils.round(amount);
    }

    private static String clean(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) {
            return null;
        }
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
