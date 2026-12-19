package com.jewelry.backend.service.social;

import com.jewelry.backend.entity.SocialPost;
import com.jewelry.backend.repository.SocialPostRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Every five minutes publishes the APPROVED Instagram and Facebook posts whose time has come.
 * Each post is claimed (APPROVED → PUBLISHING) in its own transaction so two instances never
 * post it twice; the network call runs outside any transaction; the outcome is written back.
 * A failure is kept as FAILED with Meta's message; a person re-approves it after fixing it.
 * Channels that are not configured are skipped, so their posts simply wait.
 */
@Component
public class SocialPublishJob {

    private static final Logger LOGGER = Logger.getLogger(SocialPublishJob.class.getName());
    static final int MAX_PER_TICK = 5;

    @Autowired
    SocialPostRepository socialPostRepository;

    @Autowired
    SocialPostService socialPostService;

    @Autowired
    MetaSocialPublisher publisher;

    @Autowired
    TransactionTemplate tx;

    Clock clock = Clock.system(SocialPostService.INDIA);

    @Scheduled(fixedDelay = 300_000, initialDelay = 180_000)
    public void run() {
        try {
            runOnce();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Social publishing tick failed", e);
        }
    }

    /** One tick; the number of posts published. */
    public int runOnce() {
        List<SocialPost.Channel> channels = new ArrayList<>();
        if (publisher.instagramConfigured()) channels.add(SocialPost.Channel.INSTAGRAM);
        if (publisher.facebookConfigured()) channels.add(SocialPost.Channel.FACEBOOK);
        if (channels.isEmpty()) return 0;
        List<SocialPost> due = socialPostRepository.findDue(channels, LocalDateTime.now(clock));
        int published = 0;
        for (SocialPost candidate : due.subList(0, Math.min(MAX_PER_TICK, due.size()))) {
            Integer claimed = tx.execute(s -> socialPostRepository.claim(candidate.getId()));
            if (claimed == null || claimed != 1) continue;
            if (publishOne(candidate.getId())) published++;
        }
        return published;
    }

    boolean publishOne(java.util.UUID id) {
        SocialPost post = socialPostRepository.findById(id).orElse(null);
        if (post == null) return false;
        String image = socialPostService.resolveImageUrl(post);
        MetaSocialPublisher.Published result = null;
        String error = null;
        if (image == null) {
            error = "No public https photo for this post (set API_URL for WebP product photos, or give an image URL).";
        } else {
            try {
                result = post.getChannel() == SocialPost.Channel.INSTAGRAM
                        ? publisher.publishInstagram(image, post.getCaption())
                        : publisher.publishFacebook(image, post.getCaption());
            } catch (MetaSocialPublisher.PublishException e) {
                error = e.getMessage();
            } catch (RuntimeException e) {
                error = "Unexpected error: " + e.getClass().getSimpleName();
            }
        }
        final MetaSocialPublisher.Published ok = result;
        final String err = error;
        tx.executeWithoutResult(s -> socialPostRepository.findById(id).ifPresent(p -> {
            if (ok != null) {
                p.setStatus(SocialPost.Status.PUBLISHED);
                p.setPublishedAt(LocalDateTime.now(clock));
                p.setExternalId(ok.externalId());
                p.setPermalink(ok.permalink());
                p.setLastError(null);
            } else {
                p.setStatus(SocialPost.Status.FAILED);
                p.setLastError(err == null ? "Unknown error" : (err.length() > 1000 ? err.substring(0, 1000) : err));
            }
            socialPostRepository.save(p);
        }));
        if (ok == null) {
            LOGGER.warning("Social post " + id + " (" + post.getChannel() + ") failed: " + err);
        }
        return ok != null;
    }
}
