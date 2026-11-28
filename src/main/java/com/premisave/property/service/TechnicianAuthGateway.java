package com.premisave.property.service;

import com.premisave.property.client.AuthServiceClient;
import com.premisave.property.dto.response.UserDto;
import com.premisave.property.dto.technician.TechnicianDtos.PageDto;
import com.premisave.property.dto.technician.TechnicianDtos.RatingCall;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDto;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianReviewDto;
import com.premisave.property.exception.ResourceNotFoundException;
import com.premisave.property.exception.ServiceOfflineException;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.FeignFailures;
import com.premisave.property.health.ServiceHealthMonitor;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

/**
 * Every call to the auth service about technicians, in one place. A missing technician becomes a 404, an auth service
 * that cannot be reached becomes the usual "service is offline" answer, and anything else is left to the global
 * handler.
 */
@Service
@RequiredArgsConstructor
public class TechnicianAuthGateway {

    private final AuthServiceClient authServiceClient;
    private final ServiceHealthMonitor healthMonitor;

    @Value("${app.api-key}")
    private String internalApiKey;

    public PageDto<TechnicianDto> search(String category, String q, Double lat, Double lng, Double maxKm,
                                         boolean availableOnly, boolean inServiceAreaOnly, Double minRating,
                                         String sort, int page, int size) {
        return call("find technicians", () -> authServiceClient.searchTechnicians(blankToNull(category), blankToNull(q),
                lat, lng, maxKm, availableOnly, inServiceAreaOnly, minRating, blankToNull(sort), page, size, internalApiKey));
    }

    /** The technician, or a 404 when the account is not (or no longer) an active technician. */
    public TechnicianDto technician(String userId, Double lat, Double lng) {
        return call("find this technician", () -> authServiceClient.getTechnician(userId, lat, lng, internalApiKey));
    }

    public List<TechnicianReviewDto> reviews(String userId, int limit) {
        return call("load reviews", () -> authServiceClient.getTechnicianReviews(userId, limit, internalApiKey));
    }

    public TechnicianReviewDto rate(String technicianId, RatingCall body) {
        return call("save your rating", () -> authServiceClient.rateTechnician(technicianId, body, internalApiKey));
    }

    public void jobCompleted(String technicianId) {
        call("update the technician's record", () -> authServiceClient.technicianJobCompleted(technicianId, internalApiKey));
    }

    /** An account by id. Used for names and the wallet account (the email). */
    public UserDto user(String userId) {
        return call("look up an account", () -> authServiceClient.getUserById(userId, internalApiKey));
    }

    private <T> T call(String action, Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("We could not find that technician. They may have left the platform.");
        } catch (FeignException e) {
            if (FeignFailures.looksOffline(e)) {
                healthMonitor.markDown(ExternalService.AUTH);
                throw new ServiceOfflineException(ExternalService.AUTH, action, null);
            }
            throw e;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
