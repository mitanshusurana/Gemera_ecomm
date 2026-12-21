package com.jewelry.backend.service;

import com.jewelry.backend.dto.CertificateDTO;
import com.jewelry.backend.dto.CertificateDetailDTO;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.entity.Certificate;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.repository.AuditLogRepository;
import com.jewelry.backend.repository.CertificateRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.security.AccessService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The certificate register's rules, and the verify lookup that prefers it over a product's report number. */
class CertificateServiceTest {

    private CertificateService service;
    private CertificateRepository certificates;
    private ProductRepository products;
    private AuditLogRepository auditLogs;

    @BeforeEach
    void setUp() {
        certificates = mock(CertificateRepository.class);
        when(certificates.save(any(Certificate.class))).thenAnswer(inv -> inv.getArgument(0));
        products = mock(ProductRepository.class);
        auditLogs = mock(AuditLogRepository.class);
        AccessService access = mock(AccessService.class);
        when(access.currentEmailOr(anyString())).thenReturn("staff@test.local");

        service = new CertificateService();
        service.certificateRepository = certificates;
        service.productRepository = products;
        service.entityMapper = new EntityMapper();
        service.auditLogRepository = auditLogs;
        service.access = access;
        service.storagePublicUrl = "https://files.test.local";
    }

    private static CertificateDTO request(String lab, String reportNumber) {
        CertificateDTO dto = new CertificateDTO();
        dto.setLab(lab);
        dto.setReportNumber(reportNumber);
        return dto;
    }

    private static Certificate registered(String lab, String reportNumber) {
        Certificate certificate = new Certificate();
        certificate.setId(UUID.randomUUID());
        certificate.setLab(lab);
        certificate.setReportNumber(reportNumber);
        return certificate;
    }

    private static Product productWithReport(String lab, String reportNumber) {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Emerald ring");
        product.setSku("RNG-001");
        product.setCertificateLab(lab);
        product.setLabReportNumber(reportNumber);
        return product;
    }

    // ----- required fields -----

    @Test
    void createRefusesAMissingLab() {
        assertThatThrownBy(() -> service.create(request("  ", "GIA-123")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("laboratory is required");
        verify(certificates, never()).save(any(Certificate.class));
        verify(auditLogs, never()).save(any(AuditLog.class));
    }

    @Test
    void createRefusesAMissingReportNumber() {
        assertThatThrownBy(() -> service.create(request("GIA", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("report number is required");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void createRefusesAReportNumberThatWouldBreakTheVerifyAddress() {
        assertThatThrownBy(() -> service.create(request("GIA", "GIA/123")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot contain");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void createRefusesADateThatIsNotADate() {
        CertificateDTO dto = request("GIA", "GIA-123");
        dto.setDateIssued("March 2024");
        assertThatThrownBy(() -> service.create(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("issue date");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void createRefusesAFileThatIsNotAPdfOrPicture() {
        CertificateDTO dto = request("GIA", "GIA-123");
        dto.setFileUrl("https://files.test.local/report.exe");
        assertThatThrownBy(() -> service.create(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PDF, JPEG, PNG or WebP");
        verify(certificates, never()).save(any(Certificate.class));
    }

    // ----- duplicates -----

    @Test
    void createRefusesAReportNumberAlreadyRegisteredInAnotherCase() {
        when(certificates.findFirstByReportNumberIgnoreCase("gia-123"))
                .thenReturn(Optional.of(registered("GIA", "GIA-123")));

        assertThatThrownBy(() -> service.create(request("GIA", " gia-123 ")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already registered");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void updateRefusesAnotherCertificatesReportNumber() {
        Certificate mine = registered("GIA", "GIA-123");
        Certificate other = registered("IGI", "IGI-999");
        when(certificates.findById(mine.getId())).thenReturn(Optional.of(mine));
        when(certificates.findFirstByReportNumberIgnoreCase("IGI-999")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service.update(mine.getId(), request("GIA", "IGI-999")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already registered");
        assertThat(mine.getReportNumber()).isEqualTo("GIA-123");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void updateMayKeepItsOwnReportNumber() {
        Certificate mine = registered("GIA", "GIA-123");
        when(certificates.findById(mine.getId())).thenReturn(Optional.of(mine));
        when(certificates.findFirstByReportNumberIgnoreCase("GIA-123")).thenReturn(Optional.of(mine));

        CertificateDTO dto = request("GIA Mumbai", "GIA-123");
        dto.setCarat(1.52);
        CertificateDTO saved = service.update(mine.getId(), dto);

        assertThat(saved.getLab()).isEqualTo("GIA Mumbai");
        assertThat(saved.getCarat()).isEqualTo(1.52);
        verify(certificates).save(mine);
    }

    // ----- what is stored -----

    @Test
    void createTrimsStoresAndWritesAnAuditLineWithoutCustomerData() {
        CertificateDTO dto = request(" GIA ", " GIA-123 ");
        dto.setDateIssued("2024-03-31");
        dto.setFileUrl("https://files.test.local/abc.pdf");

        CertificateDTO saved = service.create(dto);

        assertThat(saved.getLab()).isEqualTo("GIA");
        assertThat(saved.getReportNumber()).isEqualTo("GIA-123");
        assertThat(saved.getDateIssued()).isEqualTo("2024-03-31");
        assertThat(saved.getFileUrl()).isEqualTo("https://files.test.local/abc.pdf");
        // A PDF is not a picture, so the verify page gets no image for it.
        assertThat(saved.getImageUrl()).isNull();

        ArgumentCaptor<AuditLog> line = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogs).save(line.capture());
        assertThat(line.getValue().getEventType()).isEqualTo("CERTIFICATE_CREATE");
        assertThat(line.getValue().getDetails()).isEqualTo("Added certificate GIA report GIA-123.");
        assertThat(line.getValue().getUserEmail()).isEqualTo("staff@test.local");
    }

    @Test
    void anUploadedPictureIsAlsoTheVerifyPagePicture() {
        CertificateDTO dto = request("IGI", "IGI-555");
        dto.setFileUrl("https://files.test.local/abc.webp");

        CertificateDTO saved = service.create(dto);

        assertThat(saved.getImageUrl()).isEqualTo("https://files.test.local/abc.webp");
    }

    @Test
    void createLinksAProductBySku() {
        Product ring = productWithReport(null, null);
        when(products.findFirstBySkuIgnoreCase("rng-001")).thenReturn(Optional.of(ring));
        when(products.findById(ring.getId())).thenReturn(Optional.of(ring));

        CertificateDTO dto = request("GIA", "GIA-123");
        dto.setProductSku(" rng-001 ");
        CertificateDTO saved = service.create(dto);

        assertThat(saved.getProductId()).isEqualTo(ring.getId());
        assertThat(saved.getProductSku()).isEqualTo("RNG-001");
        assertThat(saved.getLinkedProductName()).isEqualTo("Emerald ring");
    }

    @Test
    void createRefusesAnUnknownSku() {
        CertificateDTO dto = request("GIA", "GIA-123");
        dto.setProductSku("NO-SUCH");
        assertThatThrownBy(() -> service.create(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("NO-SUCH");
        verify(certificates, never()).save(any(Certificate.class));
    }

    @Test
    void deleteRemovesTheRowAndWritesAnAuditLine() {
        Certificate mine = registered("GIA", "GIA-123");
        when(certificates.findById(mine.getId())).thenReturn(Optional.of(mine));

        service.delete(mine.getId());

        verify(certificates).delete(mine);
        ArgumentCaptor<AuditLog> line = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogs).save(line.capture());
        assertThat(line.getValue().getEventType()).isEqualTo("CERTIFICATE_DELETE");
        assertThat(line.getValue().getDetails()).isEqualTo("Deleted certificate GIA report GIA-123.");
    }

    @Test
    void deleteOfAnUnknownCertificateIsNotFound() {
        assertThatThrownBy(() -> service.delete(UUID.randomUUID()))
                .isInstanceOf(EntityNotFoundException.class);
        verify(auditLogs, never()).save(any(AuditLog.class));
    }

    // ----- verify lookup -----

    @Test
    void lookupPrefersTheRegisterOverAProductWithTheSameNumber() {
        Certificate certificate = registered("GIA", "GIA-123");
        certificate.setShape("Oval");
        when(certificates.findFirstByReportNumberIgnoreCase("gia-123")).thenReturn(Optional.of(certificate));
        when(products.findByLabReportNumberNormalized(anyString()))
                .thenReturn(List.of(productWithReport("IGI", "GIA-123")));

        CertificateDetailDTO detail = service.getCertificateDetail("  gia-123 ");

        assertThat(detail.getId()).isEqualTo(certificate.getId());
        assertThat(detail.getLab()).isEqualTo("GIA");
        assertThat(detail.getShape()).isEqualTo("Oval");
        assertThat(detail.getProductId()).isNull();
        verify(products, never()).findByLabReportNumberNormalized(anyString());
    }

    @Test
    void lookupOfARegisteredCertificateLinksItsPublishedProduct() {
        Product ring = productWithReport(null, null);
        Certificate certificate = registered("GIA", "GIA-123");
        certificate.setProductId(ring.getId());
        when(certificates.findFirstByReportNumberIgnoreCase("GIA-123")).thenReturn(Optional.of(certificate));
        when(products.findById(ring.getId())).thenReturn(Optional.of(ring));

        CertificateDetailDTO detail = service.getCertificateDetail("GIA-123");

        assertThat(detail.getProductId()).isEqualTo(ring.getId());
        assertThat(detail.getProductName()).isEqualTo("Emerald ring");
    }

    @Test
    void lookupDoesNotLinkADraftProduct() {
        Product draft = productWithReport(null, null);
        draft.setPublished(false);
        Certificate certificate = registered("GIA", "GIA-123");
        certificate.setProductId(draft.getId());
        when(certificates.findFirstByReportNumberIgnoreCase("GIA-123")).thenReturn(Optional.of(certificate));
        when(products.findById(draft.getId())).thenReturn(Optional.of(draft));

        CertificateDetailDTO detail = service.getCertificateDetail("GIA-123");

        assertThat(detail.getProductId()).isNull();
        assertThat(detail.getProductName()).isNull();
    }

    @Test
    void lookupFallsBackToTheProductThatCarriesTheReportNumber() {
        Product ring = productWithReport("IGI", " IGI-777 ");
        when(products.findByLabReportNumberNormalized("IGI-777")).thenReturn(List.of(ring));

        CertificateDetailDTO detail = service.getCertificateDetail("IGI-777");

        assertThat(detail.getId()).isNull();
        assertThat(detail.getProductId()).isEqualTo(ring.getId());
        assertThat(detail.getLab()).isEqualTo("IGI");
        assertThat(detail.getReportNumber()).isEqualTo("IGI-777");
        assertThat(detail.getProductName()).isEqualTo("Emerald ring");
    }

    @Test
    void lookupIsNotFoundWhenNeitherTheRegisterNorAProductHasTheNumber() {
        assertThatThrownBy(() -> service.getCertificateDetail("NOPE-1"))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void lookupRefusesABlankNumber() {
        assertThatThrownBy(() -> service.getCertificateDetail("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ----- download -----

    @Test
    void downloadGivesASummaryPdfWhenNoPdfIsStored() {
        Certificate certificate = registered("GIA", "GIA-123");
        certificate.setFileUrl("https://files.test.local/abc.webp");
        when(certificates.findFirstByReportNumberIgnoreCase("GIA-123")).thenReturn(Optional.of(certificate));

        byte[] pdf = service.downloadCertificate("GIA-123");

        assertThat(new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void aDraftProductsReportNumberIsNotAnswered() {
        Product draft = productWithReport("IGI", "IGI-888");
        draft.setPublished(false);
        when(products.findByLabReportNumberNormalized("IGI-888")).thenReturn(List.of(draft));

        assertThatThrownBy(() -> service.getCertificateDetail("IGI-888"))
                .isInstanceOf(jakarta.persistence.EntityNotFoundException.class);
    }

    @Test
    void downloadStillAnswersForAProductReportNumber() {
        when(products.findByLabReportNumberNormalized("IGI-777"))
                .thenReturn(List.of(productWithReport("IGI", "IGI-777")));

        byte[] pdf = service.downloadCertificate("IGI-777");

        assertThat(new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void onlyAPdfInOurOwnFileStoreIsReadBack() {
        assertThat(service.isInFileStore("https://files.test.local/abc.pdf")).isTrue();
        assertThat(service.isInFileStore("https://elsewhere.test.local/abc.pdf")).isFalse();
        // No network is touched for these: both are refused before any request is made.
        assertThat(service.storedPdf("https://elsewhere.test.local/abc.pdf")).isNull();
        assertThat(service.storedPdf("https://files.test.local/abc.webp")).isNull();
        assertThat(CertificateService.isPdf("https://files.test.local/ABC.PDF?v=2")).isTrue();
    }
}
