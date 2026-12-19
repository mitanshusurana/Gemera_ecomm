package com.jewelry.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1/admin/backup")
public class BackupController {

    private static final Logger LOGGER = Logger.getLogger(BackupController.class.getName());

    @PostMapping("/trigger")
    @PreAuthorize("@access.has('maintenance.write')")
    public ResponseEntity<Map<String, Object>> triggerBackup() {
        Map<String, Object> response = new HashMap<>();
        
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = (auth != null) ? auth.getName() : "System";
        LOGGER.info("Backup triggered by admin user: " + username);
        
        // Security Fix: Do not run pg_dump via ProcessBuilder.
        // Database backups should be handled at the infrastructure level (e.g. AWS RDS snapshots).
        response.put("success", true);
        response.put("message", "Backup request logged. Backups are managed by infrastructure.");
        
        return ResponseEntity.ok(response);
    }
}
