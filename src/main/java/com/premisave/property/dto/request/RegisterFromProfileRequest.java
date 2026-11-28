package com.premisave.property.dto.request;

import jakarta.validation.constraints.NotBlank;

/** The person to register as a tenant: their account id, found by searching profiles. Everything else comes from the profile. */
public record RegisterFromProfileRequest(@NotBlank String userId) {
}
