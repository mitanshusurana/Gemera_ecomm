package com.jewelry.backend.controller;

import com.jewelry.backend.dto.GrowthDtos.LeadBulkRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadBulkResult;
import com.jewelry.backend.dto.GrowthDtos.LeadRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadResponse;
import com.jewelry.backend.dto.GrowthDtos.LeadStageRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadSummary;
import com.jewelry.backend.dto.GrowthDtos.LeadUpsertResult;
import com.jewelry.backend.entity.Lead;
import com.jewelry.backend.service.growth.LeadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/leads")
@Tag(name = "Admin Leads", description = "Prospective buyers: capture, de-duplication and the sales pipeline")
public class AdminLeadController {

    @Autowired
    LeadService leadService;

    @GetMapping
    @PreAuthorize("@access.has('leads.read')")
    @Operation(summary = "Search leads, newest first (stage filter, free text over name, business, city, interest, phone, e-mail)")
    public ResponseEntity<Page<LeadResponse>> list(@RequestParam(required = false) Lead.Stage stage,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(leadService.search(stage, q, page, size));
    }

    @GetMapping("/summary")
    @PreAuthorize("@access.has('leads.read')")
    @Operation(summary = "Counts by stage, leads added in the last 7 days and follow-ups due")
    public ResponseEntity<LeadSummary> summary() {
        return ResponseEntity.ok(leadService.summary());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@access.has('leads.read')")
    public ResponseEntity<LeadResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(leadService.get(id));
    }

    @PostMapping
    @PreAuthorize("@access.has('leads.write')")
    @Operation(summary = "Add a lead; a lead sharing a phone, e-mail, Instagram handle or website is updated instead (duplicate=true)")
    public ResponseEntity<LeadUpsertResult> create(@RequestBody LeadRequest request) {
        LeadUpsertResult result = leadService.create(request);
        return ResponseEntity.status(result.duplicate() ? 200 : 201).body(result);
    }

    @PostMapping("/bulk")
    @PreAuthorize("@access.has('leads.write')")
    @Operation(summary = "Add up to 100 leads; each is de-duplicated like POST /admin/leads")
    public ResponseEntity<LeadBulkResult> bulk(@RequestBody LeadBulkRequest request) {
        return ResponseEntity.ok(leadService.createAll(request == null ? null : request.getLeads()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@access.has('leads.write')")
    public ResponseEntity<LeadResponse> update(@PathVariable UUID id, @RequestBody LeadRequest request) {
        return ResponseEntity.ok(leadService.update(id, request));
    }

    @PostMapping("/{id}/stage")
    @PreAuthorize("@access.has('leads.write')")
    @Operation(summary = "Move a lead to a stage with an optional note and follow-up date (CONTACTED sets a 3-day follow-up)")
    public ResponseEntity<LeadResponse> stage(@PathVariable UUID id, @RequestBody LeadStageRequest request) {
        return ResponseEntity.ok(leadService.changeStage(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@access.has('leads.write') and @access.currentRole() != 'AUTOMATION'")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        leadService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
