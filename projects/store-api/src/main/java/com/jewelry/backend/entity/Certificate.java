package com.jewelry.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

@Entity
@Table(name = "certificates")
@Data
@EqualsAndHashCode(callSuper = true)
public class Certificate extends BaseEntity {
    @Column(unique = true)
    private String reportNumber;
    private String lab;
    private String dateIssued;
    private String productName;
    private Double carat;
    private String color;
    private String clarity;
    private String cut;
    private String shape;
    /** Picture shown on the verify page: the uploaded file when it is an image, otherwise empty. */
    private String imageUrl;
    /** The uploaded lab report (PDF or image), as the storage service returned it. */
    private String fileUrl;
    /**
     * Product this report belongs to, when staff linked one. A plain id, not a
     * relation: deleting the product must not fail on a certificate, and a
     * link whose product is gone is simply ignored.
     */
    private UUID productId;
}
