package com.premisave.property.service;

import com.premisave.property.dto.technician.TechnicianDtos.PageDto;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianCard;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDetail;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDto;
import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.repository.TechnicianJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finding a technician. The auth service knows who is a technician, where they work and whether they are available
 * (only accounts with the technician role are ever returned). This service adds what only it can see: how many jobs a
 * technician has already taken on, which decides whether they are really ready to start.
 */
@Service
@RequiredArgsConstructor
public class TechnicianDirectoryService {

    private final TechnicianAuthGateway gateway;
    private final TechnicianJobRepository jobs;

    /** A technician with this many agreed jobs on is shown as fully booked. */
    @Value("${technician-jobs.max-active-jobs:3}")
    private int maxActiveJobs;

    public PageDto<TechnicianCard> search(String category, String q, Double lat, Double lng, Double maxKm,
                                          boolean availableOnly, boolean inServiceAreaOnly, Double minRating,
                                          String sort, int page, int size) {
        PageDto<TechnicianDto> found = gateway.search(category, q, lat, lng, maxKm, availableOnly, inServiceAreaOnly,
                minRating, sort, page, size);
        List<TechnicianDto> content = found.content() == null ? List.of() : found.content();
        Map<String, Integer> active = activeJobs(content);
        List<TechnicianCard> cards = content.stream().map(t -> card(t, active.getOrDefault(t.userId(), 0))).toList();
        return new PageDto<>(cards, found.page(), found.size(), found.totalElements(), found.totalPages());
    }

    public TechnicianDetail detail(String userId, Double lat, Double lng) {
        TechnicianDto technician = gateway.technician(userId, lat, lng);
        int active = (int) jobs.countByTechnicianUserIdAndStatusIn(userId, JobStatus.COMMITTED);
        return new TechnicianDetail(card(technician, active), gateway.reviews(userId, 20));
    }

    private Map<String, Integer> activeJobs(List<TechnicianDto> technicians) {
        Map<String, Integer> counts = new HashMap<>();
        if (technicians.isEmpty()) {
            return counts;
        }
        List<String> ids = technicians.stream().map(TechnicianDto::userId).toList();
        for (TechnicianJob job : jobs.findByTechnicianUserIdInAndStatusIn(ids, JobStatus.COMMITTED)) {
            counts.merge(job.getTechnicianUserId(), 1, Integer::sum);
        }
        return counts;
    }

    TechnicianCard card(TechnicianDto technician, int activeJobs) {
        boolean available = "AVAILABLE".equals(technician.availability());
        boolean ready = available && activeJobs < maxActiveJobs;
        String label;
        if (!available) {
            label = technician.availabilityLabel() != null ? technician.availabilityLabel() : "Not available";
        } else if (activeJobs >= maxActiveJobs) {
            label = "Fully booked";
        } else if (activeJobs == 0) {
            label = "Ready to start now";
        } else {
            label = "Ready, " + activeJobs + (activeJobs == 1 ? " job on" : " jobs on");
        }
        return new TechnicianCard(technician, activeJobs, ready, label);
    }
}
