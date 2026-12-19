package com.jewelry.backend.service.growth;

import com.jewelry.backend.dto.GrowthDtos.LeadBulkResult;
import com.jewelry.backend.dto.GrowthDtos.LeadRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadResponse;
import com.jewelry.backend.dto.GrowthDtos.LeadStageRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadSummary;
import com.jewelry.backend.dto.GrowthDtos.LeadUpsertResult;
import com.jewelry.backend.entity.Lead;
import com.jewelry.backend.repository.LeadRepository;
import com.jewelry.backend.security.AccessService;
import com.jewelry.backend.util.PhoneNumbers;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Leads: capture (staff, storefront forms, the lead-scout team), de-duplication on any shared
 * contact handle, and the stage pipeline NEW → CONTACTED → REPLIED → QUALIFIED → QUOTED → WON/LOST.
 * DO_NOT_CONTACT is sticky: a later import of the same person never revives it.
 */
@Service
public class LeadService {

    static final int MAX_BULK = 100;

    @Autowired
    LeadRepository leadRepository;

    @Autowired
    AccessService access;

    Clock clock = Clock.systemDefaultZone();

    // ---- capture -------------------------------------------------------------

    @Transactional
    public LeadUpsertResult create(LeadRequest req) {
        Lead candidate = new Lead();
        apply(candidate, req, true);
        validate(candidate);
        Lead existing = findDuplicate(candidate);
        if (existing != null) {
            mergeInto(existing, candidate);
            return new LeadUpsertResult(toResponse(leadRepository.save(existing)), true);
        }
        candidate.setCreatedBy(access.currentEmailOr("system"));
        if (candidate.getStage() == null) {
            candidate.setStage(Lead.Stage.NEW);
        }
        return new LeadUpsertResult(toResponse(leadRepository.save(candidate)), false);
    }

    @Transactional
    public LeadBulkResult createAll(List<LeadRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException("No leads given.");
        }
        if (requests.size() > MAX_BULK) {
            throw new IllegalArgumentException("At most " + MAX_BULK + " leads per call.");
        }
        int created = 0, duplicates = 0, rejected = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            try {
                if (create(requests.get(i)).duplicate()) duplicates++;
                else created++;
            } catch (IllegalArgumentException e) {
                rejected++;
                errors.add("#" + (i + 1) + ": " + e.getMessage());
            }
        }
        return new LeadBulkResult(created, duplicates, rejected, errors);
    }

    // ---- read ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Page<LeadResponse> search(Lead.Stage stage, String q, int page, int size) {
        String like = q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        int s = Math.max(1, Math.min(size, 200));
        return leadRepository.search(stage == null, stage == null ? Lead.Stage.NEW : stage, like,
                        PageRequest.of(Math.max(0, page), s, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(LeadService::toResponse);
    }

    @Transactional(readOnly = true)
    public LeadResponse get(UUID id) {
        return toResponse(find(id));
    }

    @Transactional(readOnly = true)
    public LeadSummary summary() {
        Map<Lead.Stage, Long> byStage = new EnumMap<>(Lead.Stage.class);
        for (Lead.Stage s : Lead.Stage.values()) {
            byStage.put(s, leadRepository.countByStage(s));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        long recent = leadRepository.countByCreatedAtAfter(now.minusDays(7));
        long due = leadRepository.findByNextFollowUpAtBeforeAndStageIn(now, OPEN_STAGES).size();
        return new LeadSummary(byStage, recent, due);
    }

    static final List<Lead.Stage> OPEN_STAGES = List.of(
            Lead.Stage.NEW, Lead.Stage.CONTACTED, Lead.Stage.REPLIED, Lead.Stage.QUALIFIED, Lead.Stage.QUOTED);

    // ---- change ------------------------------------------------------------------

    @Transactional
    public LeadResponse update(UUID id, LeadRequest req) {
        Lead lead = find(id);
        apply(lead, req, false);
        validate(lead);
        return toResponse(leadRepository.save(lead));
    }

    @Transactional
    public LeadResponse changeStage(UUID id, LeadStageRequest req) {
        if (req == null || req.getStage() == null) {
            throw new IllegalArgumentException("Stage is required.");
        }
        Lead lead = find(id);
        Lead.Stage to = req.getStage();
        LocalDateTime now = LocalDateTime.now(clock);
        if (to == Lead.Stage.CONTACTED) {
            lead.setLastContactedAt(now);
            if (req.getNextFollowUpAt() == null && lead.getNextFollowUpAt() == null) {
                lead.setNextFollowUpAt(now.plusDays(3));
            }
        }
        if (to == Lead.Stage.WON || to == Lead.Stage.LOST || to == Lead.Stage.DO_NOT_CONTACT) {
            lead.setNextFollowUpAt(null);
        }
        if (req.getNextFollowUpAt() != null) {
            lead.setNextFollowUpAt(req.getNextFollowUpAt());
        }
        if (req.getNote() != null && !req.getNote().isBlank()) {
            lead.setNotes(appendNote(lead.getNotes(), now, access.currentEmailOr("system"),
                    lead.getStage() + " → " + to + ": " + req.getNote().trim()));
        }
        lead.setStage(to);
        return toResponse(leadRepository.save(lead));
    }

    @Transactional
    public void delete(UUID id) {
        leadRepository.delete(find(id));
    }

    // ---- helpers -------------------------------------------------------------------

    private Lead find(UUID id) {
        return leadRepository.findById(id).orElseThrow(() -> new EntityNotFoundException("Lead not found"));
    }

    /** Copies the request onto the lead; on create every field, on update only non-null ones. */
    static void apply(Lead lead, LeadRequest r, boolean create) {
        if (r == null) {
            throw new IllegalArgumentException("Body is required.");
        }
        if (create || r.getName() != null) lead.setName(clean(r.getName(), 200));
        if (create || r.getBusinessName() != null) lead.setBusinessName(clean(r.getBusinessName(), 200));
        if (r.getType() != null) lead.setType(r.getType());
        if (create || r.getCity() != null) lead.setCity(clean(r.getCity(), 100));
        if (create || r.getCountry() != null) lead.setCountry(clean(r.getCountry(), 100));
        if (create || r.getPhone() != null) lead.setPhone(normalisePhone(r.getPhone()));
        if (create || r.getEmail() != null) lead.setEmail(normaliseEmail(r.getEmail()));
        if (create || r.getInstagram() != null) lead.setInstagram(normaliseInstagram(r.getInstagram()));
        if (create || r.getWebsite() != null) lead.setWebsite(normaliseWebsite(r.getWebsite()));
        if (create || r.getSource() != null) lead.setSource(clean(r.getSource(), 40));
        if (create || r.getSourceUrl() != null) lead.setSourceUrl(clean(r.getSourceUrl(), 1000));
        if (create || r.getInterest() != null) lead.setInterest(clean(r.getInterest(), 500));
        if (create || r.getNotes() != null) lead.setNotes(clean(r.getNotes(), 10_000));
        if (create || r.getSuggestedMessage() != null) lead.setSuggestedMessage(clean(r.getSuggestedMessage(), 2_000));
        if (r.getStage() != null) lead.setStage(r.getStage());
        if (r.getScore() != null) lead.setScore(Math.max(0, Math.min(100, r.getScore())));
        if (create || r.getAssignedTo() != null) lead.setAssignedTo(clean(r.getAssignedTo(), 200));
        if (r.getNextFollowUpAt() != null) lead.setNextFollowUpAt(r.getNextFollowUpAt());
    }

    static void validate(Lead lead) {
        if (lead.getName() == null && lead.getBusinessName() != null) {
            lead.setName(lead.getBusinessName());
        }
        if (lead.getName() == null) {
            throw new IllegalArgumentException("A name or business name is required.");
        }
        if (lead.getPhone() == null && lead.getEmail() == null && lead.getInstagram() == null && lead.getWebsite() == null) {
            throw new IllegalArgumentException("At least one way to reach the lead (phone, e-mail, Instagram or website) is required.");
        }
    }

    private Lead findDuplicate(Lead c) {
        Set<Lead> matches = new LinkedHashSet<>();
        if (c.getPhone() != null) matches.addAll(leadRepository.findByPhone(c.getPhone()));
        if (c.getEmail() != null) matches.addAll(leadRepository.findByEmailIgnoreCase(c.getEmail()));
        if (c.getInstagram() != null) matches.addAll(leadRepository.findByInstagramIgnoreCase(c.getInstagram()));
        if (c.getWebsite() != null) matches.addAll(leadRepository.findByWebsiteIgnoreCase(c.getWebsite()));
        return matches.stream().findFirst().orElse(null);
    }

    /** Fills blanks on the existing row from a re-capture; never changes its stage or overwrites what staff wrote. */
    static void mergeInto(Lead existing, Lead fresh) {
        if (existing.getBusinessName() == null) existing.setBusinessName(fresh.getBusinessName());
        if (existing.getCity() == null) existing.setCity(fresh.getCity());
        if (existing.getCountry() == null) existing.setCountry(fresh.getCountry());
        if (existing.getPhone() == null) existing.setPhone(fresh.getPhone());
        if (existing.getEmail() == null) existing.setEmail(fresh.getEmail());
        if (existing.getInstagram() == null) existing.setInstagram(fresh.getInstagram());
        if (existing.getWebsite() == null) existing.setWebsite(fresh.getWebsite());
        if (existing.getSourceUrl() == null) existing.setSourceUrl(fresh.getSourceUrl());
        if (existing.getInterest() == null) existing.setInterest(fresh.getInterest());
        if (existing.getSuggestedMessage() == null) existing.setSuggestedMessage(fresh.getSuggestedMessage());
        if (existing.getType() == null || existing.getType() == Lead.Type.OTHER) existing.setType(fresh.getType());
    }

    static String appendNote(String notes, LocalDateTime at, String who, String text) {
        String line = "[" + at.withNano(0) + " " + who + "] " + text;
        return notes == null || notes.isBlank() ? line : notes + "\n" + line;
    }

    static String clean(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    static String normalisePhone(String raw) {
        return PhoneNumbers.toE164(raw);
    }

    static String normaliseEmail(String raw) {
        String e = clean(raw, 200);
        if (e == null) return null;
        e = e.toLowerCase(Locale.ROOT);
        if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Invalid e-mail: " + raw);
        }
        return e;
    }

    /** "@Some.Shop", "instagram.com/some.shop/" and "some.shop" all become "some.shop". */
    static String normaliseInstagram(String raw) {
        String s = clean(raw, 300);
        if (s == null) return null;
        s = s.toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^(www\\.)?instagram\\.com/", "");
        s = s.replaceFirst("^@", "");
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        s = s.replaceAll("/+$", "");
        if (s.contains("/")) s = s.substring(0, s.indexOf('/'));
        return s.isEmpty() ? null : s;
    }

    /** Host plus path without scheme, "www." or trailing slash, lower case. */
    static String normaliseWebsite(String raw) {
        String s = clean(raw, 300);
        if (s == null) return null;
        s = s.toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        s = s.replaceAll("/+$", "");
        return s.isEmpty() ? null : s;
    }

    static String whatsappUrl(String phoneE164, String message) {
        String digits = PhoneNumbers.digitsOnly(phoneE164);
        if (digits == null || digits.isBlank()) return null;
        String url = "https://wa.me/" + digits;
        if (message != null && !message.isBlank()) {
            url += "?text=" + URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        }
        return url;
    }

    static LeadResponse toResponse(Lead l) {
        LeadResponse r = new LeadResponse();
        r.setId(l.getId());
        r.setName(l.getName());
        r.setBusinessName(l.getBusinessName());
        r.setType(l.getType());
        r.setCity(l.getCity());
        r.setCountry(l.getCountry());
        r.setPhone(l.getPhone());
        r.setEmail(l.getEmail());
        r.setInstagram(l.getInstagram());
        r.setWebsite(l.getWebsite());
        r.setSource(l.getSource());
        r.setSourceUrl(l.getSourceUrl());
        r.setInterest(l.getInterest());
        r.setNotes(l.getNotes());
        r.setSuggestedMessage(l.getSuggestedMessage());
        r.setStage(l.getStage());
        r.setScore(l.getScore());
        r.setAssignedTo(l.getAssignedTo());
        r.setLastContactedAt(l.getLastContactedAt());
        r.setNextFollowUpAt(l.getNextFollowUpAt());
        r.setCreatedBy(l.getCreatedBy());
        r.setCreatedAt(l.getCreatedAt());
        r.setUpdatedAt(l.getUpdatedAt());
        r.setWhatsappUrl(whatsappUrl(l.getPhone(), l.getSuggestedMessage()));
        return r;
    }
}
