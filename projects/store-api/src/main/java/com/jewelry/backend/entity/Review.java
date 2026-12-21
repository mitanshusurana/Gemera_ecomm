package com.jewelry.backend.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Entity
@Table(name = "reviews")
@Data
@EqualsAndHashCode(callSuper = true)
public class Review extends BaseEntity {

    /** Moderation states. A new review is PENDING; only APPROVED reviews are shown to customers. */
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    private Integer rating;
    private String comment;

    @ManyToOne
    private User user;

    @ManyToOne
    private Product product;

    /**
     * PENDING, APPROVED or REJECTED. Null (rows created before the column
     * existed) counts as APPROVED: those reviews were already public.
     */
    private String status;

    /** When staff last approved or rejected the review; null until then. */
    private LocalDateTime moderatedAt;

    /** Optional staff note recorded with a rejection. Never shown to customers. */
    private String moderationNote;
}
