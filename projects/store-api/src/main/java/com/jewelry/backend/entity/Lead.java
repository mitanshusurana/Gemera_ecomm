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

/**
 * A prospective buyer: a jeweller, designer, wholesaler, corporate gifting buyer or retail
 * customer found by the lead-scout team, captured from a storefront form, or added by staff.
 * Contact details are business contacts published by the lead themselves; staff send the
 * first message by hand (the admin opens WhatsApp or e-mail with {@link #suggestedMessage}).
 */
@Entity
@Table(name = "leads", indexes = {
        @Index(name = "idx_leads_stage", columnList = "stage"),
        @Index(name = "idx_leads_phone", columnList = "phone"),
        @Index(name = "idx_leads_email", columnList = "email")
})
@Getter
@Setter
public class Lead extends BaseEntity {

    public enum Stage { NEW, CONTACTED, REPLIED, QUALIFIED, QUOTED, WON, LOST, DO_NOT_CONTACT }

    public enum Type { RETAILER, WHOLESALER, DESIGNER, EXPORTER, CORPORATE, INFLUENCER, CONSUMER, OTHER }

    @Column(nullable = false)
    private String name;

    private String businessName;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Type type = Type.OTHER;

    private String city;
    private String country;
    private String phone;
    private String email;
    private String instagram;
    private String website;

    /** Where the lead came from: lead-scout, storefront-inquiry, rfq, appointment, manual, ... */
    @Column(length = 40)
    private String source;

    /** Public page where the lead was found (directory listing, Instagram profile, ...). */
    @Column(length = 1000)
    private String sourceUrl;

    /** What they are likely to buy: loose emeralds, bridal sets, gemstone beads, ... */
    @Column(length = 500)
    private String interest;

    @Column(columnDefinition = "TEXT")
    private String notes;

    /** Ready first message in the brand's voice; staff edit and send it themselves. */
    @Column(columnDefinition = "TEXT")
    private String suggestedMessage;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private Stage stage = Stage.NEW;

    /** 0-100, the scout's estimate of fit; staff can change it. */
    private Integer score;

    /** Staff e-mail of the owner of this lead. */
    private String assignedTo;

    private LocalDateTime lastContactedAt;
    private LocalDateTime nextFollowUpAt;

    /** Who created the row: a staff e-mail or the automation principal. */
    private String createdBy;
}
