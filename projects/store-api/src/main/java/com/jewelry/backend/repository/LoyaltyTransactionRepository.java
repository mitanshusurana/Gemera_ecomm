package com.jewelry.backend.repository;

import com.jewelry.backend.entity.LoyaltyTransaction;
import com.jewelry.backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface LoyaltyTransactionRepository extends JpaRepository<LoyaltyTransaction, UUID> {

    Page<LoyaltyTransaction> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    List<LoyaltyTransaction> findByUserOrderByCreatedAtAsc(User user);

    List<LoyaltyTransaction> findByOrderId(UUID orderId);

    boolean existsByOrderIdAndType(UUID orderId, String type);

    /** Sum of every positive movement: what the tiers are based on. */
    @Query("SELECT COALESCE(SUM(t.points), 0) FROM LoyaltyTransaction t WHERE t.user = :user AND t.points > 0")
    long lifetimeEarned(@Param("user") User user);

    /** [userId, lifetime earned] for each of the users that has earned points. */
    @Query("SELECT t.user.id, COALESCE(SUM(t.points), 0) FROM LoyaltyTransaction t WHERE t.user.id IN :userIds AND t.points > 0 GROUP BY t.user.id")
    java.util.List<Object[]> lifetimeEarnedByUserIds(@Param("userIds") java.util.Collection<java.util.UUID> userIds);

    /** Users holding at least one earn lot whose expiry has passed and has not been processed. */
    @Query("SELECT DISTINCT t.user.id FROM LoyaltyTransaction t WHERE t.expiresAt IS NOT NULL AND t.expiresAt <= :now AND t.expiryProcessed = false")
    List<UUID> userIdsWithDueLots(@Param("now") LocalDateTime now);
}
