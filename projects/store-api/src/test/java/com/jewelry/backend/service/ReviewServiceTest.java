package com.jewelry.backend.service;

import com.jewelry.backend.dto.AdminReviewDTO;
import com.jewelry.backend.dto.ReviewDTO;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.entity.Review;
import com.jewelry.backend.entity.User;
import com.jewelry.backend.repository.AuditLogRepository;
import com.jewelry.backend.repository.OrderRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.ReviewRepository;
import com.jewelry.backend.repository.UserRepository;
import com.jewelry.backend.security.AccessService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Review moderation: new reviews wait for approval and only approved ones are public. */
class ReviewServiceTest {

    private static final String BUYER = "buyer@test.local";
    /** Not a real number: a marker the admin DTO must never carry. */
    private static final String BUYER_PHONE = "phone-marker";

    private ReviewService service;
    private ReviewRepository reviews;
    private OrderRepository orders;
    private ProductRepository products;
    private UserRepository users;
    private AuditLogRepository auditLogs;

    private User buyer;
    private Product product;

    @BeforeEach
    void setUp() {
        reviews = mock(ReviewRepository.class);
        when(reviews.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0));
        orders = mock(OrderRepository.class);
        products = mock(ProductRepository.class);
        users = mock(UserRepository.class);
        auditLogs = mock(AuditLogRepository.class);
        AccessService access = mock(AccessService.class);
        when(access.currentEmailOr(anyString())).thenReturn("staff@test.local");

        service = new ReviewService();
        service.reviewRepository = reviews;
        service.orderRepository = orders;
        service.productRepository = products;
        service.userRepository = users;
        service.auditLogRepository = auditLogs;
        service.access = access;

        buyer = new User();
        buyer.setId(UUID.randomUUID());
        buyer.setEmail(BUYER);
        buyer.setFirstName("Asha");
        buyer.setLastName("Mehta");
        buyer.setPhone(BUYER_PHONE);
        product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Emerald ring");
        product.setSku("RNG-EMR-001");
        when(users.findByEmail(BUYER)).thenReturn(Optional.of(buyer));
        when(products.findById(product.getId())).thenReturn(Optional.of(product));
    }

    private ReviewDTO request() {
        ReviewDTO dto = new ReviewDTO();
        dto.setProductId(product.getId());
        dto.setRating(5);
        dto.setComment("Beautiful stone.");
        return dto;
    }

    private Review stored(String status) {
        Review review = new Review();
        review.setId(UUID.randomUUID());
        review.setRating(4);
        review.setComment("Good.");
        review.setUser(buyer);
        review.setProduct(product);
        review.setStatus(status);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        return review;
    }

    @Test
    void newReviewStartsPendingAndIsNotPublic() {
        when(orders.existsByUserIdAndStatusAndItemsProductId(buyer.getId(), "DELIVERED", product.getId())).thenReturn(true);
        when(reviews.existsByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(false);

        Review saved = service.createReview(BUYER, request());

        assertThat(saved.getStatus()).isEqualTo(Review.STATUS_PENDING);
        assertThat(saved.getModeratedAt()).isNull();
        assertThat(ReviewService.isPublic(saved)).isFalse();
        verify(reviews).save(saved);
    }

    @Test
    void onlyABuyerWithADeliveredOrderMayReviewAndOnlyOnce() {
        when(orders.existsByUserIdAndStatusAndItemsProductId(buyer.getId(), "DELIVERED", product.getId())).thenReturn(false);
        assertThatThrownBy(() -> service.createReview(BUYER, request()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("delivered order");

        when(orders.existsByUserIdAndStatusAndItemsProductId(buyer.getId(), "DELIVERED", product.getId())).thenReturn(true);
        when(reviews.existsByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.createReview(BUYER, request()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("already reviewed");

        verify(reviews, never()).save(any(Review.class));
    }

    @Test
    void aRejectedReviewCanBeWrittenAgainAndReplacesTheOldOne() {
        when(orders.existsByUserIdAndStatusAndItemsProductId(buyer.getId(), "DELIVERED", product.getId())).thenReturn(true);
        when(reviews.existsByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(true);
        Review rejected = new Review();
        rejected.setStatus(Review.STATUS_REJECTED);
        when(reviews.findByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(List.of(rejected));

        Review saved = service.createReview(BUYER, request());

        assertThat(saved.getStatus()).isEqualTo(Review.STATUS_PENDING);
        verify(reviews).deleteAll(List.of(rejected));
        verify(reviews).save(saved);
    }

    @Test
    void anApprovedOrPendingReviewCannotBeWrittenAgain() {
        when(orders.existsByUserIdAndStatusAndItemsProductId(buyer.getId(), "DELIVERED", product.getId())).thenReturn(true);
        when(reviews.existsByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(true);
        Review pending = new Review();
        pending.setStatus(Review.STATUS_PENDING);
        when(reviews.findByUserIdAndProductId(buyer.getId(), product.getId())).thenReturn(List.of(pending));

        assertThatThrownBy(() -> service.createReview(BUYER, request()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("already reviewed");
    }

    @Test
    void pendingAndRejectedAreNotPublicButRowsWithoutAStatusAre() {
        assertThat(ReviewService.isPublic(stored(null))).isTrue();
        assertThat(ReviewService.isPublic(stored(Review.STATUS_APPROVED))).isTrue();
        assertThat(ReviewService.isPublic(stored(Review.STATUS_PENDING))).isFalse();
        assertThat(ReviewService.isPublic(stored(Review.STATUS_REJECTED))).isFalse();
        assertThat(ReviewService.effectiveStatus(stored(null))).isEqualTo(Review.STATUS_APPROVED);
    }

    @Test
    void publicListReadsThroughTheApprovedOnlyQuery() {
        // The filter itself is the JPQL on ReviewRepository.findPublicByProductId
        // (status null or APPROVED); the service must use that query and no other.
        Pageable pageable = PageRequest.of(0, 5);
        Review legacy = stored(null);
        Review approved = stored(Review.STATUS_APPROVED);
        Page<Review> page = new PageImpl<>(List.of(legacy, approved), pageable, 2);
        when(reviews.findPublicByProductId(product.getId(), pageable)).thenReturn(page);

        Page<Review> result = service.getReviewsForProduct(product.getId(), pageable);

        assertThat(result.getContent()).containsExactly(legacy, approved);
        assertThat(result.getContent()).allMatch(ReviewService::isPublic);
        verify(reviews).findPublicByProductId(product.getId(), pageable);
        verify(reviews, never()).findAllByOrderByCreatedAtDesc(any());
        verify(reviews, never()).findByStatusOrderByCreatedAtDesc(anyString(), any());
    }

    @Test
    void approveSetsStatusAndTimestampAndClearsAnOldNote() {
        Review review = stored(Review.STATUS_REJECTED);
        review.setModerationNote("spam");

        AdminReviewDTO dto = service.approve(review.getId());

        assertThat(review.getStatus()).isEqualTo(Review.STATUS_APPROVED);
        assertThat(review.getModeratedAt()).isNotNull();
        assertThat(review.getModerationNote()).isNull();
        assertThat(ReviewService.isPublic(review)).isTrue();
        assertThat(dto.getStatus()).isEqualTo(Review.STATUS_APPROVED);
        verify(auditLogs).save(any(AuditLog.class));
    }

    @Test
    void rejectSetsStatusTimestampAndTheOptionalNote() {
        Review review = stored(Review.STATUS_PENDING);

        AdminReviewDTO dto = service.reject(review.getId(), "  Off-topic  ");

        assertThat(review.getStatus()).isEqualTo(Review.STATUS_REJECTED);
        assertThat(review.getModeratedAt()).isNotNull();
        assertThat(review.getModerationNote()).isEqualTo("Off-topic");
        assertThat(ReviewService.isPublic(review)).isFalse();
        assertThat(dto.getStatus()).isEqualTo(Review.STATUS_REJECTED);
        assertThat(dto.getModerationNote()).isEqualTo("Off-topic");
        verify(auditLogs).save(any(AuditLog.class));

        Review other = stored(Review.STATUS_PENDING);
        service.reject(other.getId(), null);
        assertThat(other.getStatus()).isEqualTo(Review.STATUS_REJECTED);
        assertThat(other.getModerationNote()).isNull();
    }

    @Test
    void aNoteLongerThanTheColumnIsRefused() {
        Review review = stored(Review.STATUS_PENDING);
        String tooLong = "x".repeat(ReviewService.MAX_NOTE_LENGTH + 1);

        assertThatThrownBy(() -> service.reject(review.getId(), tooLong))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(review.getStatus()).isEqualTo(Review.STATUS_PENDING);
    }

    @Test
    void deleteRemovesTheReviewAndAnUnknownIdIsNotFound() {
        Review review = stored(Review.STATUS_PENDING);
        service.delete(review.getId());
        verify(reviews).delete(review);
        verify(auditLogs).save(any(AuditLog.class));

        UUID unknown = UUID.randomUUID();
        when(reviews.findById(unknown)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.approve(unknown)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void moderationListFiltersByStatusAndShowsTheReviewerNameOnly() {
        Review legacy = stored(null);
        Page<Review> approved = new PageImpl<>(List.of(legacy), PageRequest.of(0, 20), 1);
        when(reviews.findApprovedOrderByCreatedAtDesc(any())).thenReturn(approved);
        Page<Review> none = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
        when(reviews.findByStatusOrderByCreatedAtDesc(anyString(), any())).thenReturn(none);
        when(reviews.findAllByOrderByCreatedAtDesc(any())).thenReturn(approved);

        AdminReviewDTO row = service.listForModeration("approved", 0, 20).getContent().get(0);
        assertThat(row.getStatus()).isEqualTo(Review.STATUS_APPROVED);
        assertThat(row.getReviewerName()).isEqualTo("Asha Mehta");
        assertThat(row.getProductName()).isEqualTo("Emerald ring");
        assertThat(row.getProductSku()).isEqualTo("RNG-EMR-001");
        assertThat(row.getProductId()).isEqualTo(product.getId());
        // The DTO carries the name only: nothing in it repeats the e-mail or phone.
        assertThat(row.toString()).doesNotContain(BUYER).doesNotContain(BUYER_PHONE);

        assertThat(service.listForModeration("PENDING", 0, 20).getContent()).isEmpty();
        verify(reviews).findByStatusOrderByCreatedAtDesc(Review.STATUS_PENDING, PageRequest.of(0, 20));

        assertThat(service.listForModeration(null, 0, 20).getContent()).hasSize(1);
        assertThat(service.listForModeration("ALL", 0, 20).getContent()).hasSize(1);

        assertThatThrownBy(() -> service.listForModeration("HIDDEN", 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theDecisionEmailNamesThePieceEscapesItAndNeverCarriesTheStaffNote() {
        Review review = new Review();
        review.setId(UUID.randomUUID());
        User customer = new User();
        customer.setFirstName("Asha <b>");
        review.setUser(customer);
        Product piece = new Product();
        piece.setId(UUID.randomUUID());
        piece.setName("Ruby & Gold Ring");
        review.setProduct(piece);
        review.setModerationNote("spam link");

        String approved = ReviewService.decisionHtml(review, true, "https://shop.example.test/");
        assertThat(approved).contains("Ruby &amp; Gold Ring").contains("now shown on its page")
                .contains("https://shop.example.test/products/" + piece.getId())
                .doesNotContain("<b>").doesNotContain("spam link");

        String rejected = ReviewService.decisionHtml(review, false, "https://shop.example.test");
        assertThat(rejected).contains("not able to publish").contains("write a new review")
                .doesNotContain("spam link");
    }
}
