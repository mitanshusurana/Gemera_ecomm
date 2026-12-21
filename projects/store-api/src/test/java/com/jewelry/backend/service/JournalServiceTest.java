package com.jewelry.backend.service;

import com.jewelry.backend.dto.JournalDtos.AdminJournalArticleDTO;
import com.jewelry.backend.dto.JournalDtos.JournalArticleDTO;
import com.jewelry.backend.dto.JournalDtos.JournalSummaryDTO;
import com.jewelry.backend.entity.JournalArticle;
import com.jewelry.backend.repository.JournalArticleRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Journal guides: slug rules, required text, and drafts staying out of the storefront. */
class JournalServiceTest {

    private JournalService service;
    private JournalArticleRepository articles;

    @BeforeEach
    void setUp() {
        articles = mock(JournalArticleRepository.class);
        when(articles.save(any(JournalArticle.class))).thenAnswer(inv -> inv.getArgument(0));

        service = new JournalService();
        service.journalArticleRepository = articles;
    }

    private AdminJournalArticleDTO request(String slug) {
        AdminJournalArticleDTO dto = new AdminJournalArticleDTO();
        dto.setSlug(slug);
        dto.setTitle("How to judge a spinel");
        dto.setSummary("Colour first, then clarity.");
        dto.setTopic("Spinel");
        dto.setBody("## Colour\n\nColour comes first.\n\nLook at the stone in daylight.");
        return dto;
    }

    private JournalArticle stored(String slug, Boolean published) {
        JournalArticle article = new JournalArticle();
        article.setId(UUID.randomUUID());
        article.setSlug(slug);
        article.setTitle("Stored guide");
        article.setSummary("A stored guide.");
        article.setTopic("Care");
        article.setReadingMinutes(3);
        article.setBody("## Heading\n\nA paragraph.");
        article.setPublished(published);
        when(articles.findById(article.getId())).thenReturn(Optional.of(article));
        when(articles.findBySlug(slug)).thenReturn(Optional.of(article));
        return article;
    }

    @Test
    void aSlugIsTrimmedAndLowerCased() {
        assertThat(JournalService.normalizeSlug("  How-To-Judge-A-Spinel ")).isEqualTo("how-to-judge-a-spinel");
        assertThat(JournalService.normalizeSlug("guide-2")).isEqualTo("guide-2");
        assertThat(JournalService.normalizeSlug("emerald")).isEqualTo("emerald");
    }

    @Test
    void aSlugMustBeLettersDigitsAndSingleHyphens() {
        for (String bad : List.of("two words", "under_score", "-leading", "trailing-", "double--hyphen",
                "caf\u00e9", "a/b", "a.b", "guide?", "-")) {
            assertThatThrownBy(() -> JournalService.normalizeSlug(bad))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("lower-case letters, digits and single hyphens");
        }
        assertThatThrownBy(() -> JournalService.normalizeSlug(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("slug is required");
        assertThatThrownBy(() -> JournalService.normalizeSlug("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("slug is required");
        assertThatThrownBy(() -> JournalService.normalizeSlug("a".repeat(JournalService.MAX_SLUG_LENGTH + 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("longer than");
    }

    @Test
    void aBadSlugIsRefusedBeforeAnythingIsSaved() {
        assertThatThrownBy(() -> service.create(request("Not A Slug")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(articles, never()).save(any(JournalArticle.class));
    }

    @Test
    void aNewGuideIsADraftUnlessItIsPublished() {
        when(articles.existsBySlug("how-to-judge-a-spinel")).thenReturn(false);
        AdminJournalArticleDTO body = request(" How-To-Judge-A-Spinel ");
        body.setTitle("  How to judge a spinel  ");
        body.setBody("\r\n## Colour\r\n\r\nColour comes first.\r\n\r\n");

        AdminJournalArticleDTO draft = service.create(body);

        assertThat(draft.getSlug()).isEqualTo("how-to-judge-a-spinel");
        assertThat(draft.getTitle()).isEqualTo("How to judge a spinel");
        assertThat(draft.getBody()).isEqualTo("## Colour\n\nColour comes first.");
        assertThat(draft.getPublished()).isFalse();
        assertThat(draft.getReadingMinutes()).isEqualTo(1);

        body.setPublished(true);
        assertThat(service.create(body).getPublished()).isTrue();
    }

    @Test
    void aDuplicateSlugIsRefusedOnCreate() {
        when(articles.existsBySlug("caring-for-gemstone-jewellery")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("Caring-For-Gemstone-Jewellery")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");

        verify(articles, never()).save(any(JournalArticle.class));
    }

    @Test
    void aGuideCannotBeRenamedOntoAnotherGuidesSlugButKeepsItsOwn() {
        JournalArticle article = stored("my-guide", true);
        when(articles.existsBySlug("taken-slug")).thenReturn(true);
        when(articles.existsBySlug("my-guide")).thenReturn(true);

        assertThatThrownBy(() -> service.update(article.getId(), request("taken-slug")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
        verify(articles, never()).save(any(JournalArticle.class));

        // Saving under its own slug is not a duplicate.
        AdminJournalArticleDTO saved = service.update(article.getId(), request("my-guide"));
        assertThat(saved.getSlug()).isEqualTo("my-guide");
        assertThat(saved.getTitle()).isEqualTo("How to judge a spinel");
        // published was not sent, so it stays as it was
        assertThat(saved.getPublished()).isTrue();
    }

    @Test
    void titleAndBodyAreRequired() {
        when(articles.existsBySlug("how-to-judge-a-spinel")).thenReturn(false);

        AdminJournalArticleDTO noTitle = request("how-to-judge-a-spinel");
        noTitle.setTitle("   ");
        assertThatThrownBy(() -> service.create(noTitle))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("title is required");

        AdminJournalArticleDTO noBody = request("how-to-judge-a-spinel");
        noBody.setBody(" \n \r\n ");
        assertThatThrownBy(() -> service.create(noBody))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("needs a body");

        AdminJournalArticleDTO nullBody = request("how-to-judge-a-spinel");
        nullBody.setBody(null);
        assertThatThrownBy(() -> service.create(nullBody))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("needs a body");

        verify(articles, never()).save(any(JournalArticle.class));
    }

    @Test
    void readingTimeIsEstimatedWhenLeftEmptyAndCheckedWhenGiven() {
        assertThat(JournalService.estimateReadingMinutes("## Heading\n\none two three")).isEqualTo(1);
        assertThat(JournalService.estimateReadingMinutes("word ".repeat(JournalService.WORDS_PER_MINUTE))).isEqualTo(1);
        assertThat(JournalService.estimateReadingMinutes("word ".repeat(JournalService.WORDS_PER_MINUTE + 1))).isEqualTo(2);
        assertThat(JournalService.estimateReadingMinutes("word ".repeat(750))).isEqualTo(4);

        when(articles.existsBySlug("how-to-judge-a-spinel")).thenReturn(false);
        AdminJournalArticleDTO given = request("how-to-judge-a-spinel");
        given.setReadingMinutes(7);
        assertThat(service.create(given).getReadingMinutes()).isEqualTo(7);

        AdminJournalArticleDTO zero = request("how-to-judge-a-spinel");
        zero.setReadingMinutes(0);
        assertThatThrownBy(() -> service.create(zero))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("reading time");
    }

    @Test
    void anUnpublishedGuideIsNotReturnedPublicly() {
        JournalArticle draft = stored("draft-guide", false);

        assertThatThrownBy(() -> service.getPublished("draft-guide"))
                .isInstanceOf(EntityNotFoundException.class);

        // A row with no published flag at all is a draft too.
        draft.setPublished(null);
        assertThatThrownBy(() -> service.getPublished("draft-guide"))
                .isInstanceOf(EntityNotFoundException.class);

        draft.setPublished(true);
        JournalArticleDTO shown = service.getPublished(" Draft-Guide ");
        assertThat(shown.getSlug()).isEqualTo("draft-guide");
        assertThat(shown.getBody()).isEqualTo("## Heading\n\nA paragraph.");
    }

    @Test
    void anUnknownOrMalformedSlugAnswersNotFound() {
        when(articles.findBySlug("no-such-guide")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPublished("no-such-guide"))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> service.getPublished("not a slug"))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> service.getPublished(null))
                .isInstanceOf(EntityNotFoundException.class);

        verify(articles, never()).findBySlug("not a slug");
    }

    @Test
    void thePublicListReadsOnlyPublishedGuides() {
        JournalArticle live = stored("live-guide", true);
        when(articles.findByPublishedTrueOrderByCreatedAtDesc()).thenReturn(List.of(live));

        List<JournalSummaryDTO> listed = service.listPublished();

        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).getSlug()).isEqualTo("live-guide");
        assertThat(listed.get(0).getTitle()).isEqualTo("Stored guide");
        assertThat(listed.get(0).getReadingMinutes()).isEqualTo(3);
        verify(articles, never()).findAllByOrderByCreatedAtDesc();
        verify(articles, never()).findAll();
    }

    @Test
    void deletingRemovesTheRowAndAnUnknownIdAnswersNotFound() {
        JournalArticle article = stored("old-guide", true);

        service.delete(article.getId());
        verify(articles).delete(article);

        UUID unknown = UUID.randomUUID();
        when(articles.findById(unknown)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(unknown))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
