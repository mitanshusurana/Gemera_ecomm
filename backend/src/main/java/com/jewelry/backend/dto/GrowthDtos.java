package com.jewelry.backend.dto;

import com.jewelry.backend.entity.Lead;
import com.jewelry.backend.entity.SocialPost;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request and response shapes of the leads and social-queue admin APIs. */
public final class GrowthDtos {

    private GrowthDtos() {
    }

    /** Body of POST and PUT /admin/leads; every field optional on PUT except what is being changed. */
    @Data
    public static class LeadRequest {
        private String name;
        private String businessName;
        private Lead.Type type;
        private String city;
        private String country;
        private String phone;
        private String email;
        private String instagram;
        private String website;
        private String source;
        private String sourceUrl;
        private String interest;
        private String notes;
        private String suggestedMessage;
        private Lead.Stage stage;
        private Integer score;
        private String assignedTo;
        private LocalDateTime nextFollowUpAt;
    }

    @Data
    public static class LeadResponse {
        private UUID id;
        private String name;
        private String businessName;
        private Lead.Type type;
        private String city;
        private String country;
        private String phone;
        private String email;
        private String instagram;
        private String website;
        private String source;
        private String sourceUrl;
        private String interest;
        private String notes;
        private String suggestedMessage;
        private Lead.Stage stage;
        private Integer score;
        private String assignedTo;
        private LocalDateTime lastContactedAt;
        private LocalDateTime nextFollowUpAt;
        private String createdBy;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        /** https://wa.me link with the suggested message prefilled; null without a phone. */
        private String whatsappUrl;
    }

    /** Result of POST /admin/leads: the lead, and whether an existing row was matched instead of created. */
    public record LeadUpsertResult(LeadResponse lead, boolean duplicate) {
    }

    /** Body of POST /admin/leads/bulk. */
    @Data
    public static class LeadBulkRequest {
        private List<LeadRequest> leads;
    }

    public record LeadBulkResult(int created, int duplicates, int rejected, List<String> errors) {
    }

    /** Body of POST /admin/leads/{id}/stage. */
    @Data
    public static class LeadStageRequest {
        private Lead.Stage stage;
        private String note;
        private LocalDateTime nextFollowUpAt;
    }

    public record LeadSummary(Map<Lead.Stage, Long> byStage, long createdLast7Days, long followUpsDue) {
    }

    /** Body of POST and PUT /admin/social-posts. */
    @Data
    public static class SocialPostRequest {
        private SocialPost.Channel channel;
        private UUID productId;
        private String imageUrl;
        private String caption;
        private LocalDateTime scheduledAt;
        /** Ask for APPROVED straight away; honoured for staff, and for automation when socialAutoPublish is on. */
        private Boolean approve;
    }

    @Data
    public static class SocialPostResponse {
        private UUID id;
        private SocialPost.Channel channel;
        private SocialPost.Status status;
        private UUID productId;
        private String productName;
        private String imageUrl;
        private String caption;
        private LocalDateTime scheduledAt;
        private LocalDateTime publishedAt;
        private String externalId;
        private String permalink;
        private String lastError;
        private int attempts;
        private String createdBy;
        private LocalDateTime createdAt;
    }

    /** GET /admin/social-posts/status: which channels can publish and the queue counts. */
    public record SocialStatus(boolean instagramConfigured, boolean facebookConfigured, boolean autoPublish,
                               Map<SocialPost.Status, Long> counts) {
    }
}
