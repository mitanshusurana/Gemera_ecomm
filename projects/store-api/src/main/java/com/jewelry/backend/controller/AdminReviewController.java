package com.jewelry.backend.controller;

import com.jewelry.backend.dto.AdminReviewDTO;
import com.jewelry.backend.service.ReviewService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Review moderation. A customer's review is PENDING until staff approve it;
 * only approved reviews reach the storefront.
 */
@RestController
@RequestMapping("/api/v1/admin/reviews")
@Tag(name = "Admin Reviews", description = "Moderation of product reviews: approve, reject, delete")
public class AdminReviewController {

    @Autowired
    ReviewService reviewService;

    @GetMapping
    @PreAuthorize("@access.has('reviews.write')")
    @Operation(summary = "List reviews, newest first, optionally filtered by status (PENDING, APPROVED, REJECTED)")
    public ResponseEntity<Page<AdminReviewDTO>> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(reviewService.listForModeration(status, page, size));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("@access.has('reviews.write')")
    @Operation(summary = "Approve a review so it shows on the product page")
    public ResponseEntity<AdminReviewDTO> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(reviewService.approve(id));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("@access.has('reviews.write')")
    @Operation(summary = "Reject a review (hidden from the storefront); optional body {note}")
    public ResponseEntity<AdminReviewDTO> reject(@PathVariable UUID id,
                                                 @RequestBody(required = false) Map<String, String> body) {
        String note = body == null ? null : body.get("note");
        return ResponseEntity.ok(reviewService.reject(id, note));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@access.has('reviews.write')")
    @Operation(summary = "Delete a review permanently")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        reviewService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
