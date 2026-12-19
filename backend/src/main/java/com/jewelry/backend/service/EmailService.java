package com.jewelry.backend.service;

import com.jewelry.backend.entity.EmailNotification;
import com.jewelry.backend.entity.EmailSubscription;
import com.jewelry.backend.entity.EmailTemplate;
import com.jewelry.backend.repository.EmailNotificationRepository;
import com.jewelry.backend.repository.EmailSubscriptionRepository;
import com.jewelry.backend.repository.EmailTemplateRepository;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

@Service
public class EmailService {

    private static final Logger LOGGER = Logger.getLogger(EmailService.class.getName());

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private EmailNotificationRepository notificationRepository;

    @Autowired
    private EmailTemplateRepository templateRepository;

    @Autowired
    private EmailSubscriptionRepository subscriptionRepository;

    /** MAIL_FROM when set, otherwise the SMTP login (the earlier behaviour). */
    @org.springframework.beans.factory.annotation.Value("${spring.mail.from:}")
    private String configuredFrom;

    @org.springframework.beans.factory.annotation.Value("${spring.mail.username:}")
    private String smtpUsername;

    public EmailNotification sendEmail(EmailNotification notification) {
        notification.setSentAt(LocalDateTime.now());

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true);

            helper.setFrom(fromAddress());
            helper.setTo(notification.getEmail());
            helper.setSubject(notification.getSubject());

            String htmlContent = "";

            // Inline HTML built by the caller wins over a stored template.
            if (notification.getHtmlContent() != null && !notification.getHtmlContent().isBlank()) {
                htmlContent = notification.getHtmlContent();
                if (notification.getData() != null) {
                    htmlContent = replacePlaceholders(htmlContent, notification.getData());
                }
            } else if (notification.getTemplateName() != null) {
                // If template name is provided, try to load and fill
                EmailTemplate template = templateRepository.findByName(notification.getTemplateName())
                    .orElse(null);

                if (template != null) {
                   htmlContent = template.getHtmlContent();
                   // Replace placeholders
                   if (notification.getData() != null) {
                       htmlContent = replacePlaceholders(htmlContent, notification.getData());
                   }
                } else {
                   // Fallback
                   htmlContent = "<p>Notification: " + notification.getType() + "</p>";
                }
            } else {
                 htmlContent = "<p>No template specified.</p>";
            }

            helper.setText(htmlContent, true);

            // In a real scenario, we would send. Since config is placeholder, this might fail if not valid SMTP.
            // However, we are "Implementing" it.
            // We catch exception to prevent crash.
            try {
                mailSender.send(message);
                notification.setStatus("SENT");
            } catch (Exception e) {
                // If SMTP is not configured or fails
                LOGGER.log(Level.WARNING, "Failed to send email", e);
                notification.setStatus("FAILED");
            }

        } catch (Exception e) {
            notification.setStatus("FAILED");
            LOGGER.log(Level.SEVERE, "Error in email service", e);
        }

        return notificationRepository.save(notification);
    }

    /**
     * Sends a stored template with its subject and body rendered from
     * {@code data}. Unlike {@link #sendEmail}, the subject placeholders are
     * resolved too, and the HTML is rendered here so the persisted
     * {@code data} map can stay short: EmailNotification.data is an element
     * collection with varchar(255) values, so long fragments such as
     * {@code itemsHtml} are kept out of it and passed through
     * {@code htmlContent} only. A missing template falls back to a plain
     * subject and body so the caller still gets a SENT/FAILED record.
     */
    public EmailNotification sendTemplate(String type, String to, String templateName, Map<String, String> data) {
        Map<String, String> safeData = data == null ? Map.of() : data;
        EmailTemplate template = templateName == null
                ? null
                : templateRepository.findByName(templateName).orElse(null);

        String subject;
        String html;
        if (template != null) {
            subject = replacePlaceholders(template.getSubject(), safeData);
            html = replacePlaceholders(template.getHtmlContent(), safeData);
        } else {
            LOGGER.warning("Email template '" + templateName + "' is missing; sending a plain fallback");
            subject = "Caratloop: " + (templateName == null ? type : templateName.replace('-', ' '));
            html = "<p>Notification: " + type + "</p>";
        }

        Map<String, String> persisted = new java.util.HashMap<>();
        for (Map.Entry<String, String> entry : safeData.entrySet()) {
            String value = entry.getValue();
            if (entry.getKey() != null && value != null && value.length() <= 255) {
                persisted.put(entry.getKey(), value);
            }
        }

        EmailNotification notification = new EmailNotification();
        notification.setType(type);
        notification.setEmail(to);
        notification.setSubject(subject);
        notification.setTemplateName(templateName);
        notification.setData(persisted);
        notification.setHtmlContent(html);
        return sendEmail(notification);
    }

    private String replacePlaceholders(String template, Map<String, String> data) {
        if (template == null || template.isEmpty() || data == null || data.isEmpty()) {
            return template;
        }

        StringBuilder sb = new StringBuilder(template.length());
        int i = 0;
        while (i < template.length()) {
            int openIdx = template.indexOf("{{", i);
            if (openIdx == -1) {
                sb.append(template, i, template.length());
                break;
            }
            sb.append(template, i, openIdx);
            int closeIdx = template.indexOf("}}", openIdx + 2);
            if (closeIdx == -1) {
                sb.append(template, openIdx, template.length());
                break;
            }
            String key = template.substring(openIdx + 2, closeIdx);
            if (data.containsKey(key)) {
                sb.append(data.get(key));
            } else {
                sb.append("{{").append(key).append("}}");
            }
            i = closeIdx + 2;
        }
        return sb.toString();
    }

    /**
     * Public newsletter sign-up. A missing or malformed address is a 400
     * rather than a subscription row with a null email; addresses are kept
     * trimmed and lower-cased so the same person is not subscribed twice.
     */
    public void subscribe(String email) {
        String normalized = normalizeEmail(email);
        EmailSubscription sub = subscriptionRepository.findByEmail(normalized)
                .orElse(new EmailSubscription());
        sub.setEmail(normalized);
        sub.setActive(true);
        subscriptionRepository.save(sub);
    }

    public void unsubscribe(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        // Rows written before sign-ups were lower-cased keep their original spelling.
        String trimmed = email.trim();
        subscriptionRepository.findByEmail(trimmed.toLowerCase(java.util.Locale.ROOT))
                .or(() -> subscriptionRepository.findByEmail(trimmed))
                .ifPresent(sub -> {
                    sub.setActive(false);
                    subscriptionRepository.save(sub);
                });
    }

    static String normalizeEmail(String email) {
        String value = email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
        int at = value.indexOf('@');
        if (value.length() > 254 || at <= 0 || at != value.lastIndexOf('@') || at == value.length() - 1
                || value.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }
        return value;
    }

    String fromAddress() {
        return configuredFrom != null && !configuredFrom.isBlank() ? configuredFrom.trim() : smtpUsername;
    }
}
