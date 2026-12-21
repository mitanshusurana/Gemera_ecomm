package com.jewelry.backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

/** Request and response shapes of JournalController and AdminJournalController. */
public final class JournalDtos {

    private JournalDtos() {
    }

    /** One row of GET /journal: what the storefront list and the "More guides" cards show. */
    @Data
    public static class JournalSummaryDTO {
        private String slug;
        private String title;
        private String summary;
        private String topic;
        private Integer readingMinutes;
    }

    /** GET /journal/{slug}: one published guide with its body (format: see the JournalArticle entity). */
    @Data
    public static class JournalArticleDTO {
        private String slug;
        private String title;
        private String summary;
        private String topic;
        private Integer readingMinutes;
        private String body;
    }

    /**
     * Admin view of a guide; also the create and update body of AdminJournalController.
     * The server owns id, createdAt and updatedAt.
     */
    @Data
    public static class AdminJournalArticleDTO {
        private UUID id;
        private String slug;
        private String title;
        private String summary;
        private String topic;
        /** Left empty, it is estimated from the length of the body. */
        private Integer readingMinutes;
        private String body;
        private Boolean published;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }
}
