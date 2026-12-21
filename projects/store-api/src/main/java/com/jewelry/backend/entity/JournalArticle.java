package com.jewelry.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * One buying guide of the storefront Journal (/journal and /journal/{slug}),
 * written by staff in the Admin.
 *
 * Body format: plain text, typed without any tooling.
 * <ul>
 *   <li>A line that starts with {@code "## "} is a section heading.</li>
 *   <li>A blank line ends a paragraph; lines that follow each other without a
 *       blank line between them are one paragraph.</li>
 *   <li>Nothing else is interpreted. HTML and Markdown are not rendered: the
 *       storefront shows the text exactly as typed (text interpolation only).</li>
 * </ul>
 *
 * Content rules (see AGENTS.md): general, conservative gemmology only. No
 * promise that a stone is certified, and astrological use described as
 * tradition, never as a result.
 */
@Entity
@Table(name = "journal_articles")
@Data
@EqualsAndHashCode(callSuper = true)
public class JournalArticle extends BaseEntity {

    /** URL segment: lower-case letters, digits and single hyphens. Unique. */
    @Column(unique = true, nullable = false)
    private String slug;

    private String title;

    /** One or two sentences; shown on the list and used as the meta description. */
    @Column(columnDefinition = "TEXT")
    private String summary;

    /** Short label shown above the title, such as "Emerald" or "Care". */
    private String topic;

    private Integer readingMinutes;

    /** The guide itself, in the plain-text format described on the class. */
    @Column(columnDefinition = "TEXT")
    private String body;

    /** Only published guides are served to the storefront and listed in the sitemap. */
    private Boolean published = false;
}
