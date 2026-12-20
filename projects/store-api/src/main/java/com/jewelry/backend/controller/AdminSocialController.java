package com.jewelry.backend.controller;

import com.jewelry.backend.dto.GrowthDtos.SocialPostRequest;
import com.jewelry.backend.dto.GrowthDtos.SocialPostResponse;
import com.jewelry.backend.dto.GrowthDtos.SocialStatus;
import com.jewelry.backend.entity.SocialPost;
import com.jewelry.backend.service.social.SocialPostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/social-posts")
@Tag(name = "Admin Social", description = "Queue of Instagram, Facebook and WhatsApp-status posts; Instagram and Facebook publish themselves")
@PreAuthorize("@access.has('social.write')")
public class AdminSocialController {

    @Autowired
    SocialPostService socialPostService;

    @GetMapping
    @Operation(summary = "List posts, newest first, optionally by status and channel")
    public ResponseEntity<Page<SocialPostResponse>> list(@RequestParam(required = false) SocialPost.Status status,
                                                         @RequestParam(required = false) SocialPost.Channel channel,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(socialPostService.search(status, channel, page, size));
    }

    @GetMapping("/status")
    @Operation(summary = "Which channels can publish, whether automation posts are auto-approved, and queue counts")
    public ResponseEntity<SocialStatus> status() {
        return ResponseEntity.ok(socialPostService.status());
    }

    @GetMapping("/{id}")
    public ResponseEntity<SocialPostResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(socialPostService.get(id));
    }

    @PostMapping
    @Operation(summary = "Queue a post (DRAFT, or APPROVED when approve=true and the caller may approve)")
    public ResponseEntity<SocialPostResponse> create(@RequestBody SocialPostRequest request) {
        return ResponseEntity.status(201).body(socialPostService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SocialPostResponse> update(@PathVariable UUID id, @RequestBody SocialPostRequest request) {
        return ResponseEntity.ok(socialPostService.update(id, request));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<SocialPostResponse> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(socialPostService.approve(id));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<SocialPostResponse> cancel(@PathVariable UUID id) {
        return ResponseEntity.ok(socialPostService.cancel(id));
    }

    @PostMapping("/{id}/mark-published")
    @Operation(summary = "Record that the post went out by hand (WhatsApp status, or a manual post)")
    public ResponseEntity<SocialPostResponse> markPublished(@PathVariable UUID id,
                                                            @RequestBody(required = false) Map<String, String> body) {
        return ResponseEntity.ok(socialPostService.markPublished(id, body == null ? null : body.get("permalink")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        socialPostService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
