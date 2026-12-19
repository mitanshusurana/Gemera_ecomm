package com.jewelry.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One post in the social queue. INSTAGRAM and FACEBOOK posts are published by
 * {@link com.jewelry.backend.service.social.SocialPublishJob} at {@link #scheduledAt} once
 * APPROVED; WHATSAPP_STATUS has no publishing API, so it stays a ready-to-copy line the
 * admin shows on the day (staff mark it PUBLISHED after posting it).
 */
@Entity
@Table(name = "social_posts", indexes = {
        @Index(name = "idx_social_posts_due", columnList = "status, scheduledAt")
})
@Getter
@Setter
public class SocialPost extends BaseEntity {

    public enum Channel { INSTAGRAM, FACEBOOK, WHATSAPP_STATUS }

    /**
     * DRAFT waits for a person; APPROVED is published at scheduledAt; PUBLISHING is claimed by
     * the job; PUBLISHED and FAILED are final for that attempt; CANCELLED is withdrawn.
     */
    public enum Status { DRAFT, APPROVED, PUBLISHING, PUBLISHED, FAILED, CANCELLED }

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private Status status = Status.DRAFT;

    /** The product the post features, if any; its photo is used when imageUrl is blank. */
    private UUID productId;

    /** Public https JPEG or PNG URL. */
    @Column(length = 1000)
    private String imageUrl;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String caption;

    private LocalDateTime scheduledAt;
    private LocalDateTime publishedAt;

    /** Media / post id returned by the network. */
    private String externalId;

    @Column(length = 1000)
    private String permalink;

    @Column(length = 1000)
    private String lastError;

    private int attempts;

    private String createdBy;
}
