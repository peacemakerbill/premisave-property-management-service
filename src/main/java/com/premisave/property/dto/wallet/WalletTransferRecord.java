package com.premisave.property.dto.wallet;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.math.BigDecimal;

/** The part of wallet-service's transfer record that is needed to confirm a payment: who paid whom, and how much. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WalletTransferRecord {
    private String id;
    private String senderId;
    private String recipientEmail;
    private BigDecimal amount;
    private String reference;
    private String status;
}
