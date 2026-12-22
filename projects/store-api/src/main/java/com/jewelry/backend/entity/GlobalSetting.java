package com.jewelry.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Entity
@Table(name = "global_settings")
@Data
@EqualsAndHashCode(callSuper = true)
public class GlobalSetting extends BaseEntity {
    private String settingKey;

    /** Free text: a published policy runs to several paragraphs. Widened on older databases by SchemaPatches. */
    @Column(columnDefinition = "TEXT")
    private String settingValue;
}
