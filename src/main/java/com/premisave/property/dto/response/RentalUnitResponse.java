package com.premisave.property.dto.response;

import com.premisave.property.enums.UnitStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class RentalUnitResponse {
    private String id;
    private String propertyId;
    private String unitNumber;
    private String floor;
    private BigDecimal rentAmount;
    private BigDecimal securityDeposit;
    private Boolean depositRequired;
    private UnitStatus status;
    /** Pictures, cover first. */
    private List<ImageResponse> images = new ArrayList<>();
    /** Full size and small address of the cover picture, null when there are no pictures. */
    private String coverUrl;
    private String coverThumbUrl;
}