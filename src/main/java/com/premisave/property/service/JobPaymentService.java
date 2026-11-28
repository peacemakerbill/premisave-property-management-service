package com.premisave.property.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.premisave.property.client.WalletServiceClient;
import com.premisave.property.dto.response.UserDto;
import com.premisave.property.dto.wallet.WalletApiResponse;
import com.premisave.property.dto.wallet.WalletTransactionResult;
import com.premisave.property.dto.wallet.WalletTransferRecord;
import com.premisave.property.dto.wallet.WalletTransferRequest;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.exception.BadRequestException;
import com.premisave.property.exception.ServiceOfflineException;
import com.premisave.property.exception.WalletServiceException;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.FeignFailures;
import com.premisave.property.health.ServiceHealthMonitor;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Pays a technician for a finished job: one wallet transfer from the customer straight to the technician, with no cut
 * taken on the way.
 *
 * The wallet reference is "PRJ-" plus the job id, so a job can only ever be paid once: the wallet refuses a repeated
 * reference after a payment succeeded. Retrying after a timeout is safe, because a refused or unconfirmed attempt is
 * checked against the wallet's own record of the transfer before anything is reported.
 *
 * The wallet adds its normal transfer fee on top of the amount for the customer. The technician always receives the
 * full agreed amount.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobPaymentService {

    public static final String REFERENCE_PREFIX = "PRJ-";
    private static final String INITIATED_BY = "PROPERTY_SERVICE";

    // Spring Boot 4 does not provide a Jackson 2 ObjectMapper bean; this one only reads the "message" of an error body
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final WalletServiceClient walletServiceClient;
    private final TechnicianAuthGateway gateway;
    private final ServiceHealthMonitor healthMonitor;

    public static String referenceFor(String jobId) {
        return REFERENCE_PREFIX + jobId;
    }

    /**
     * Moves the agreed amount from the customer to the technician and returns the wallet transaction id.
     *
     * @throws BadRequestException       the wallet refused (for example not enough money). Nothing moved.
     * @throws ServiceOfflineException   the wallet could not be reached. Nothing moved.
     * @throws WalletServiceException    the result could not be confirmed. Retry with the same job: no double charge.
     */
    public String pay(TechnicianJob job) {
        BigDecimal amount = job.getAgreedAmount();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("There is no agreed price to pay yet");
        }
        if (job.getCustomerUserId().equals(job.getTechnicianUserId())) {
            throw new BadRequestException("You cannot pay yourself");
        }

        UserDto technician = gateway.user(job.getTechnicianUserId());
        if (technician == null || technician.getEmail() == null || technician.getEmail().isBlank()) {
            throw new BadRequestException("The technician has no wallet account on file");
        }

        String reference = referenceFor(job.getId());
        WalletApiResponse<WalletTransactionResult> response;
        try {
            response = walletServiceClient.transfer(WalletTransferRequest.builder()
                    .senderUserId(job.getCustomerUserId())
                    .recipientAccountNumber(technician.getEmail())
                    .amount(amount)
                    .description("Payment for " + job.getReference() + ": " + job.getTitle())
                    .reference(reference)
                    .initiatedBy(INITIATED_BY)
                    .build());
        } catch (FeignException e) {
            // A repeated reference answers 409, and a timeout leaves the result unknown. Either way the wallet may
            // already hold this exact payment, so ask it before reporting anything to the customer.
            if (e.status() == 409 || isUnknownOutcome(e)) {
                String confirmed = confirmed(job, technician, reference);
                if (confirmed != null) {
                    return confirmed;
                }
            }
            throw handleFailure(reference, e);
        }

        WalletTransactionResult result = response != null ? response.getData() : null;
        boolean succeeded = response != null && response.isSuccess() && result != null && result.isSuccess();
        if (!succeeded) {
            String reason = firstNonBlank(result != null ? result.getMessage() : null,
                    response != null ? response.getMessage() : null,
                    "The wallet did not complete the payment");
            throw new BadRequestException(reason);
        }
        return result.getTransactionId() != null ? result.getTransactionId() : reference;
    }

    private static boolean isUnknownOutcome(FeignException e) {
        int status = e.status();
        return !FeignFailures.neverReached(e) && (status == -1 || status >= 500 || status == 408 || status == 429);
    }

    /**
     * Looks the payment up by its reference. Returns the transaction id when the wallet really made this exact payment
     * (right payer, right technician, right amount), and null when it did not or cannot say.
     */
    private String confirmed(TechnicianJob job, UserDto technician, String reference) {
        try {
            WalletApiResponse<WalletTransferRecord> response = walletServiceClient.transferByReference(reference);
            WalletTransferRecord record = response != null ? response.getData() : null;
            if (record == null) {
                return null;
            }
            boolean same = job.getCustomerUserId().equals(record.getSenderId())
                    && technician.getEmail().equalsIgnoreCase(record.getRecipientEmail())
                    && record.getAmount() != null && record.getAmount().compareTo(job.getAgreedAmount()) == 0;
            if (!same) {
                log.error("Wallet reference {} belongs to a different payment than job {}", reference, job.getId());
                return null;
            }
            log.info("Job payment {} was already made; confirmed from the wallet", reference);
            return record.getReference() != null ? record.getReference() : reference;
        } catch (FeignException e) {
            log.warn("Could not confirm job payment {} with the wallet (HTTP {}): {}", reference, e.status(), e.getMessage());
            return null;
        }
    }

    private RuntimeException handleFailure(String reference, FeignException e) {
        int status = e.status();

        // The request never left: nothing moved
        if (FeignFailures.neverReached(e)) {
            log.warn("wallet-service unreachable for job payment {}: {}", reference, e.getMessage());
            healthMonitor.markDown(ExternalService.WALLET);
            return new ServiceOfflineException(ExternalService.WALLET, "process payments", "Nothing has been charged.");
        }

        // Our service key was refused: nothing moved, and it is a setup problem rather than the customer's
        if (status == 401 || status == 403) {
            log.error("wallet-service rejected our service credentials (HTTP {}). Check INTERNAL_API_KEY matches on both services.", status);
            return new WalletServiceException("We can't process payments right now. No money was taken from your wallet. "
                    + "Please try again later.", "PAYMENT_SERVICE_ERROR");
        }

        // A clear refusal (not enough money, wrong account): nothing moved
        if (status >= 400 && status < 500 && status != 408 && status != 429) {
            return new BadRequestException(extractMessage(e));
        }

        // 5xx or a timeout: we cannot tell whether the money moved. The same reference makes a retry safe.
        log.error("wallet-service job payment {} outcome unknown (HTTP {}): {}", reference, status, e.getMessage());
        return new WalletServiceException("We couldn't confirm the payment with your wallet. If it was charged, pay again "
                + "and it will be matched to this job. You will not be charged twice.", "PAYMENT_UNCONFIRMED", e);
    }

    private String extractMessage(FeignException e) {
        try {
            String body = e.contentUTF8();
            if (body != null && !body.isBlank()) {
                JsonNode node = OBJECT_MAPPER.readTree(body);
                for (String field : List.of("message", "error")) {
                    JsonNode value = node.get(field);
                    if (value != null && value.isTextual() && !value.asText().isBlank()) {
                        return value.asText();
                    }
                }
            }
        } catch (Exception ignored) {
            // fall through to the generic message
        }
        return "The wallet rejected the payment";
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
