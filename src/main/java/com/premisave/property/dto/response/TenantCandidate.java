package com.premisave.property.dto.response;

/**
 * A person found by searching profiles, as the owner sees them before registering them as a tenant. Contact details are
 * partly hidden. {@code status} is READY (can be registered now), ALREADY_TENANT, or ID_NOT_VERIFIED (their profile is
 * incomplete: they have not had an identity document verified yet).
 */
public record TenantCandidate(String userId, String fullName, String email, String phoneNumber, String profilePictureUrl,
                              String status, String tenantId, Boolean isBlacklisted) {

    public static final String READY = "READY";
    public static final String ALREADY_TENANT = "ALREADY_TENANT";
    public static final String ID_NOT_VERIFIED = "ID_NOT_VERIFIED";
}
