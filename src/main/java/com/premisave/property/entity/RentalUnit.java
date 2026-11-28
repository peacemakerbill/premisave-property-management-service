package com.premisave.property.entity;

import com.premisave.property.enums.UnitStatus;
import lombok.Data;
import org.springframework.data.annotation.*;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Document(collection = "rental_units")
public class RentalUnit {

    @Id
    private String id;

    private String propertyId;
    private String unitNumber;
    private String floor;

    private BigDecimal rentAmount;
    private BigDecimal securityDeposit;
    
    private Boolean depositRequired = true;

    private UnitStatus status = UnitStatus.VACANT;

    /** Pictures of the unit. The first one is the cover. */
    private List<PropertyImage> images = new ArrayList<>();

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;
}