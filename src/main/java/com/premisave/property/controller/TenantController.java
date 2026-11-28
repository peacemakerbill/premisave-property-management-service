package com.premisave.property.controller;

import com.premisave.property.dto.request.RegisterFromProfileRequest;
import com.premisave.property.dto.request.UpdateTenantRequest;
import com.premisave.property.dto.response.ProfileSyncStatusResponse;
import com.premisave.property.dto.response.TenantCandidate;
import com.premisave.property.dto.response.TenantResponse;
import com.premisave.property.dto.response.TenantSummary;
import com.premisave.property.security.AccessGuard;
import com.premisave.property.service.TenantService;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.RequiresServices;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tenants")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;
    private final AccessGuard guard;

    /**
     * Registering someone else as a tenant has no form. The owner searches profiles ({@code GET /candidates}), picks a
     * person, and this call builds the tenant from that person's profile. The profile must have a verified identity
     * document.
     */
    @RequiresServices(value = ExternalService.AUTH,
            action = "register this tenant", reassurance = "Nothing has been changed.")
    @PostMapping("/from-profile")
    @PreAuthorize("hasAnyRole('HOME_OWNER','ADMIN')")
    public ResponseEntity<TenantResponse> registerFromProfile(@Valid @RequestBody RegisterFromProfileRequest request) {
        return ResponseEntity.ok(tenantService.registerFromProfile(request.userId()));
    }

    /** People found by name, email or phone among all profiles, each with whether they can be registered as a tenant now. */
    @RequiresServices(value = ExternalService.AUTH,
            action = "search for people", reassurance = "Nothing has been changed.")
    @GetMapping("/candidates")
    @PreAuthorize("hasAnyRole('HOME_OWNER','ADMIN')")
    public ResponseEntity<List<TenantCandidate>> candidates(@RequestParam String q, HttpServletRequest httpRequest) {
        return ResponseEntity.ok(tenantService.findCandidates(q, resolveAuthHeader(httpRequest)));
    }

    // One-click registration for the person themselves. Name, phone, email and the verified identity document are
    // pulled from their auth-service account (via their own JWT), no form to fill in.
    @RequiresServices(value = ExternalService.AUTH,
            action = "register you as a tenant", reassurance = "Nothing has been changed.")
    @PostMapping("/quick-register")
    public ResponseEntity<TenantResponse> quickRegisterTenant(HttpServletRequest httpRequest) {
        String userId = resolveUserId(httpRequest);
        String authHeader = resolveAuthHeader(httpRequest);
        return ResponseEntity.ok(tenantService.quickRegisterTenant(userId, authHeader));
    }

    // One-click sync: overwrites name, phone, email and identity document to match what is on file in auth-service.
    @RequiresServices(value = ExternalService.AUTH,
            action = "sync your profile", reassurance = "Nothing has been changed.")
    @PostMapping("/me/sync")
    public ResponseEntity<TenantResponse> syncMyTenantProfile(HttpServletRequest httpRequest) {
        String userId = resolveUserId(httpRequest);
        String authHeader = resolveAuthHeader(httpRequest);
        return ResponseEntity.ok(tenantService.syncTenantWithAuthProfile(userId, authHeader));
    }

    // Lets the frontend decide whether to show a "your profile changed —
    // sync now?" prompt, without syncing unconditionally.
    @RequiresServices(value = ExternalService.AUTH,
            action = "check your profile", reassurance = "Nothing has been changed.")
    @GetMapping("/me/sync-status")
    public ResponseEntity<ProfileSyncStatusResponse> checkMyTenantSyncStatus(HttpServletRequest httpRequest) {
        String userId = resolveUserId(httpRequest);
        String authHeader = resolveAuthHeader(httpRequest);
        return ResponseEntity.ok(tenantService.checkTenantSyncStatus(userId, authHeader));
    }

    @GetMapping("/me")
    public ResponseEntity<TenantResponse> getMyTenantProfile(HttpServletRequest httpRequest) {
        String userId = resolveUserId(httpRequest);
        return ResponseEntity.ok(tenantService.getTenantByUserId(userId));
    }

    @PatchMapping("/me")
    public ResponseEntity<TenantResponse> updateMyTenantProfile(@RequestBody UpdateTenantRequest request,
                                                                  HttpServletRequest httpRequest) {
        String userId = resolveUserId(httpRequest);
        return ResponseEntity.ok(tenantService.updateTenantByUserId(request, userId));
    }

    /** Owners look up the person they are about to lease to by name, email or phone, instead of typing an id. */
    @GetMapping("/search")
    @PreAuthorize("hasAnyRole('HOME_OWNER','ADMIN')")
    public ResponseEntity<List<TenantSummary>> search(@RequestParam String q) {
        return ResponseEntity.ok(tenantService.search(q));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenantResponse> getTenant(@PathVariable String id) {
        // The profile includes the tenant's ID number: the tenant, an admin, or a landlord they rent from.
        guard.requireTenantSelfOrLandlord(id);
        return ResponseEntity.ok(tenantService.getTenantById(id));
    }

    private String resolveUserId(HttpServletRequest httpRequest) {
        String userId = (String) httpRequest.getAttribute("userId");
        if (userId == null) {
            throw new IllegalStateException("No authenticated userId found on request");
        }
        return userId;
    }

    // The incoming Authorization header (still present on the request —
    // JwtAuthFilter reads it but doesn't strip it) is forwarded as-is to
    // auth-service's /profile/me so auth-service authenticates the same
    // user that authenticated here.
    private String resolveAuthHeader(HttpServletRequest httpRequest) {
        String authHeader = httpRequest.getHeader("Authorization");
        if (authHeader == null || authHeader.isBlank()) {
            throw new IllegalStateException("No Authorization header found on request");
        }
        return authHeader;
    }
}