package com.premisave.property.service;

import com.premisave.property.dto.response.UserDto;
import com.premisave.property.email.EmailContent;
import com.premisave.property.email.EmailContent.Row;
import com.premisave.property.email.EmailContent.Section;
import com.premisave.property.email.EmailTone;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.util.MoneyUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Emails for a technician job. Each method runs in the background and swallows its own failures: a mail problem must
 * never undo a quote, a decision or a payment that has already been saved. The app shows the same news in the job
 * itself, so an email is a nudge, not the only record.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobNotificationService {

    private final EmailService emailService;
    private final TechnicianAuthGateway gateway;

    @Value("${frontend.url:http://localhost:3000}")
    private String appUrl;

    /** The technician has a new request. */
    @Async("taskExecutor")
    public void newRequest(TechnicianJob job) {
        send(job.getTechnicianUserId(), "New job request: " + job.getTitle(), EmailTone.INFO,
                "New job request",
                job.getCustomerName() + " would like your help.",
                List.of("Open the job to see the details, then send your price. The customer can reply with an offer, "
                        + "or you can talk it through by message or call."),
                job, null, "View the request");
    }

    /** A price was sent. {@code toTechnician} says which side receives it. */
    @Async("taskExecutor")
    public void offer(TechnicianJob job, boolean toTechnician, BigDecimal amount, String message) {
        String from = toTechnician ? job.getCustomerName() : job.getTechnicianName();
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(from + " proposed " + MoneyUtils.format(amount) + " for \"" + job.getTitle() + "\".");
        if (message != null && !message.isBlank()) {
            paragraphs.add("They said: \"" + message + "\"");
        }
        paragraphs.add("Accept it, or reply with a different price. You can also message or call to settle it faster.");
        send(toTechnician ? job.getTechnicianUserId() : job.getCustomerUserId(),
                "Price proposed: " + MoneyUtils.format(amount), EmailTone.INFO, "A price is waiting for you",
                from + " sent an offer", paragraphs, job, amount, "Reply to the offer");
    }

    @Async("taskExecutor")
    public void agreed(TechnicianJob job) {
        for (boolean technician : new boolean[] {true, false}) {
            send(technician ? job.getTechnicianUserId() : job.getCustomerUserId(),
                    "Price agreed: " + job.getTitle(), EmailTone.SUCCESS, "Price agreed",
                    job.getReference(),
                    List.of(technician
                            ? "The price is agreed. You can start the work. Payment comes straight to your wallet once the customer confirms it is done."
                            : "The price is agreed. The technician will start the work. You pay once it is done and you are happy with it."),
                    job, job.getAgreedAmount(), "View the job");
        }
    }

    @Async("taskExecutor")
    public void declined(TechnicianJob job) {
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(job.getTechnicianName() + " can't take this job.");
        if (job.getDeclineReason() != null && !job.getDeclineReason().isBlank()) {
            paragraphs.add("Reason: " + job.getDeclineReason());
        }
        paragraphs.add("You can pick another technician. Nothing has been charged.");
        send(job.getCustomerUserId(), "Technician unavailable: " + job.getTitle(), EmailTone.WARNING,
                "The technician can't take this job", job.getReference(), paragraphs, job, null, "Find another technician");
    }

    @Async("taskExecutor")
    public void cancelled(TechnicianJob job) {
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(job.getCustomerName() + " cancelled this job.");
        if (job.getCancelReason() != null && !job.getCancelReason().isBlank()) {
            paragraphs.add("Reason: " + job.getCancelReason());
        }
        send(job.getTechnicianUserId(), "Job cancelled: " + job.getTitle(), EmailTone.WARNING,
                "Job cancelled", job.getReference(), paragraphs, job, null, "Open your jobs");
    }

    /** The technician says the work is done. */
    @Async("taskExecutor")
    public void workDone(TechnicianJob job) {
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(job.getTechnicianName() + " says the work is done.");
        if (job.getCompletionNote() != null && !job.getCompletionNote().isBlank()) {
            paragraphs.add("Note from the technician: \"" + job.getCompletionNote() + "\"");
        }
        paragraphs.add("Please check it. When you are happy, pay from your Premisave wallet. The money goes straight to the technician.");
        send(job.getCustomerUserId(), "Work done: " + job.getTitle(), EmailTone.INFO, "Please check the work and pay",
                job.getReference(), paragraphs, job, job.getAgreedAmount(), "Check and pay");
    }

    @Async("taskExecutor")
    public void paid(TechnicianJob job) {
        send(job.getTechnicianUserId(), "You were paid " + MoneyUtils.format(job.getAgreedAmount()), EmailTone.SUCCESS,
                "You have been paid", job.getReference(),
                List.of(job.getCustomerName() + " paid you for \"" + job.getTitle() + "\". The money is in your Premisave wallet."),
                job, job.getAgreedAmount(), "Open your wallet");
        send(job.getCustomerUserId(), "Payment receipt: " + MoneyUtils.format(job.getAgreedAmount()), EmailTone.SUCCESS,
                "Payment sent", job.getReference(),
                List.of("You paid " + job.getTechnicianName() + " for \"" + job.getTitle() + "\". Thank you. "
                        + "Please take a moment to rate the work."),
                job, job.getAgreedAmount(), "Rate the work");
    }

    @Async("taskExecutor")
    public void rated(TechnicianJob job) {
        send(job.getTechnicianUserId(), "New rating: " + job.getRatingStars() + " of 5", EmailTone.SUCCESS,
                "You got a rating", job.getReference(),
                List.of(job.getCustomerName() + " rated your work " + job.getRatingStars() + " out of 5."
                        + (job.getRatingComment() == null || job.getRatingComment().isBlank() ? ""
                        : " They wrote: \"" + job.getRatingComment() + "\"")),
                job, null, "See your reviews");
    }

    // ------------------------------------------------------------------

    private void send(String userId, String subject, EmailTone tone, String title, String subtitle, List<String> paragraphs,
                      TechnicianJob job, BigDecimal amount, String cta) {
        try {
            UserDto user = gateway.user(userId);
            if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
                return;
            }
            List<Row> rows = new ArrayList<>();
            rows.add(Row.of("Job", job.getTitle()));
            rows.add(Row.of("Reference", job.getReference()));
            if (job.getAddress() != null && !job.getAddress().isBlank()) {
                rows.add(Row.of("Where", job.getAddress()));
            }
            EmailContent.EmailContentBuilder builder = EmailContent.builder()
                    .tone(tone)
                    .preheader(subtitle)
                    .title(title)
                    .subtitle(subtitle)
                    .greetingName(firstName(user.getFullName()))
                    .section(Section.of("Job details", rows))
                    .ctaLabel(cta)
                    .ctaUrl(appUrl);
            for (String paragraph : paragraphs) {
                builder.paragraph(paragraph);
            }
            if (amount != null) {
                builder.amountLabel("Amount").amount(MoneyUtils.amount(amount)).currency(MoneyUtils.CURRENCY);
            }
            boolean sent = emailService.send(user.getEmail(), subject, builder.build());
            log.info("Job email '{}' for {} sent={}", subject, job.getReference(), sent);
        } catch (Exception e) {
            log.warn("Could not send job email '{}' for {}: {}", subject, job.getReference(), e.getMessage());
        }
    }

    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return null;
        }
        return fullName.trim().split("\\s+")[0];
    }
}
