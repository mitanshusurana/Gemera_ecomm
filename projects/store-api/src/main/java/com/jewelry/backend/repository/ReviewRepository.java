package com.jewelry.backend.repository;

import com.jewelry.backend.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface ReviewRepository extends JpaRepository<Review, UUID> {

    /**
     * The only product read for customers: approved reviews. A null status is
     * a row older than moderation and counts as approved.
     */
    @Query(value = "SELECT r FROM Review r WHERE r.product.id = :productId AND (r.status IS NULL OR r.status = 'APPROVED')",
            countQuery = "SELECT COUNT(r) FROM Review r WHERE r.product.id = :productId AND (r.status IS NULL OR r.status = 'APPROVED')")
    Page<Review> findPublicByProductId(@Param("productId") UUID productId, Pageable pageable);

    /** One review per customer and product, whatever its moderation status. */
    boolean existsByUserIdAndProductId(UUID userId, UUID productId);

    /** The customer's reviews of one product; used to let a rejected review be written again. */
    java.util.List<Review> findByUserIdAndProductId(UUID userId, UUID productId);

    // ---- back office (moderation) ----------------------------------------

    Page<Review> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Review> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    /** Approved for the back office: includes the null-status rows that pre-date moderation. */
    @Query(value = "SELECT r FROM Review r WHERE r.status IS NULL OR r.status = 'APPROVED' ORDER BY r.createdAt DESC",
            countQuery = "SELECT COUNT(r) FROM Review r WHERE r.status IS NULL OR r.status = 'APPROVED'")
    Page<Review> findApprovedOrderByCreatedAtDesc(Pageable pageable);
}
