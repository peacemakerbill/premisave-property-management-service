package com.premisave.property.dto.response;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class UserDto {

    private String id;
    private String email;
    private String fullName;
    private String phoneNumber;
    private String role;           // CLIENT, HOME_OWNER, ADMIN, etc.
    private Boolean active;
    private Boolean verified;
    private String profilePictureUrl;
    private String address1;
    private String country;

    // Identity document, checked by auth-service. idNumber only comes back from the internal lookup and the
    // person's own profile; search results say whether the document is verified and nothing more.
    private String idType;
    private String idNumber;
    private Boolean idVerified;
    private Boolean profileComplete;
    private List<String> missingProfileItems;

    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;
}