package com.jewelry.backend.service;

import com.jewelry.backend.dto.JournalDtos.AdminJournalArticleDTO;
import com.jewelry.backend.dto.JournalDtos.JournalArticleDTO;
import com.jewelry.backend.dto.JournalDtos.JournalSummaryDTO;
import com.jewelry.backend.entity.JournalArticle;
import com.jewelry.backend.repository.JournalArticleRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The Journal's buying guides: what the storefront reads (published guides
 * only) and the admin's create, update and delete. The body format is
 * described on {@link JournalArticle}.
 */
@Service
public class JournalService {

    /** Lower-case letters and digits in groups joined by single hyphens. */
    static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    static final int MAX_SLUG_LENGTH = 120;
    static final int MAX_TITLE_LENGTH = 200;
    static final int MAX_SUMMARY_LENGTH = 500;
    static final int MAX_TOPIC_LENGTH = 60;
    static final int MAX_READING_MINUTES = 120;
    /** Reading speed used when staff leave the reading time empty. */
    static final int WORDS_PER_MINUTE = 200;

    @Autowired
    JournalArticleRepository journalArticleRepository;

    // ------------------------------------------------------------------
    // Storefront (no login)
    // ------------------------------------------------------------------

    /** Published guides, newest first, without their bodies. */
    @Transactional(readOnly = true)
    public List<JournalSummaryDTO> listPublished() {
        return journalArticleRepository.findByPublishedTrueOrderByCreatedAtDesc().stream()
                .map(JournalService::toSummary)
                .toList();
    }

    /** One published guide by slug. A draft answers "not found", the same as a slug that does not exist. */
    @Transactional(readOnly = true)
    public JournalArticleDTO getPublished(String slug) {
        String key = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        if (!SLUG.matcher(key).matches()) {
            throw new EntityNotFoundException("Guide not found");
        }
        JournalArticle article = journalArticleRepository.findBySlug(key)
                .orElseThrow(() -> new EntityNotFoundException("Guide not found"));
        if (!Boolean.TRUE.equals(article.getPublished())) {
            throw new EntityNotFoundException("Guide not found");
        }
        JournalArticleDTO dto = new JournalArticleDTO();
        dto.setSlug(article.getSlug());
        dto.setTitle(article.getTitle());
        dto.setSummary(article.getSummary());
        dto.setTopic(article.getTopic());
        dto.setReadingMinutes(article.getReadingMinutes());
        dto.setBody(article.getBody());
        return dto;
    }

    // ------------------------------------------------------------------
    // Admin
    // ------------------------------------------------------------------

    /** Every guide, drafts included, newest first. */
    @Transactional(readOnly = true)
    public List<AdminJournalArticleDTO> listAll() {
        return journalArticleRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(JournalService::toAdminDTO)
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminJournalArticleDTO create(AdminJournalArticleDTO request) {
        String slug = normalizeSlug(request.getSlug());
        if (journalArticleRepository.existsBySlug(slug)) {
            throw new IllegalArgumentException("A guide with the slug " + slug + " already exists.");
        }
        JournalArticle article = new JournalArticle();
        article.setSlug(slug);
        article.setPublished(Boolean.TRUE.equals(request.getPublished()));
        apply(article, request);
        return toAdminDTO(journalArticleRepository.save(article));
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminJournalArticleDTO update(UUID id, AdminJournalArticleDTO request) {
        JournalArticle article = journalArticleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Guide not found"));
        String slug = normalizeSlug(request.getSlug());
        if (!slug.equals(article.getSlug()) && journalArticleRepository.existsBySlug(slug)) {
            throw new IllegalArgumentException("A guide with the slug " + slug + " already exists.");
        }
        article.setSlug(slug);
        if (request.getPublished() != null) {
            article.setPublished(request.getPublished());
        }
        apply(article, request);
        return toAdminDTO(journalArticleRepository.save(article));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(UUID id) {
        JournalArticle article = journalArticleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Guide not found"));
        journalArticleRepository.delete(article);
    }

    // ------------------------------------------------------------------
    // Validation
    // ------------------------------------------------------------------

    /** Copies the editable text fields after checking them. Slug and published are handled by the caller. */
    private static void apply(JournalArticle article, AdminJournalArticleDTO request) {
        String title = request.getTitle() == null ? "" : request.getTitle().trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("A title is required.");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("The title cannot be longer than " + MAX_TITLE_LENGTH + " characters.");
        }
        String body = normalizeBody(request.getBody());
        String summary = request.getSummary() == null ? "" : request.getSummary().trim();
        if (summary.length() > MAX_SUMMARY_LENGTH) {
            throw new IllegalArgumentException("The summary cannot be longer than " + MAX_SUMMARY_LENGTH + " characters.");
        }
        String topic = request.getTopic() == null ? "" : request.getTopic().trim();
        if (topic.length() > MAX_TOPIC_LENGTH) {
            throw new IllegalArgumentException("The topic cannot be longer than " + MAX_TOPIC_LENGTH + " characters.");
        }
        Integer minutes = request.getReadingMinutes();
        if (minutes == null) {
            minutes = estimateReadingMinutes(body);
        } else if (minutes < 1 || minutes > MAX_READING_MINUTES) {
            throw new IllegalArgumentException("The reading time must be between 1 and " + MAX_READING_MINUTES
                    + " minutes, or left empty to have it estimated.");
        }

        article.setTitle(title);
        article.setSummary(summary);
        article.setTopic(topic);
        article.setReadingMinutes(minutes);
        article.setBody(body);
    }

    /** Trims and lower-cases the slug, then insists on letters, digits and single hyphens. */
    static String normalizeSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("A slug is required.");
        }
        String slug = raw.trim().toLowerCase(Locale.ROOT);
        if (slug.length() > MAX_SLUG_LENGTH) {
            throw new IllegalArgumentException("The slug cannot be longer than " + MAX_SLUG_LENGTH + " characters.");
        }
        if (!SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException("The slug may contain only lower-case letters, digits and single hyphens"
                    + " between words, for example how-to-judge-an-emerald.");
        }
        return slug;
    }

    /** Unix line endings, no leading or trailing blank lines; an empty body is refused. */
    static String normalizeBody(String raw) {
        String body = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (body.isEmpty()) {
            throw new IllegalArgumentException("The guide needs a body.");
        }
        return body;
    }

    /** Whole minutes at {@link #WORDS_PER_MINUTE}, rounded up, at least one. Heading markers are not words. */
    static int estimateReadingMinutes(String body) {
        int words = 0;
        for (String token : body.trim().split("\\s+")) {
            if (!token.isEmpty() && !token.equals("##")) {
                words++;
            }
        }
        int minutes = (words + WORDS_PER_MINUTE - 1) / WORDS_PER_MINUTE;
        return Math.max(1, Math.min(minutes, MAX_READING_MINUTES));
    }

    // ------------------------------------------------------------------
    // Mapping
    // ------------------------------------------------------------------

    private static JournalSummaryDTO toSummary(JournalArticle article) {
        JournalSummaryDTO dto = new JournalSummaryDTO();
        dto.setSlug(article.getSlug());
        dto.setTitle(article.getTitle());
        dto.setSummary(article.getSummary());
        dto.setTopic(article.getTopic());
        dto.setReadingMinutes(article.getReadingMinutes());
        return dto;
    }

    private static AdminJournalArticleDTO toAdminDTO(JournalArticle article) {
        AdminJournalArticleDTO dto = new AdminJournalArticleDTO();
        dto.setId(article.getId());
        dto.setSlug(article.getSlug());
        dto.setTitle(article.getTitle());
        dto.setSummary(article.getSummary());
        dto.setTopic(article.getTopic());
        dto.setReadingMinutes(article.getReadingMinutes());
        dto.setBody(article.getBody());
        dto.setPublished(Boolean.TRUE.equals(article.getPublished()));
        dto.setCreatedAt(article.getCreatedAt());
        dto.setUpdatedAt(article.getUpdatedAt());
        return dto;
    }
}
