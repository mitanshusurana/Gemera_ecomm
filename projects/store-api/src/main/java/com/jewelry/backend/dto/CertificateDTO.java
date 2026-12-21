package com.jewelry.backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Admin view of a registered certificate; also the create/update body for
 * AdminCertificateController. The public verify page gets CertificateDetailDTO.
 */
@Data
public class CertificateDTO {
    private UUID id;
    private String reportNumber;
    private String lab;
    private String dateIssued; // ISO date, e.g. 2024-03-31
    private String productName; // the stone or piece as the report describes it
    private Double carat;
    private String color;
    private String clarity;
    private String cut;
    private String shape;

    // The uploaded report (PDF or image): the URL the upload endpoint returned.
    private String fileUrl;
    // Read-only: set by the server to fileUrl when that file is an image.
    private String imageUrl;

    // Optional product link. A request may name the product by productSku or
    // by productId (the SKU wins); the response carries all three.
    private UUID productId;
    private String productSku;
    private String linkedProductName;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
