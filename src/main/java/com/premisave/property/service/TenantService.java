package com.premisave.property.service;

import com.premisave.property.client.AuthServiceClient;
import com.premisave.property.dto.request.UpdateTenantRequest;
import com.premisave.property.dto.response.AddressResponse;
import com.premisave.property.dto.response.ProfileSyncStatusResponse;
import com.premisave.property.dto.response.TenantCandidate;
import com.premisave.property.dto.response.TenantResponse;
import com.premisave.property.dto.response.TenantSummary;
import com.premisave.property.dto.response.UserDto;
import com.premisave.property.entity.Address;
import com.premisave.property.entity.Tenant;
import com.premisave.property.exception.BadRequestException;
import com.premisave.property.exception.ConflictException;
import com.premisave.property.exception.ResourceNotFoundException;
import com.premisave.property.exception.ServiceOfflineException;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.FeignFailures;
import com.premisave.property.repository.TenantRepository;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantService {

    private final TenantRepository tenantRepository;
    private final AuthServiceClient authServiceClient;

    @Value("${app.api-key}")
    private String internalApiKey;

    /**
     * Finds people by name, email or phone among the profiles in auth-service, for an owner who wants to register
     * someone as a tenant. Each result says whether that person can be registered now: they must be a user with a
     * verified identity document, and not already a tenant. Contact details are partly hidden.
     */
    public List<TenantCandidate> findCandidates(String term, String authHeader) {
        String q = term == null ? "" : term.trim();
        if (q.length() < 3) {
            return List.of();
        }
        List<UserDto> found;
        try {
            found = authServiceClient.searchUsers(q, authHeader);
        } catch (FeignException e) {
            throw FeignFailures.toServiceException(e, ExternalService.AUTH, "search for people", "Nothing has been changed.");
        }
        List<UserDto> people = found == null ? List.<UserDto>of()
                : found.stream().filter(u -> u.getId() != null && !Boolean.FALSE.equals(u.getActive())).limit(10).toList();
        Map<String, Tenant> tenants = tenantRepository
                .findByUserIdIn(people.stream().map(UserDto::getId).toList())
                .stream()
                .collect(Collectors.toMap(Tenant::getUserId, Function.identity(), (x, y) -> x));
        return people.stream().map(u -> {
            Tenant t = tenants.get(u.getId());
            String status = t != null ? TenantCandidate.ALREADY_TENANT
                    : Boolean.TRUE.equals(u.getIdVerified()) ? TenantCandidate.READY : TenantCandidate.ID_NOT_VERIFIED;
            return new TenantCandidate(u.getId(), u.getFullName(), maskEmail(u.getEmail()), maskPhone(u.getPhoneNumber()),
                    u.getProfilePictureUrl(), status, t == null ? null : t.getId(), t == null ? null : t.getIsBlacklisted());
        }).toList();
    }

    /**
     * Registers a person as a tenant from their own profile: name, phone, email, address and the verified identity
     * document all come from auth-service, nothing is typed. The person has to have a verified document, so a profile
     * that is incomplete is refused with a plain reason. If they are already a tenant the existing record is refreshed
     * from the profile and returned, so the owner can carry on and lease to them.
     */
    @Transactional
    public TenantResponse registerFromProfile(String profileUserId) {
        UserDto person = fetchProfileForRegistration(profileUserId);
        if (Boolean.FALSE.equals(person.getActive())) {
            throw new BadRequestException("This account is not active, so it cannot be registered as a tenant.");
        }

        Tenant existing = tenantRepository.findByUserId(profileUserId).orElse(null);
        if (existing != null) {
            applyProfile(existing, person);
            return toResponse(tenantRepository.save(existing));
        }

        requireVerifiedIdentity(person, person.getFullName() == null || person.getFullName().isBlank()
                ? "This person" : person.getFullName());
        if (person.getEmail() != null) {
            tenantRepository.findByEmail(person.getEmail()).ifPresent(other -> {
                throw new ConflictException("A tenant with this email is already registered");
            });
        }

        Tenant tenant = new Tenant();
        tenant.setUserId(profileUserId);
        tenant.setIsActive(true);
        tenant.setIsBlacklisted(false);
        applyProfile(tenant, person);
        return toResponse(tenantRepository.save(tenant));
    }

    /**
     * One-click tenant registration for the person themselves: name, phone, email, address and the verified identity
     * document are taken from their auth-service account (via their own JWT, forwarded to /profile/me) instead of being
     * typed again. The account must have a verified identity document. Occupation is optional and can be added
     * afterwards via updateTenantByUserId().
     */
    @Transactional
    public TenantResponse quickRegisterTenant(String userId, String authHeader) {
        tenantRepository.findByUserId(userId).ifPresent(existing -> {
            throw new ConflictException("A tenant profile already exists for this user");
        });

        UserDto authUser = fetchAuthUser(authHeader);
        requireCompleteAuthProfile(authUser);

        if (authUser.getEmail() != null) {
            tenantRepository.findByEmail(authUser.getEmail()).ifPresent(existing -> {
                throw new ConflictException("A tenant with this email is already registered");
            });
        }

        requireVerifiedIdentity(authUser, "Your account");

        Tenant tenant = new Tenant();
        tenant.setUserId(userId);
        tenant.setIsActive(true);
        tenant.setIsBlacklisted(false);
        applyProfile(tenant, authUser);

        return toResponse(tenantRepository.save(tenant));
    }

    /**
     * Overwrites name, phone, email and identity document on the tenant profile to match
     * whatever is currently on file in auth-service. Auth-service is
     * always treated as the source of truth for these fields — any local
     * edits made directly on the tenant profile are discarded on sync.
     */
    @Transactional
    public TenantResponse syncTenantWithAuthProfile(String userId, String authHeader) {
        Tenant tenant = findTenantByUserIdOrThrow(userId);

        UserDto authUser = fetchAuthUser(authHeader);
        requireCompleteAuthProfile(authUser);

        applyProfile(tenant, authUser);

        return toResponse(tenantRepository.save(tenant));
    }

    /**
     * Lets the frontend check whether the tenant profile has drifted from
     * auth-service before prompting the user to sync, rather than syncing
     * unconditionally on every page load.
     */
    public ProfileSyncStatusResponse checkTenantSyncStatus(String userId, String authHeader) {
        Tenant tenant = findTenantByUserIdOrThrow(userId);
        UserDto authUser = fetchAuthUser(authHeader);

        List<String> outOfSync = new ArrayList<>();
        if (!Objects.equals(tenant.getFullName(), authUser.getFullName())) {
            outOfSync.add("fullName");
        }
        if (!Objects.equals(tenant.getPhoneNumber(), authUser.getPhoneNumber())) {
            outOfSync.add("phoneNumber");
        }
        if (!Objects.equals(tenant.getEmail(), authUser.getEmail())) {
            outOfSync.add("email");
        }
        if (!Objects.equals(tenant.getIdNumber(), authUser.getIdNumber())
                || Boolean.TRUE.equals(tenant.getIdVerified()) != Boolean.TRUE.equals(authUser.getIdVerified())) {
            outOfSync.add("idNumber");
        }

        ProfileSyncStatusResponse response = new ProfileSyncStatusResponse();
        response.setInSync(outOfSync.isEmpty());
        response.setOutOfSyncFields(outOfSync);
        response.setLatestFullName(authUser.getFullName());
        response.setLatestPhoneNumber(authUser.getPhoneNumber());
        response.setLatestEmail(authUser.getEmail());
        response.setLatestIdNumber(authUser.getIdNumber());
        response.setLatestIdVerified(Boolean.TRUE.equals(authUser.getIdVerified()));
        return response;
    }

    /**
     * Fetches the caller's own profile from auth-service by forwarding
     * their JWT to /profile/me — auth-service enforces its own
     * authentication on this call rather than us trusting a shared
     * internal API key.
     */
    private UserDto fetchAuthUser(String authHeader) {
        UserDto authUser;
        try {
            authUser = authServiceClient.getMyProfile(authHeader);
        } catch (FeignException e) {
            // Offline => friendly 503 (nothing has been saved yet); 401/403 => sign in again.
            throw FeignFailures.toServiceException(e, ExternalService.AUTH,
                    "verify your account", "Nothing has been changed.");
        }
        if (authUser == null) {
            throw new ResourceNotFoundException("User account not found in auth service");
        }
        return authUser;
    }

    // Defensive guard: re-checks the basics against whatever auth-service actually returned.
    private void requireCompleteAuthProfile(UserDto authUser) {
        if (authUser.getFullName() == null || authUser.getFullName().isBlank()) {
            throw new BadRequestException(
                    "Your account is missing a full name. Please update your profile before continuing.");
        }
        if (authUser.getPhoneNumber() == null || authUser.getPhoneNumber().isBlank()) {
            throw new BadRequestException(
                    "Your account is missing a phone number. Please update your profile before continuing.");
        }
    }

    private void requireVerifiedIdentity(UserDto authUser, String who) {
        if (!Boolean.TRUE.equals(authUser.getIdVerified()) || authUser.getIdNumber() == null || authUser.getIdNumber().isBlank()) {
            throw new BadRequestException(who + " has not completed the profile yet: an identity document "
                    + "(national ID or driving licence) has to be added and verified in the profile first.");
        }
    }

    /** Copies what auth-service knows onto the tenant. The profile is the source of truth for all of it. */
    private void applyProfile(Tenant tenant, UserDto person) {
        tenant.setFullName(person.getFullName());
        tenant.setPhoneNumber(person.getPhoneNumber());
        tenant.setEmail(person.getEmail());
        tenant.setIdType(person.getIdType());
        tenant.setIdNumber(person.getIdNumber());
        tenant.setIdVerified(Boolean.TRUE.equals(person.getIdVerified()));
        if (tenant.getCurrentAddress() == null
                && ((person.getAddress1() != null && !person.getAddress1().isBlank())
                || (person.getCountry() != null && !person.getCountry().isBlank()))) {
            Address address = new Address();
            address.setStreet(person.getAddress1());
            address.setCountry(person.getCountry());
            tenant.setCurrentAddress(address);
        }
    }

    /** The full profile of another person, asked of auth-service with the service key (the caller's token cannot see an ID number). */
    private UserDto fetchProfileForRegistration(String profileUserId) {
        try {
            UserDto person = authServiceClient.getUserById(profileUserId, internalApiKey);
            if (person == null) {
                throw new ResourceNotFoundException("That person's account could not be found");
            }
            return person;
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("That person's account could not be found");
        } catch (FeignException e) {
            if (!FeignFailures.looksOffline(e)) {
                log.error("auth-service lookup of user {} failed (HTTP {}): {}", profileUserId, e.status(), e.getMessage());
            }
            throw new ServiceOfflineException(ExternalService.AUTH, "register this tenant", "Nothing has been changed.");
        }
    }

    /** Finds tenants by part of a name, email or phone number. Needs at least three characters and returns ten at most. */
    public List<TenantSummary> search(String term) {
        String q = term == null ? "" : term.trim();
        if (q.length() < 3) {
            return List.of();
        }
        return tenantRepository
                .findTop10ByFullNameContainingIgnoreCaseOrEmailContainingIgnoreCaseOrPhoneNumberContaining(q, q, q)
                .stream()
                .map(t -> new TenantSummary(t.getId(), t.getFullName(), maskEmail(t.getEmail()), maskPhone(t.getPhoneNumber()),
                        t.getIsBlacklisted()))
                .toList();
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String name = email.substring(0, at);
        return (name.length() <= 2 ? name.substring(0, Math.min(1, name.length())) : name.substring(0, 2)) + "..." + email.substring(at);
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 5) {
            return phone;
        }
        return phone.substring(0, 4) + "..." + phone.substring(phone.length() - 2);
    }

    public TenantResponse getTenantById(String id) {
        return toResponse(findTenantOrThrow(id));
    }

    public TenantResponse getTenantByUserId(String userId) {
        return toResponse(findTenantByUserIdOrThrow(userId));
    }

    @Transactional
    public TenantResponse updateTenantByUserId(UpdateTenantRequest request, String userId) {
        Tenant tenant = findTenantByUserIdOrThrow(userId);

        if (request.getFullName() != null) {
            tenant.setFullName(request.getFullName());
        }
        if (request.getPhoneNumber() != null) {
            tenant.setPhoneNumber(request.getPhoneNumber());
        }
        if (request.getEmail() != null) {
            tenant.setEmail(request.getEmail());
        }
        if (request.getOccupation() != null) {
            tenant.setOccupation(request.getOccupation());
        }

        return toResponse(tenantRepository.save(tenant));
    }

    // Called by BlacklistedTenantService to keep the flag on Tenant in sync
    @Transactional
    public void setBlacklisted(String tenantId, boolean blacklisted) {
        Tenant tenant = findTenantOrThrow(tenantId);
        tenant.setIsBlacklisted(blacklisted);
        tenantRepository.save(tenant);
    }

    private Tenant findTenantOrThrow(String id) {
        return tenantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }

    private Tenant findTenantByUserIdOrThrow(String userId) {
        return tenantRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant profile not found"));
    }

    private AddressResponse toAddressResponse(Address address) {
        if (address == null) {
            return null;
        }
        AddressResponse response = new AddressResponse();
        response.setStreet(address.getStreet());
        response.setCity(address.getCity());
        response.setState(address.getState());
        response.setCountry(address.getCountry());
        response.setPostalCode(address.getPostalCode());
        response.setLandmark(address.getLandmark());
        return response;
    }

    private TenantResponse toResponse(Tenant tenant) {
        TenantResponse response = new TenantResponse();
        response.setId(tenant.getId());
        response.setUserId(tenant.getUserId());
        response.setFullName(tenant.getFullName());
        response.setPhoneNumber(tenant.getPhoneNumber());
        response.setEmail(tenant.getEmail());
        response.setIdType(tenant.getIdType());
        response.setIdNumber(tenant.getIdNumber());
        response.setIdVerified(Boolean.TRUE.equals(tenant.getIdVerified()));
        response.setOccupation(tenant.getOccupation());
        response.setCurrentAddress(toAddressResponse(tenant.getCurrentAddress()));
        response.setIsActive(tenant.getIsActive());
        response.setIsBlacklisted(tenant.getIsBlacklisted());
        response.setCreatedAt(tenant.getCreatedAt());
        response.setUpdatedAt(tenant.getUpdatedAt());
        return response;
    }
}