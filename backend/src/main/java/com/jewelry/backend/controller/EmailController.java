package com.jewelry.backend.controller;

import com.jewelry.backend.dto.EmailNotificationDTO;
import com.jewelry.backend.entity.EmailNotification;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.service.EmailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/email")

@Tag(name = "Email", description = "Email Notification APIs")
public class EmailController {

    @Autowired
    private EmailService emailService;

    @Autowired
    EntityMapper entityMapper;

    @PostMapping("/send")
    @Operation(summary = "Send email notification")
    @PreAuthorize("@access.has('emails.write')")
    public ResponseEntity<EmailNotificationDTO> sendEmail(@RequestBody EmailNotificationDTO notification) {
        EmailNotification entity = entityMapper.toEmailNotificationEntity(notification);
        return ResponseEntity.ok(entityMapper.toEmailNotificationDTO(emailService.sendEmail(entity)));
    }

    @PostMapping("/subscribe")
    @Operation(summary = "Subscribe to newsletter")
    public ResponseEntity<Void> subscribe(@RequestBody Map<String, String> body) {
        emailService.subscribe(body.get("email"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/unsubscribe")
    @Operation(summary = "Unsubscribe from newsletter")
    public ResponseEntity<Void> unsubscribe(@RequestBody Map<String, String> body) {
        emailService.unsubscribe(body.get("email"));
        return ResponseEntity.ok().build();
    }
}
