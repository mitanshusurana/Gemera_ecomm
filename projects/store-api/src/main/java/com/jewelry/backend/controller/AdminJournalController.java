package com.jewelry.backend.controller;

import com.jewelry.backend.dto.JournalDtos.AdminJournalArticleDTO;
import com.jewelry.backend.service.JournalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Staff write the Journal's buying guides here. Content sits with the catalogue, so it uses products.write. */
@RestController
@RequestMapping("/api/v1/admin/journal")
@Tag(name = "Admin Journal", description = "Admin API for writing and publishing the Journal's buying guides")
@PreAuthorize("@access.has('products.write') and @access.currentRole() != 'AUTOMATION'")
public class AdminJournalController {

    @Autowired
    JournalService journalService;

    @GetMapping
    @Operation(summary = "List every guide, drafts included, newest first")
    public ResponseEntity<List<AdminJournalArticleDTO>> list() {
        return ResponseEntity.ok(journalService.listAll());
    }

    @PostMapping
    @Operation(summary = "Create a guide (400 when the slug is not valid or already exists)")
    public ResponseEntity<AdminJournalArticleDTO> create(@RequestBody AdminJournalArticleDTO request) {
        return ResponseEntity.status(201).body(journalService.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a guide")
    public ResponseEntity<AdminJournalArticleDTO> update(@PathVariable UUID id, @RequestBody AdminJournalArticleDTO request) {
        return ResponseEntity.ok(journalService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a guide for good")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        journalService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
