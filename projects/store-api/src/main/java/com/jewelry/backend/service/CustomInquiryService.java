package com.jewelry.backend.service;

import com.jewelry.backend.entity.CustomInquiry;
import com.jewelry.backend.repository.CustomInquiryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomInquiryService {

    private final CustomInquiryRepository customInquiryRepository;
    private final StorageService storageService;
    private final com.jewelry.backend.service.growth.LeadService leadService;

    public CustomInquiry createInquiry(String name, String email, String phone, String concept, MultipartFile file) {
        CustomInquiry inquiry = new CustomInquiry();
        inquiry.setName(name);
        inquiry.setEmail(email);
        inquiry.setPhone(phone);
        inquiry.setConcept(concept);

        if (file != null && !file.isEmpty()) {
            try {
                String url = storageService.uploadFile(file);
                inquiry.setAttachmentUrl(url);
            } catch (Exception e) {
                java.util.logging.Logger.getLogger(CustomInquiryService.class.getName())
                    .log(java.util.logging.Level.WARNING, "Failed to upload file", e);
            }
        }

        CustomInquiry saved = customInquiryRepository.save(inquiry);
        captureLead(saved);
        return saved;
    }

    /** A custom-design request is a warm lead: record it in the pipeline (de-duplicated). Never fails the inquiry. */
    private void captureLead(CustomInquiry inquiry) {
        try {
            com.jewelry.backend.dto.GrowthDtos.LeadRequest lead = new com.jewelry.backend.dto.GrowthDtos.LeadRequest();
            lead.setName(inquiry.getName());
            lead.setEmail(inquiry.getEmail());
            lead.setPhone(inquiry.getPhone());
            lead.setType(com.jewelry.backend.entity.Lead.Type.CONSUMER);
            lead.setSource("storefront-inquiry");
            lead.setInterest(inquiry.getConcept() == null ? "Custom design"
                    : "Custom design: " + (inquiry.getConcept().length() > 400 ? inquiry.getConcept().substring(0, 400) : inquiry.getConcept()));
            lead.setStage(com.jewelry.backend.entity.Lead.Stage.REPLIED);
            leadService.create(lead);
        } catch (RuntimeException e) {
            java.util.logging.Logger.getLogger(CustomInquiryService.class.getName())
                    .log(java.util.logging.Level.FINE, "Inquiry not added to leads: " + e.getMessage());
        }
    }

    public List<CustomInquiry> getAllInquiries() {
        return customInquiryRepository.findAll();
    }

    public static final java.util.Set<String> STATUSES = java.util.Set.of("PENDING", "REVIEWED", "CONTACTED", "CLOSED");

    public CustomInquiry updateStatus(java.util.UUID id, String status) {
        String wanted = status == null ? "" : status.trim().toUpperCase();
        if (!STATUSES.contains(wanted)) {
            throw new IllegalArgumentException("Status must be PENDING, REVIEWED, CONTACTED or CLOSED.");
        }
        CustomInquiry inquiry = customInquiryRepository.findById(id)
            .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Inquiry not found"));
        inquiry.setStatus(wanted);
        return customInquiryRepository.save(inquiry);
    }
}
