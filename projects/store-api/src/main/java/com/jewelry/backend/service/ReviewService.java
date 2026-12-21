package com.jewelry.backend.service;

import com.jewelry.backend.dto.AdminReviewDTO;
import com.jewelry.backend.dto.ReviewDTO;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.entity.EmailNotification;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.entity.Review;
import com.jewelry.backend.entity.User;
import com.jewelry.backend.repository.AuditLogRepository;
import com.jewelry.backend.repository.OrderRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.ReviewRepository;
import com.jewelry.backend.repository.UserRepository;
import com.jewelry.backend.security.AccessService;
import com.jewelry.backend.util.EmailText;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Product reviews. A customer's review starts PENDING and is shown on the
 * storefront only once staff approve it; a review without a status (written
 * before moderation existed) counts as approved. Staff approve, reject or
 * delete from the back office, and each of those lands in the audit log.
 */
@Service
public class ReviewService {

    /** Longest moderation note the column takes. */
    static final int MAX_NOTE_LENGTH = 255;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    AccessService access;

    @Autowired
    EmailService emailService;

    @Value("${app.frontend-url:http://localhost:4200}")
    String frontendUrl;

    public Review createReview(String email, ReviewDTO reviewDTO) {
        // 1. Verify user exists
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // 2. Verify product exists
        Product product = productRepository.findById(reviewDTO.getProductId())
                .orElseThrow(() -> new RuntimeException("Product not found"));

        // 3. Verify user has a delivered order for this product
        boolean hasPurchased = orderRepository.existsByUserIdAndStatusAndItemsProductId(
                user.getId(), "DELIVERED", product.getId());

        if (!hasPurchased) {
            throw new RuntimeException("Only customers with a delivered order for this product can write a review.");
        }

        // 4. Prevent multiple reviews for the same product by the same user
        if (reviewRepository.existsByUserIdAndProductId(user.getId(), product.getId())) {
            // A review that staff rejected may be written again: the new one
            // replaces it and waits for approval like any other.
            java.util.List<Review> earlier = reviewRepository.findByUserIdAndProductId(user.getId(), product.getId());
            boolean allRejected = !earlier.isEmpty()
                    && earlier.stream().allMatch(r -> Review.STATUS_REJECTED.equals(r.getStatus()));
            if (!allRejected) {
                throw new RuntimeException("You have already reviewed this product.");
            }
            reviewRepository.deleteAll(earlier);
        }

        Review review = new Review();
        review.setRating(reviewDTO.getRating());
        review.setComment(reviewDTO.getComment());
        review.setUser(user);
        review.setProduct(product);
        // 5. Hidden from the storefront until staff approve it
        review.setStatus(Review.STATUS_PENDING);

        return reviewRepository.save(review);
    }

    /** Storefront list: approved reviews only. */
    public Page<Review> getReviewsForProduct(UUID productId, Pageable pageable) {
        return reviewRepository.findPublicByProductId(productId, pageable);
    }

    /** The status with the rule for old rows applied: null means APPROVED. */
    public static String effectiveStatus(Review review) {
        String status = review.getStatus();
        return status == null ? Review.STATUS_APPROVED : status;
    }

    /** True when customers may see the review. */
    public static boolean isPublic(Review review) {
        return Review.STATUS_APPROVED.equals(effectiveStatus(review));
    }

    // ---- back office (moderation) ------------------------------------------

    /**
     * Reviews newest first. {@code status} is PENDING, APPROVED or REJECTED;
     * null, blank or ALL returns every review.
     */
    @Transactional(readOnly = true)
    public Page<AdminReviewDTO> listForModeration(String status, int page, int size) {
        String wanted = normalizeStatusFilter(status);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<Review> rows;
        if (wanted == null) {
            rows = reviewRepository.findAllByOrderByCreatedAtDesc(pageable);
        } else if (Review.STATUS_APPROVED.equals(wanted)) {
            rows = reviewRepository.findApprovedOrderByCreatedAtDesc(pageable);
        } else {
            rows = reviewRepository.findByStatusOrderByCreatedAtDesc(wanted, pageable);
        }
        return rows.map(ReviewService::toAdminDTO);
    }

    @Transactional
    public AdminReviewDTO approve(UUID id) {
        Review review = find(id);
        boolean changed = !Review.STATUS_APPROVED.equals(review.getStatus());
        review.setStatus(Review.STATUS_APPROVED);
        review.setModeratedAt(LocalDateTime.now());
        review.setModerationNote(null);
        Review saved = reviewRepository.save(review);
        audit("REVIEW_APPROVE", "Approved " + describe(saved) + ".");
        if (changed) {
            tellCustomer(saved, true);
        }
        return toAdminDTO(saved);
    }

    @Transactional
    public AdminReviewDTO reject(UUID id, String note) {
        String cleanNote = note == null || note.isBlank() ? null : note.trim();
        if (cleanNote != null && cleanNote.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("The note can be at most " + MAX_NOTE_LENGTH + " characters.");
        }
        Review review = find(id);
        boolean changed = !Review.STATUS_REJECTED.equals(review.getStatus());
        review.setStatus(Review.STATUS_REJECTED);
        review.setModeratedAt(LocalDateTime.now());
        review.setModerationNote(cleanNote);
        Review saved = reviewRepository.save(review);
        // The note stays on the review; the audit line only says that one was left.
        audit("REVIEW_REJECT", "Rejected " + describe(saved) + (cleanNote == null ? "." : " with a note."));
        if (changed) {
            tellCustomer(saved, false);
        }
        return toAdminDTO(saved);
    }

    @Transactional
    public void delete(UUID id) {
        Review review = find(id);
        String what = describe(review);
        reviewRepository.delete(review);
        audit("REVIEW_DELETE", "Deleted " + what + ".");
    }

    /**
     * E-mails the customer the outcome of moderation, once per decision. The
     * staff note is for staff and is never sent. Honours the customer's
     * e-mail preference, and a failure to send never fails the decision.
     */
    private void tellCustomer(Review review, boolean approved) {
        try {
            User user = review.getUser();
            if (emailService == null || user == null || user.getEmail() == null || user.getEmail().isBlank()
                    || Boolean.FALSE.equals(user.getNotifyEmail())) {
                return;
            }
            EmailNotification notification = new EmailNotification();
            notification.setType("REVIEW_DECISION");
            notification.setEmail(user.getEmail().trim());
            notification.setSubject(approved ? "Your review is now on Caratloop" : "About your review on Caratloop");
            notification.setHtmlContent(decisionHtml(review, approved, frontendUrl));
            emailService.sendEmail(notification);
        } catch (Exception e) {
            java.util.logging.Logger.getLogger(ReviewService.class.getName()).log(java.util.logging.Level.WARNING,
                    "Review " + review.getId() + ": the customer could not be told of the decision", e);
        }
    }

    /** The e-mail body for an approved or rejected review. Every value from the database is escaped. */
    static String decisionHtml(Review review, boolean approved, String frontendUrl) {
        User user = review.getUser();
        Product product = review.getProduct();
        String first = user == null || user.getFirstName() == null ? "" : user.getFirstName().trim();
        String greeting = first.isEmpty() ? "Hello," : "Hello " + EmailText.escape(first) + ",";
        String piece = product == null || product.getName() == null || product.getName().isBlank()
                ? "your purchase" : EmailText.escape(product.getName().trim());
        String link = product == null || product.getId() == null ? null
                : EmailText.trimSlash(frontendUrl == null ? "" : frontendUrl) + "/products/" + product.getId();
        StringBuilder html = new StringBuilder();
        html.append("<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:15px;color:#1d1d1f;line-height:1.5;\">");
        html.append("<p>").append(greeting).append("</p>");
        if (approved) {
            html.append("<p>Thank you for reviewing ").append(piece)
                .append(". Your review is now shown on its page.</p>");
        } else {
            html.append("<p>Thank you for taking the time to review ").append(piece)
                .append(". We were not able to publish it as written. Reviews are shown when they are about the piece")
                .append(" itself and carry no personal details or offensive language.</p>")
                .append("<p>You are welcome to write a new review from the product page.</p>");
        }
        if (link != null) {
            html.append("<p><a href=\"").append(EmailText.escape(link)).append("\" style=\"color:#1d1d1f;\">")
                .append(approved ? "See your review" : "Go to the product page").append("</a></p>");
        }
        html.append("<p>Caratloop</p></div>");
        return html.toString();
    }

    public static AdminReviewDTO toAdminDTO(Review review) {
        AdminReviewDTO dto = new AdminReviewDTO();
        dto.setId(review.getId());
        dto.setRating(review.getRating());
        dto.setComment(review.getComment());
        dto.setStatus(effectiveStatus(review));
        dto.setCreatedAt(review.getCreatedAt());
        dto.setModeratedAt(review.getModeratedAt());
        dto.setModerationNote(review.getModerationNote());
        Product product = review.getProduct();
        if (product != null) {
            dto.setProductId(product.getId());
            dto.setProductName(product.getName());
            dto.setProductSku(product.getSku());
        }
        dto.setReviewerName(reviewerName(review.getUser()));
        return dto;
    }

    // ---- helpers -----------------------------------------------------------

    private Review find(UUID id) {
        return reviewRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Review not found: " + id));
    }

    private static String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String s = status.trim().toUpperCase();
        if ("ALL".equals(s)) {
            return null;
        }
        if (Review.STATUS_PENDING.equals(s) || Review.STATUS_APPROVED.equals(s) || Review.STATUS_REJECTED.equals(s)) {
            return s;
        }
        throw new IllegalArgumentException("Status must be PENDING, APPROVED, REJECTED or ALL.");
    }

    /** First and last name only; staff moderating reviews do not need contact details. */
    private static String reviewerName(User user) {
        if (user == null) {
            return "Customer";
        }
        String first = user.getFirstName() == null ? "" : user.getFirstName().trim();
        String last = user.getLastName() == null ? "" : user.getLastName().trim();
        String name = (first + " " + last).trim();
        return name.isEmpty() ? "Customer" : name;
    }

    /** "review <id> (4 stars) on Emerald ring [SKU]" for the audit log; no customer details. */
    private static String describe(Review review) {
        StringBuilder sb = new StringBuilder("review ").append(review.getId());
        if (review.getRating() != null) {
            sb.append(" (").append(review.getRating()).append(review.getRating() == 1 ? " star)" : " stars)");
        }
        Product product = review.getProduct();
        if (product != null) {
            sb.append(" on ").append(product.getName());
            if (product.getSku() != null && !product.getSku().isBlank()) {
                sb.append(" [").append(product.getSku()).append("]");
            }
        }
        return sb.toString();
    }

    private void audit(String type, String details) {
        AuditLog log = new AuditLog();
        log.setEventType(type);
        // audit_logs.details is a varchar(255); a long product name must not fail the action.
        log.setDetails(details.length() > 250 ? details.substring(0, 247) + "..." : details);
        log.setUserEmail(access.currentEmailOr("system"));
        auditLogRepository.save(log);
    }
}
