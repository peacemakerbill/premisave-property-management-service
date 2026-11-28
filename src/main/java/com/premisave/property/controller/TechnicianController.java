package com.premisave.property.controller;

import com.premisave.property.dto.technician.TechnicianDtos.PageDto;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianCard;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDetail;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.RequiresServices;
import com.premisave.property.service.TechnicianDirectoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Finding a technician to give a job to. Only accounts with the technician role appear. Results carry a distance when
 * the customer's position (lat and lng) is sent, and say whether the technician is ready to start.
 */
@RestController
@RequestMapping("/api/v1/technicians")
@RequiredArgsConstructor
public class TechnicianController {

    private final TechnicianDirectoryService directory;

    /**
     * category: a work type such as PLUMBING. q: a skill, name or town.
     * sort: nearest (default with a position), rating, experience or jobs.
     */
    @RequiresServices(value = ExternalService.AUTH, action = "search for technicians")
    @GetMapping("/search")
    public ResponseEntity<PageDto<TechnicianCard>> search(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double maxKm,
            @RequestParam(defaultValue = "false") boolean availableOnly,
            @RequestParam(defaultValue = "false") boolean inServiceAreaOnly,
            @RequestParam(required = false) Double minRating,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(directory.search(category, q, lat, lng, maxKm, availableOnly, inServiceAreaOnly,
                minRating, sort, page, size));
    }

    @RequiresServices(value = ExternalService.AUTH, action = "load this technician")
    @GetMapping("/{userId}")
    public ResponseEntity<TechnicianDetail> detail(@PathVariable String userId,
                                                   @RequestParam(required = false) Double lat,
                                                   @RequestParam(required = false) Double lng) {
        return ResponseEntity.ok(directory.detail(userId, lat, lng));
    }
}
