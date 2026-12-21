package com.jewelry.backend.controller;

import com.jewelry.backend.dto.CertificateDetailDTO;
import com.jewelry.backend.service.CertificateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/certificates")

@Tag(name = "Certificates", description = "Certificate Verification APIs")
public class CertificateController {

    @Autowired
    private CertificateService certificateService;

    @GetMapping("/{reportNumber}")
    @Operation(summary = "Verify certificate: Certificate table first, then a product's lab report number")
    public ResponseEntity<CertificateDetailDTO> verifyCertificate(@PathVariable String reportNumber) {
        return ResponseEntity.ok(certificateService.getCertificateDetail(reportNumber));
    }

    @GetMapping("/{reportNumber}/download")
    @Operation(summary = "Download the registered certificate's PDF as stored, or a one-page summary of the record when no PDF is stored")
    public ResponseEntity<byte[]> downloadCertificate(@PathVariable String reportNumber) {
        byte[] pdf = certificateService.downloadCertificate(reportNumber);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=certificate_" + reportNumber + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }
}
