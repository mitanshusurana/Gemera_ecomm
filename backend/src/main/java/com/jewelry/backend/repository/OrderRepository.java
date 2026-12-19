package com.jewelry.backend.repository;

import com.jewelry.backend.entity.Order;
import com.jewelry.backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    List<Order> findByUser(User user);
    Page<Order> findByUser(User user, Pageable pageable);
    Page<Order> findByUserAndStatus(User user, String status, Pageable pageable);
    Page<Order> findByStatus(String status, Pageable pageable);
    Optional<Order> findByOrderNumber(String orderNumber);
    Optional<Order> findByRazorpayOrderId(String razorpayOrderId);
    Optional<Order> findByIdempotencyKey(String idempotencyKey);
    List<Order> findByRfqIdOrderByCreatedAtDesc(UUID rfqId);

    @Query("SELECT COALESCE(SUM(o.total), 0) FROM Order o WHERE o.status IN :statuses")
    BigDecimal sumTotalByStatusIn(@Param("statuses") List<String> statuses);

    // Admin order list: one count per status for the filter chips.
    @Query("SELECT o.status, COUNT(o) FROM Order o GROUP BY o.status")
    List<Object[]> countGroupedByStatus();

    @Query("SELECT COALESCE(SUM(o.total), 0) FROM Order o WHERE o.user = :user AND o.status IN :statuses")
    BigDecimal sumTotalByUserAndStatusIn(@Param("user") User user, @Param("statuses") List<String> statuses);

    /** [userId, spend] for each of the users that has an order in one of the statuses. */
    @Query("SELECT o.user.id, COALESCE(SUM(o.total), 0) FROM Order o WHERE o.user.id IN :userIds AND o.status IN :statuses GROUP BY o.user.id")
    List<Object[]> sumTotalByUserIdsAndStatusIn(@Param("userIds") java.util.Collection<UUID> userIds, @Param("statuses") List<String> statuses);

    @Query("SELECT CASE WHEN COUNT(o) > 0 THEN true ELSE false END FROM Order o JOIN o.items i WHERE o.user.id = :userId AND o.status = :status AND i.product.id = :productId")
    boolean existsByUserIdAndStatusAndItemsProductId(@Param("userId") UUID userId, @Param("status") String status, @Param("productId") UUID productId);
}
