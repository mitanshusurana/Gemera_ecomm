package com.jewelry.backend.service.growth;

import com.jewelry.backend.dto.GrowthDtos.LeadRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadStageRequest;
import com.jewelry.backend.dto.GrowthDtos.LeadUpsertResult;
import com.jewelry.backend.entity.Lead;
import com.jewelry.backend.repository.LeadRepository;
import com.jewelry.backend.security.AccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeadServiceTest {

    private LeadService service;
    private LeadRepository repo;

    @BeforeEach
    void setUp() {
        repo = mock(LeadRepository.class);
        when(repo.findByPhone(anyString())).thenReturn(List.of());
        when(repo.findByEmailIgnoreCase(anyString())).thenReturn(List.of());
        when(repo.findByInstagramIgnoreCase(anyString())).thenReturn(List.of());
        when(repo.findByWebsiteIgnoreCase(anyString())).thenReturn(List.of());
        when(repo.save(any(Lead.class))).thenAnswer(inv -> {
            Lead l = inv.getArgument(0);
            if (l.getId() == null) l.setId(UUID.randomUUID());
            return l;
        });
        AccessService access = mock(AccessService.class);
        when(access.currentEmailOr(anyString())).thenReturn("automation@caratloop.system");
        service = new LeadService();
        service.leadRepository = repo;
        service.access = access;
        service.clock = Clock.fixed(Instant.parse("2026-12-19T06:00:00Z"), ZoneOffset.UTC);
    }

    private LeadRequest req(String name, String phone, String instagram) {
        LeadRequest r = new LeadRequest();
        r.setName(name);
        r.setPhone(phone);
        r.setInstagram(instagram);
        r.setSuggestedMessage("Namaste! We cut emeralds in Jaipur.");
        return r;
    }

    @Test
    void newLeadIsNormalisedAndGetsAWhatsappLink() {
        LeadUpsertResult r = service.create(req("Shree Jewellers", "98290 12345", "https://www.instagram.com/Shree.Jewels/?hl=en"));
        assertThat(r.duplicate()).isFalse();
        assertThat(r.lead().getPhone()).isEqualTo("+919829012345");
        assertThat(r.lead().getInstagram()).isEqualTo("shree.jewels");
        assertThat(r.lead().getStage()).isEqualTo(Lead.Stage.NEW);
        assertThat(r.lead().getCreatedBy()).isEqualTo("automation@caratloop.system");
        assertThat(r.lead().getWhatsappUrl()).startsWith("https://wa.me/919829012345?text=Namaste%21%20We");
    }

    @Test
    void sameInstagramHandleIsADuplicateThatOnlyFillsBlanks() {
        Lead existing = new Lead();
        existing.setId(UUID.randomUUID());
        existing.setName("Shree");
        existing.setInstagram("shree.jewels");
        existing.setStage(Lead.Stage.DO_NOT_CONTACT);
        existing.setNotes("Asked not to be contacted");
        when(repo.findByInstagramIgnoreCase("shree.jewels")).thenReturn(List.of(existing));

        LeadUpsertResult r = service.create(req("Shree Jewellers", "9829012345", "@Shree.Jewels"));

        assertThat(r.duplicate()).isTrue();
        assertThat(r.lead().getId()).isEqualTo(existing.getId());
        assertThat(r.lead().getStage()).as("never revived").isEqualTo(Lead.Stage.DO_NOT_CONTACT);
        assertThat(r.lead().getPhone()).isEqualTo("+919829012345");
        assertThat(r.lead().getNotes()).isEqualTo("Asked not to be contacted");
    }

    @Test
    void aLeadNeedsANameAndAWayToReachIt() {
        assertThatThrownBy(() -> service.create(req(null, "9829012345", null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(req("Someone", null, null))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void contactedSetsAThreeDayFollowUpAndClosingClearsIt() {
        Lead lead = new Lead();
        lead.setId(UUID.randomUUID());
        lead.setName("A");
        lead.setPhone("+919829012345");
        when(repo.findById(lead.getId())).thenReturn(Optional.of(lead));

        LeadStageRequest contacted = new LeadStageRequest();
        contacted.setStage(Lead.Stage.CONTACTED);
        service.changeStage(lead.getId(), contacted);
        assertThat(lead.getNextFollowUpAt()).isEqualTo(LocalDateTime.of(2026, 12, 22, 6, 0));
        assertThat(lead.getLastContactedAt()).isNotNull();

        LeadStageRequest won = new LeadStageRequest();
        won.setStage(Lead.Stage.WON);
        won.setNote("Bought 12 ct of emeralds");
        service.changeStage(lead.getId(), won);
        assertThat(lead.getNextFollowUpAt()).isNull();
        assertThat(lead.getNotes()).contains("CONTACTED → WON: Bought 12 ct of emeralds");
    }

    @Test
    void bulkCountsCreatedDuplicatesAndRejected() {
        var result = service.createAll(List.of(req("A", "9829012345", null), req(null, null, null)));
        assertThat(result.created()).isEqualTo(1);
        assertThat(result.rejected()).isEqualTo(1);
        assertThat(result.errors()).hasSize(1);
    }

    @Test
    void websitesAndHandlesNormalise() {
        assertThat(LeadService.normaliseWebsite("HTTPS://www.Example.com/shop/")).isEqualTo("example.com/shop");
        assertThat(LeadService.normaliseInstagram("instagram.com/abc/reels")).isEqualTo("abc");
        assertThat(LeadService.normaliseInstagram("  ")).isNull();
    }
}
