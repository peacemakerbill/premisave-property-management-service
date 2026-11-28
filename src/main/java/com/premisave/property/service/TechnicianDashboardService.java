package com.premisave.property.service;

import com.premisave.property.dto.technician.TechnicianDtos.CustomerSummary;
import com.premisave.property.dto.technician.TechnicianDtos.JobView;
import com.premisave.property.dto.technician.TechnicianDtos.MonthEarning;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDashboard;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDto;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianReviewDto;
import com.premisave.property.entity.JobOffer;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.enums.JobParty;
import com.premisave.property.enums.JobPaymentStatus;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.exception.ForbiddenException;
import com.premisave.property.repository.TechnicianJobRepository;
import com.premisave.property.security.AccessGuard;
import com.premisave.property.util.MoneyUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The numbers behind the technician's dashboard and the customer's job summary. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TechnicianDashboardService {

    private static final int MONTHS = 6;
    private static final int UP_NEXT = 6;

    private final TechnicianJobRepository jobs;
    private final TechnicianAuthGateway gateway;
    private final AccessGuard guard;

    public TechnicianDashboard technician() {
        if (!guard.isTechnician()) {
            throw new ForbiddenException("Only technicians have a technician dashboard");
        }
        String userId = guard.currentUserId();
        List<TechnicianJob> mine = jobs.findByTechnicianUserIdOrderByCreatedAtDesc(userId);
        TechnicianDto me = gateway.technician(userId, null, null);

        int newRequests = 0;
        int negotiating = 0;
        int toStart = 0;
        int inProgress = 0;
        int awaitingPayment = 0;
        int completed = 0;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal thisMonth = BigDecimal.ZERO;
        BigDecimal awaiting = BigDecimal.ZERO;

        YearMonth now = YearMonth.now();
        List<MonthEarning> months = new ArrayList<>();
        BigDecimal[] monthAmounts = new BigDecimal[MONTHS];
        int[] monthJobs = new int[MONTHS];
        for (int i = 0; i < MONTHS; i++) {
            monthAmounts[i] = BigDecimal.ZERO;
        }

        for (TechnicianJob job : mine) {
            BigDecimal amount = job.getAgreedAmount() == null ? BigDecimal.ZERO : job.getAgreedAmount();
            switch (job.getStatus()) {
                case REQUESTED -> newRequests++;
                case NEGOTIATING -> negotiating++;
                case AGREED -> {
                    toStart++;
                    awaiting = awaiting.add(amount);
                }
                case IN_PROGRESS -> {
                    inProgress++;
                    awaiting = awaiting.add(amount);
                }
                case WORK_DONE -> {
                    awaitingPayment++;
                    awaiting = awaiting.add(amount);
                }
                case COMPLETED -> {
                    completed++;
                    if (job.getPaymentStatus() == JobPaymentStatus.PAID) {
                        total = total.add(amount);
                        LocalDateTime paidAt = job.getPaidAt();
                        if (paidAt != null) {
                            YearMonth ym = YearMonth.from(paidAt);
                            if (ym.equals(now)) {
                                thisMonth = thisMonth.add(amount);
                            }
                            int back = (int) java.time.temporal.ChronoUnit.MONTHS.between(ym, now);
                            if (back >= 0 && back < MONTHS) {
                                int slot = MONTHS - 1 - back;
                                monthAmounts[slot] = monthAmounts[slot].add(amount);
                                monthJobs[slot]++;
                            }
                        }
                    }
                }
                default -> {
                }
            }
        }
        for (int i = 0; i < MONTHS; i++) {
            YearMonth ym = now.minusMonths(MONTHS - 1L - i);
            months.add(new MonthEarning(ym.toString(), ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    monthAmounts[i], monthJobs[i]));
        }

        List<JobView> upNext = mine.stream()
                .filter(j -> j.getStatus().isOpen())
                .sorted(Comparator.comparingInt((TechnicianJob j) -> priority(j.getStatus()))
                        .thenComparing(TechnicianJob::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(UP_NEXT)
                .map(j -> TechnicianJobMapper.view(j, JobParty.TECHNICIAN))
                .toList();

        List<TechnicianReviewDto> reviews;
        try {
            reviews = gateway.reviews(userId, 5);
        } catch (RuntimeException e) {
            log.warn("Could not load reviews for the dashboard of {}: {}", userId, e.getMessage());
            reviews = List.of();
        }

        return new TechnicianDashboard(me.availability(), me.availabilityLabel(), me.ratingAverage(), me.ratingCount(),
                me.jobsCompleted(), newRequests, negotiating, toStart, inProgress, awaitingPayment, completed,
                total, thisMonth, awaiting, MoneyUtils.CURRENCY, months, upNext, reviews);
    }

    public CustomerSummary customer() {
        String userId = guard.currentUserId();
        int open = 0;
        int needsReply = 0;
        int waiting = 0;
        int toRate = 0;
        int completed = 0;
        BigDecimal paid = BigDecimal.ZERO;
        for (TechnicianJob job : jobs.findByCustomerUserIdOrderByCreatedAtDesc(userId)) {
            if (job.getStatus().isOpen()) {
                open++;
            }
            if (job.getStatus() == JobStatus.NEGOTIATING) {
                JobOffer pending = TechnicianJobMapper.pendingOffer(job);
                if (pending != null && pending.getBy() == JobParty.TECHNICIAN) {
                    needsReply++;
                }
            }
            if (job.getStatus() == JobStatus.WORK_DONE) {
                waiting++;
            }
            if (job.getStatus() == JobStatus.COMPLETED) {
                completed++;
                if (job.getRatingStars() == null) {
                    toRate++;
                }
                if (job.getPaymentStatus() == JobPaymentStatus.PAID && job.getAgreedAmount() != null) {
                    paid = paid.add(job.getAgreedAmount());
                }
            }
        }
        return new CustomerSummary(open, needsReply, waiting, toRate, completed, paid, MoneyUtils.CURRENCY);
    }

    /** Jobs that need the technician's attention first come first. */
    private static int priority(JobStatus status) {
        return switch (status) {
            case REQUESTED -> 0;
            case NEGOTIATING -> 1;
            case AGREED -> 2;
            case IN_PROGRESS -> 3;
            case WORK_DONE -> 4;
            default -> 9;
        };
    }
}
