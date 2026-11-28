package com.premisave.property.dto.response;

import com.premisave.property.enums.PropertyType;
import com.premisave.property.enums.RegistrationType;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class PropertyResponse {
    private String id;
    private String ownerId;
    private String title;
    private String description;
    private PropertyType propertyType;
    private AddressResponse address;
    private String registrationNumber;
    private RegistrationType registrationType;
    private Double latitude;
    private Double longitude;
    private Integer totalUnits;
    private Integer availableUnits;
    private Boolean isActive;
    private Boolean isVerified;
    private LocalDateTime createdAt;
    /** Pictures, cover first. */
    private List<ImageResponse> images = new ArrayList<>();
    /** Full size and small address of the cover picture, null when there are no pictures. */
    private String coverUrl;
    private String coverThumbUrl;
}