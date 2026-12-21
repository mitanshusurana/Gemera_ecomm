package com.jewelry.backend.controller;

import com.jewelry.backend.dto.JournalDtos.JournalArticleDTO;
import com.jewelry.backend.dto.JournalDtos.JournalSummaryDTO;
import com.jewelry.backend.service.JournalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The storefront's Journal: published buying guides, readable without signing in. */
@RestController
@RequestMapping("/api/v1/journal")
@Tag(name = "Journal", description = "Published buying guides for the storefront")
public class JournalController {

    @Autowired
    JournalService journalService;

    @GetMapping
    @Operation(summary = "List the published guides, newest first (no body)")
    public ResponseEntity<List<JournalSummaryDTO>> list() {
        return ResponseEntity.ok(journalService.listPublished());
    }

    @GetMapping("/{slug}")
    @Operation(summary = "One published guide with its body (404 when there is none or it is a draft)")
    public ResponseEntity<JournalArticleDTO> get(@PathVariable String slug) {
        return ResponseEntity.ok(journalService.getPublished(slug));
    }
}
