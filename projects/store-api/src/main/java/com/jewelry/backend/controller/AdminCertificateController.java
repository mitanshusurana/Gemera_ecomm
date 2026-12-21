package com.jewelry.backend.controller;

import com.jewelry.backend.dto.CertificateDTO;
import com.jewelry.backend.service.CertificateService;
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

/**
 * The certificate register behind the storefront's verify page. Certificates
 * are catalogue data, so every method asks for {@code products.write}. The
 * report file itself is uploaded through POST /api/v1/products/upload-image
 * (same permission) and its URL is sent here as {@code fileUrl}.
 */
@RestController
@RequestMapping("/api/v1/admin/certificates")
@Tag(name = "Admin Certificates", description = "Admin API for the register of lab certificates")
public class AdminCertificateController {

    @Autowired
    CertificateService certificateService;

    @GetMapping
    @PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
    @Operation(summary = "List registered certificates, newest first; search matches part of the report number")
    public ResponseEntity<Page<CertificateDTO>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        return ResponseEntity.ok(certificateService.list(search, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
    @Operation(summary = "One registered certificate")
    public ResponseEntity<CertificateDTO> get(@PathVariable UUID id) {
        return ResponseEntity.ok(certificateService.get(id));
    }

    @PostMapping
    @PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
    @Operation(summary = "Register a certificate (lab and report number required; 409 when the number is already registered)")
    public ResponseEntity<CertificateDTO> create(@RequestBody CertificateDTO request) {
        return ResponseEntity.status(201).body(certificateService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
    @Operation(summary = "Update a certificate (replaces every editable field)")
    public ResponseEntity<CertificateDTO> update(@PathVariable UUID id, @RequestBody CertificateDTO request) {
        return ResponseEntity.ok(certificateService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
    @Operation(summary = "Delete a certificate from the register")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        certificateService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
