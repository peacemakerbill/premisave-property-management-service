package com.premisave.property.controller;

import com.premisave.property.dto.technician.TechnicianDtos.CreateJobRequest;
import com.premisave.property.dto.technician.TechnicianDtos.CustomerSummary;
import com.premisave.property.dto.technician.TechnicianDtos.DoneRequest;
import com.premisave.property.dto.technician.TechnicianDtos.JobView;
import com.premisave.property.dto.technician.TechnicianDtos.OfferRequest;
import com.premisave.property.dto.technician.TechnicianDtos.RateRequest;
import com.premisave.property.dto.technician.TechnicianDtos.ReasonRequest;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDashboard;
import com.premisave.property.enums.JobStatus;
import com.premisave.property.health.ExternalService;
import com.premisave.property.health.RequiresServices;
import com.premisave.property.service.TechnicianDashboardService;
import com.premisave.property.service.TechnicianJobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Jobs between customers (home owners and tenants) and technicians. What each side may do, and when, is decided in
 * the service and reported back in every job as {@code actions}.
 */
@RestController
@RequestMapping("/api/v1/technician-jobs")
@RequiredArgsConstructor
public class TechnicianJobController {

    private final TechnicianJobService service;
    private final TechnicianDashboardService dashboard;

    /** Ask a technician to do a job. Add maintenanceId to answer a tenant's maintenance request. */
    @RequiresServices(value = ExternalService.AUTH, action = "request a technician")
    @PostMapping
    public ResponseEntity<JobView> create(@Valid @RequestBody CreateJobRequest request) {
        return ResponseEntity.status(201).body(service.create(request));
    }

    /** My jobs, newest first. as: technician or customer (defaults to what suits my account). */
    @GetMapping
    public ResponseEntity<List<JobView>> list(@RequestParam(required = false) String as,
                                              @RequestParam(required = false) JobStatus status) {
        return ResponseEntity.ok(service.list(as, status));
    }

    @PreAuthorize("hasRole('TECHNICIAN')")
    @GetMapping("/dashboard")
    public ResponseEntity<TechnicianDashboard> technicianDashboard() {
        return ResponseEntity.ok(dashboard.technician());
    }

    @GetMapping("/summary")
    public ResponseEntity<CustomerSummary> customerSummary() {
        return ResponseEntity.ok(dashboard.customer());
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobView> get(@PathVariable String id) {
        return ResponseEntity.ok(service.get(id));
    }

    /** Either side proposes a price. The technician's first offer is how a job is accepted. */
    @PostMapping("/{id}/offers")
    public ResponseEntity<JobView> offer(@PathVariable String id, @Valid @RequestBody OfferRequest request) {
        return ResponseEntity.ok(service.offer(id, request));
    }

    @PostMapping("/{id}/offers/accept")
    public ResponseEntity<JobView> acceptOffer(@PathVariable String id) {
        return ResponseEntity.ok(service.acceptOffer(id));
    }

    @PreAuthorize("hasRole('TECHNICIAN')")
    @PostMapping("/{id}/decline")
    public ResponseEntity<JobView> decline(@PathVariable String id, @Valid @RequestBody(required = false) ReasonRequest request) {
        return ResponseEntity.ok(service.decline(id, request == null ? null : request.reason()));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<JobView> cancel(@PathVariable String id, @Valid @RequestBody(required = false) ReasonRequest request) {
        return ResponseEntity.ok(service.cancel(id, request == null ? null : request.reason()));
    }

    @PreAuthorize("hasRole('TECHNICIAN')")
    @PostMapping("/{id}/start")
    public ResponseEntity<JobView> start(@PathVariable String id) {
        return ResponseEntity.ok(service.start(id));
    }

    @PreAuthorize("hasRole('TECHNICIAN')")
    @PostMapping("/{id}/done")
    public ResponseEntity<JobView> done(@PathVariable String id, @Valid @RequestBody(required = false) DoneRequest request) {
        return ResponseEntity.ok(service.done(id, request == null ? null : request.note()));
    }

    /** Pay the technician from my wallet. Safe to repeat. */
    @RequiresServices(value = {ExternalService.WALLET, ExternalService.AUTH},
            action = "process payments", reassurance = "Nothing has been charged.")
    @PostMapping("/{id}/pay")
    public ResponseEntity<JobView> pay(@PathVariable String id) {
        return ResponseEntity.ok(service.pay(id));
    }

    @RequiresServices(value = ExternalService.AUTH, action = "save your rating")
    @PostMapping("/{id}/rate")
    public ResponseEntity<JobView> rate(@PathVariable String id, @Valid @RequestBody RateRequest request) {
        return ResponseEntity.ok(service.rate(id, request));
    }
}
