package com.jewelry.backend.config;

import com.jewelry.backend.entity.JournalArticle;
import com.jewelry.backend.repository.JournalArticleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Journal seed: six published guides, put only into an empty table. */
class JournalSeederTest {

    private JournalArticleRepository articles;
    private JournalSeeder seeder;

    @BeforeEach
    void setUp() {
        articles = mock(JournalArticleRepository.class);
        when(articles.save(any(JournalArticle.class))).thenAnswer(inv -> inv.getArgument(0));

        seeder = new JournalSeeder();
        seeder.journalArticleRepository = articles;
    }

    @Test
    void anEmptyTableGetsTheSixGuidesAsPublishedRows() {
        when(articles.count()).thenReturn(0L);

        seeder.seed();

        ArgumentCaptor<JournalArticle> saved = ArgumentCaptor.forClass(JournalArticle.class);
        verify(articles, times(6)).save(saved.capture());
        List<JournalArticle> rows = saved.getAllValues();
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getPublished()).isTrue();
            assertThat(row.getSlug()).matches("[a-z0-9]+(-[a-z0-9]+)*");
            assertThat(row.getTitle()).isNotBlank();
            assertThat(row.getSummary()).isNotBlank();
            assertThat(row.getTopic()).isNotBlank();
            assertThat(row.getReadingMinutes()).isEqualTo(4);
            assertThat(row.getBody()).startsWith("## ");
            assertThat(row.getBody()).doesNotEndWith("\n");
        });
        // Saved last-first, so the newest-first list on the storefront keeps the original order.
        assertThat(rows.get(5).getSlug()).isEqualTo("carat-ratti-and-cents-gemstone-weight");
        assertThat(rows.get(4).getSlug()).isEqualTo("how-to-judge-an-emerald-panna");
        assertThat(rows.get(3).getSlug()).isEqualTo("ruby-and-sapphire-treatments");
        assertThat(rows.get(2).getSlug()).isEqualTo("how-to-choose-a-yellow-sapphire-pukhraj");
        assertThat(rows.get(1).getSlug()).isEqualTo("natural-synthetic-imitation-and-lab-reports");
        assertThat(rows.get(0).getSlug()).isEqualTo("caring-for-gemstone-jewellery");
    }

    @Test
    void aTableThatAlreadyHasAGuideIsLeftAlone() {
        when(articles.count()).thenReturn(1L);

        seeder.seed();

        verify(articles, never()).save(any(JournalArticle.class));
    }

    @Test
    void everySeedIsPlainTextInTheHeadingAndParagraphFormat() {
        Set<String> slugs = new HashSet<>();
        for (JournalSeeder.Seed seed : JournalSeeder.SEEDS) {
            assertThat(slugs.add(seed.slug())).isTrue();
            String body = seed.body().strip();
            long headings = body.lines().filter(line -> line.startsWith("## ")).count();
            assertThat(headings).isGreaterThanOrEqualTo(5);
            // No mark-up: the storefront shows the text exactly as typed.
            assertThat(body).doesNotContain("<");
            assertThat(body).doesNotContain(">");
            // A paragraph is one line; nothing is indented.
            List<String> lines = body.lines().toList();
            assertThat(lines).allSatisfy(line -> assertThat(line).isEqualTo(line.strip()));
            // Each guide ran to several hundred words in the storefront's code.
            assertThat(body.split("\\s+").length).isGreaterThan(600);
        }
        assertThat(slugs).hasSize(6);
    }

    @Test
    void aFailureDoesNotStopStartUpAndLeavesNothingHalfSeeded() {
        when(articles.count()).thenReturn(0L);
        when(articles.save(any(JournalArticle.class)))
                .thenAnswer(inv -> inv.getArgument(0))
                .thenThrow(new IllegalStateException("database went away"));

        seeder.seed();

        verify(articles, times(2)).save(any(JournalArticle.class));
        verify(articles).deleteAll(ArgumentMatchers.<JournalArticle>anyList());
    }
}
