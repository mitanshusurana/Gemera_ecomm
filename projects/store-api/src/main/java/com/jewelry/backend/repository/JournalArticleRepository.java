package com.jewelry.backend.repository;

import com.jewelry.backend.entity.JournalArticle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface JournalArticleRepository extends JpaRepository<JournalArticle, UUID> {
    Optional<JournalArticle> findBySlug(String slug);
    boolean existsBySlug(String slug);
    List<JournalArticle> findAllByOrderByCreatedAtDesc();
    List<JournalArticle> findByPublishedTrueOrderByCreatedAtDesc();
}
