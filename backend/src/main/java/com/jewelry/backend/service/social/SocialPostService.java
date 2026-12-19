package com.jewelry.backend.service.social;

import com.jewelry.backend.dto.GrowthDtos.SocialPostRequest;
import com.jewelry.backend.dto.GrowthDtos.SocialPostResponse;
import com.jewelry.backend.dto.GrowthDtos.SocialStatus;
import com.jewelry.backend.entity.GlobalSetting;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.entity.SocialPost;
import com.jewelry.backend.repository.GlobalSettingRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.SocialPostRepository;
import com.jewelry.backend.security.AccessService;
import com.jewelry.backend.security.StaffPermissions;
import com.jewelry.backend.service.FeedImageService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The social queue. Staff and the automation key add posts; staff posts can be approved at
 * once, automation posts are approved only when the {@code socialAutoPublish} setting is
 * "true" (otherwise they wait as DRAFT for a person). Approved Instagram and Facebook posts
 * are published by {@link SocialPublishJob}.
 */
@Service
public class SocialPostService {

    public static final String AUTO_PUBLISH_SETTING = "socialAutoPublish";
    static final int CAPTION_MAX = 2200; // Instagram's limit
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Autowired
    SocialPostRepository socialPostRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    GlobalSettingRepository globalSettingRepository;

    @Autowired
    AccessService access;

    @Autowired
    MetaSocialPublisher publisher;

    /** Public origin of this API (env API_URL, with or without /api/v1), for JPEG copies of WebP photos. */
    @Value("${social.api-public-url:}")
    String apiPublicUrl;

    Clock clock = Clock.system(INDIA);

    @Transactional
    public SocialPostResponse create(SocialPostRequest req) {
        if (req == null || req.getChannel() == null) {
            throw new IllegalArgumentException("Channel is required.");
        }
        SocialPost p = new SocialPost();
        p.setChannel(req.getChannel());
        fill(p, req);
        p.setCreatedBy(access.currentEmailOr("system"));
        p.setStatus(Boolean.TRUE.equals(req.getApprove()) && mayApprove() ? SocialPost.Status.APPROVED : SocialPost.Status.DRAFT);
        return toResponse(socialPostRepository.save(p));
    }

    @Transactional
    public SocialPostResponse update(UUID id, SocialPostRequest req) {
        SocialPost p = find(id);
        if (p.getStatus() != SocialPost.Status.DRAFT && p.getStatus() != SocialPost.Status.APPROVED
                && p.getStatus() != SocialPost.Status.FAILED) {
            throw conflict("A " + p.getStatus() + " post cannot be edited.");
        }
        if (req.getChannel() != null) p.setChannel(req.getChannel());
        fill(p, req);
        if (p.getStatus() == SocialPost.Status.FAILED) p.setStatus(SocialPost.Status.DRAFT);
        return toResponse(socialPostRepository.save(p));
    }

    @Transactional
    public SocialPostResponse approve(UUID id) {
        if (!mayApprove()) {
            throw new org.springframework.security.access.AccessDeniedException("Automation may approve only when socialAutoPublish is on.");
        }
        SocialPost p = find(id);
        if (p.getStatus() != SocialPost.Status.DRAFT && p.getStatus() != SocialPost.Status.FAILED) {
            throw conflict("Only a draft or failed post can be approved.");
        }
        p.setStatus(SocialPost.Status.APPROVED);
        p.setLastError(null);
        return toResponse(socialPostRepository.save(p));
    }

    @Transactional
    public SocialPostResponse cancel(UUID id) {
        SocialPost p = find(id);
        if (p.getStatus() == SocialPost.Status.PUBLISHED || p.getStatus() == SocialPost.Status.PUBLISHING) {
            throw conflict("A " + p.getStatus() + " post cannot be cancelled; delete it on the network.");
        }
        p.setStatus(SocialPost.Status.CANCELLED);
        return toResponse(socialPostRepository.save(p));
    }

    /** Staff record that they posted a WhatsApp status (or posted by hand elsewhere). */
    @Transactional
    public SocialPostResponse markPublished(UUID id, String permalink) {
        SocialPost p = find(id);
        if (p.getStatus() == SocialPost.Status.CANCELLED || p.getStatus() == SocialPost.Status.PUBLISHED) {
            throw conflict("The post is already " + p.getStatus() + ".");
        }
        p.setStatus(SocialPost.Status.PUBLISHED);
        p.setPublishedAt(LocalDateTime.now(clock));
        if (permalink != null && !permalink.isBlank()) p.setPermalink(permalink.trim());
        return toResponse(socialPostRepository.save(p));
    }

    @Transactional(readOnly = true)
    public Page<SocialPostResponse> search(SocialPost.Status status, SocialPost.Channel channel, int page, int size) {
        int s = Math.max(1, Math.min(size, 200));
        return socialPostRepository.search(status == null, status == null ? SocialPost.Status.DRAFT : status,
                        channel == null, channel == null ? SocialPost.Channel.INSTAGRAM : channel,
                        PageRequest.of(Math.max(0, page), s, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public SocialPostResponse get(UUID id) {
        return toResponse(find(id));
    }

    @Transactional(readOnly = true)
    public SocialStatus status() {
        Map<SocialPost.Status, Long> counts = new EnumMap<>(SocialPost.Status.class);
        for (SocialPost.Status s : SocialPost.Status.values()) {
            counts.put(s, socialPostRepository.search(false, s, true, SocialPost.Channel.INSTAGRAM, PageRequest.of(0, 1)).getTotalElements());
        }
        return new SocialStatus(publisher.instagramConfigured(), publisher.facebookConfigured(), autoPublish(), counts);
    }

    @Transactional
    public void delete(UUID id) {
        SocialPost p = find(id);
        if (p.getStatus() == SocialPost.Status.PUBLISHING) {
            throw conflict("The post is being published.");
        }
        socialPostRepository.delete(p);
    }

    // ---- helpers ---------------------------------------------------------------------

    /** 409: the post is in a state that does not allow the action (IllegalStateException would answer 503). */
    static org.springframework.web.server.ResponseStatusException conflict(String message) {
        return new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, message);
    }

    boolean autoPublish() {
        return globalSettingRepository.findBySettingKey(AUTO_PUBLISH_SETTING)
                .map(GlobalSetting::getSettingValue)
                .map(v -> "true".equalsIgnoreCase(v.trim()))
                .orElse(false);
    }

    /** Staff may always approve; the automation key only when auto-publish is on. */
    boolean mayApprove() {
        return !StaffPermissions.ROLE_AUTOMATION.equals(access.currentRole()) || autoPublish();
    }

    private void fill(SocialPost p, SocialPostRequest req) {
        if (req.getProductId() != null) {
            Product product = productRepository.findById(req.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Product not found: " + req.getProductId()));
            p.setProductId(product.getId());
        }
        if (req.getImageUrl() != null) {
            String url = req.getImageUrl().trim();
            p.setImageUrl(url.isEmpty() ? null : url);
        }
        if (req.getCaption() != null) {
            p.setCaption(req.getCaption().trim());
        }
        if (req.getScheduledAt() != null) {
            p.setScheduledAt(req.getScheduledAt());
        }
        if (p.getCaption() == null || p.getCaption().isBlank()) {
            throw new IllegalArgumentException("Caption is required.");
        }
        if (p.getCaption().length() > CAPTION_MAX) {
            throw new IllegalArgumentException("Caption is longer than " + CAPTION_MAX + " characters.");
        }
        if (p.getImageUrl() != null && !p.getImageUrl().startsWith("https://")) {
            throw new IllegalArgumentException("Image URL must be https.");
        }
        if (p.getChannel() != SocialPost.Channel.WHATSAPP_STATUS && p.getImageUrl() == null && p.getProductId() == null) {
            throw new IllegalArgumentException("Instagram and Facebook posts need a product or an image URL.");
        }
    }

    /**
     * The photo the network should fetch: the post's own URL, else the product's first photo
     * (JPEG/PNG directly, WebP through the API's JPEG copy). Null when none can be resolved.
     */
    String resolveImageUrl(SocialPost p) {
        if (p.getImageUrl() != null) return p.getImageUrl();
        if (p.getProductId() == null) return null;
        Product product = productRepository.findById(p.getProductId()).orElse(null);
        if (product == null || product.getImages() == null || product.getImages().isEmpty()) return null;
        String first = product.getImages().get(0);
        if (first == null || !first.startsWith("https://")) return null;
        if (FeedImageService.isJpegOrPng(first)) return first;
        String base = apiBase();
        return base == null ? null : base + "/api/v1/feeds/image/" + product.getId() + "/0.jpg";
    }

    String apiBase() {
        if (apiPublicUrl == null || apiPublicUrl.isBlank()) return null;
        String b = apiPublicUrl.trim().replaceAll("/+$", "");
        if (b.endsWith("/api/v1")) b = b.substring(0, b.length() - "/api/v1".length());
        return b.startsWith("https://") ? b : null;
    }

    private SocialPost find(UUID id) {
        return socialPostRepository.findById(id).orElseThrow(() -> new EntityNotFoundException("Post not found"));
    }

    SocialPostResponse toResponse(SocialPost p) {
        SocialPostResponse r = new SocialPostResponse();
        r.setId(p.getId());
        r.setChannel(p.getChannel());
        r.setStatus(p.getStatus());
        r.setProductId(p.getProductId());
        if (p.getProductId() != null) {
            productRepository.findById(p.getProductId()).ifPresent(prod -> r.setProductName(prod.getName()));
        }
        r.setImageUrl(p.getImageUrl() != null ? p.getImageUrl() : resolveImageUrl(p));
        r.setCaption(p.getCaption());
        r.setScheduledAt(p.getScheduledAt());
        r.setPublishedAt(p.getPublishedAt());
        r.setExternalId(p.getExternalId());
        r.setPermalink(p.getPermalink());
        r.setLastError(p.getLastError());
        r.setAttempts(p.getAttempts());
        r.setCreatedBy(p.getCreatedBy());
        r.setCreatedAt(p.getCreatedAt());
        return r;
    }

    static final List<SocialPost.Channel> PUBLISHABLE = List.of(SocialPost.Channel.INSTAGRAM, SocialPost.Channel.FACEBOOK);
}
