package com.jewelry.backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A review as the back office sees it ({@code /api/v1/admin/reviews}). The
 * reviewer is a display name only: no e-mail, phone or user id.
 */
@Data
public class AdminReviewDTO {
    private UUID id;
    private Integer rating;
    private String comment;
    /** PENDING, APPROVED or REJECTED; never null (a row without a status is reported as APPROVED). */
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime moderatedAt;
    private String moderationNote;
    private UUID productId;
    private String productName;
    private String productSku;
    private String reviewerName;
}
