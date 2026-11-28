package com.premisave.property.dto.response;

import com.premisave.property.enums.PropertyType;
import lombok.Data;

@Data
public class PropertySummaryResponse {
    private String id;
    private String title;
    private PropertyType propertyType;
    private AddressResponse address;
    private String registrationNumber;
    /** First picture of the property, full size and small. Null when it has none. Only the owner dashboard fills these in. */
    private String coverUrl;
    private String coverThumbUrl;
}