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
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The certificate register and the public verification lookup.
 *
 * Staff keep the register from the back office (create, update, delete; each
 * lands in the audit log). A customer's lookup answers from the register
 * first; when no certificate is registered under the number it falls back to
 * the product that carries that lab report number.
 */
@Service
public class CertificateService {

    private static final Logger LOG = Logger.getLogger(CertificateService.class.getName());

    /** Longest value a plain String column takes. */
    static final int MAX_TEXT = 255;
    /** Lab names and report numbers are short; this keeps the audit line and the list tidy. */
    static final int MAX_SHORT_TEXT = 100;
    /** A scanned report is a few megabytes; this bounds what the download reads back from storage. */
    static final int MAX_FILE_BYTES = 20 * 1024 * 1024;

    @Autowired
    CertificateRepository certificateRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    EntityMapper entityMapper;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    AccessService access;

    /** Public base URL of the file store (what StorageService prefixes to every upload). */
    @Value("${cloudflare.r2.public-url:}")
    String storagePublicUrl;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    // ------------------------------------------------------------------
    // Public verification
    // ------------------------------------------------------------------

    public Certificate getCertificate(String reportNumber) {
        return findCertificate(reportNumber)
                .orElseThrow(() -> new RuntimeException("Certificate not found"));
    }

    /**
     * Verification lookup (OPERATIONS-CONTRACT.md section 2): the
     * {@code certificates} table first; when it misses, the report number is
     * matched against {@code Product.labReportNumber} (case-insensitive,
     * trimmed) and the detail is built from the product. 404 only when both miss.
     */
    @Transactional(readOnly = true)
    public CertificateDetailDTO getCertificateDetail(String reportNumber) {
        String normalized = normalize(reportNumber);

        Optional<Certificate> certificate = findCertificate(normalized);
        if (certificate.isPresent()) {
            return fromRegister(certificate.get());
        }
        return fromProduct(productWithReport(normalized));
    }

    private static String normalize(String reportNumber) {
        String normalized = reportNumber == null ? "" : reportNumber.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("A report number is required.");
        }
        return normalized;
    }

    /** The registered certificate under this number, ignoring case and surrounding spaces. */
    private Optional<Certificate> findCertificate(String reportNumber) {
        if (reportNumber == null || reportNumber.isBlank()) {
            return Optional.empty();
        }
        return certificateRepository.findFirstByReportNumberIgnoreCase(reportNumber.trim());
    }

    private Product productWithReport(String normalized) {
        // A draft is not on sale yet, so its report number is not public either.
        List<Product> products = productRepository.findByLabReportNumberNormalized(normalized).stream()
                .filter(p -> !Boolean.FALSE.equals(p.getPublished()))
                .toList();
        if (products.isEmpty()) {
            throw new EntityNotFoundException("Certificate not found");
        }
        return products.get(0);
    }

    /** A registered certificate, with its product link when that product is still on sale. */
    private CertificateDetailDTO fromRegister(Certificate certificate) {
        CertificateDetailDTO dto = entityMapper.toCertificateDetailDTO(certificate);
        Product product = linkedProduct(certificate);
        // A draft has no public page, so the verify page must not link to it.
        if (product != null && !Boolean.FALSE.equals(product.getPublished())) {
            dto.setProductId(product.getId());
            if (dto.getProductName() == null || dto.getProductName().isBlank()) {
                dto.setProductName(product.getName());
            }
        }
        return dto;
    }

    static CertificateDetailDTO fromProduct(Product product) {
        CertificateDetailDTO dto = new CertificateDetailDTO();
        dto.setProductId(product.getId());
        dto.setReportNumber(product.getLabReportNumber() == null ? null : product.getLabReportNumber().trim());
        dto.setLab(product.getCertificateLab());
        dto.setProductName(product.getName());

        BigDecimal carat = product.getCaratWeight() != null
                ? product.getCaratWeight()
                : product.getTotalCaratWeight();
        dto.setCarat(carat == null ? null : carat.doubleValue());

        dto.setColor(firstText(product.getColorTradeTerm(), product.getColorHue()));
        dto.setClarity(product.getClarity());
        dto.setCut(product.getCut());
        dto.setShape(product.getShape());

        String image = product.getCertificateImage();
        if ((image == null || image.isBlank())
                && product.getImages() != null && !product.getImages().isEmpty()) {
            image = product.getImages().get(0);
        }
        dto.setImageUrl(image);
        return dto;
    }

    private static String firstText(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return (fallback == null || fallback.isBlank()) ? null : fallback;
    }

    /**
     * The PDF behind "Download" on the verify page. A registered certificate
     * whose uploaded file is a PDF is served as stored. Everything else (an
     * image upload, no upload, or a number that only a product carries) gets a
     * one-page summary of the record, because the storefront saves the answer
     * as a PDF. Not transactional: reading the file back must not hold a
     * database connection.
     */
    public byte[] downloadCertificate(String reportNumber) {
        String normalized = normalize(reportNumber);

        Optional<Certificate> certificate = findCertificate(normalized);
        if (certificate.isPresent()) {
            byte[] stored = storedPdf(certificate.get().getFileUrl());
            if (stored != null) {
                return stored;
            }
            return summaryPdf(fromRegister(certificate.get()));
        }
        return summaryPdf(fromProduct(productWithReport(normalized)));
    }

    /**
     * The uploaded file's bytes when it is a PDF in our own file store; null
     * when there is none, it is an image, it lives elsewhere or it cannot be
     * read. Only URLs under the store's public base are ever fetched, so a
     * certificate cannot make the server call an arbitrary address.
     */
    byte[] storedPdf(String fileUrl) {
        if (!isPdf(fileUrl) || !isInFileStore(fileUrl)) {
            return null;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(fileUrl.trim()))
                    .timeout(Duration.ofSeconds(30)).GET().build();
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    LOG.warning("Certificate file store answered " + response.statusCode());
                    return null;
                }
                byte[] bytes = body.readNBytes(MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES || !looksLikePdf(bytes)) {
                    return null;
                }
                return bytes;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Stored certificate file could not be read", e);
            return null;
        }
    }

    boolean isInFileStore(String fileUrl) {
        if (fileUrl == null || storagePublicUrl == null || storagePublicUrl.isBlank()) {
            return false;
        }
        String base = storagePublicUrl.trim();
        if (!base.endsWith("/")) {
            base = base + "/";
        }
        return fileUrl.trim().startsWith(base);
    }

    private static boolean looksLikePdf(byte[] bytes) {
        return bytes.length > 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
    }

    /** Lower-case extension of a URL's path (without the dot), or "" when it has none. */
    static String extensionOf(String url) {
        if (url == null) {
            return "";
        }
        String path = url.trim().toLowerCase(Locale.ROOT);
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        return dot > slash ? path.substring(dot + 1) : "";
    }

    static boolean isPdf(String url) {
        return "pdf".equals(extensionOf(url));
    }

    private static byte[] summaryPdf(CertificateDetailDTO detail) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfWriter.getInstance(document, out);
            document.open();

            document.add(new Paragraph("Laboratory report record"));
            document.add(new Paragraph("The details we hold for this report. This page is our own record, "
                    + "not the laboratory's document; the grading can be confirmed with the laboratory "
                    + "using the report number."));
            document.add(new Paragraph(" "));
            addLine(document, "Report number", detail.getReportNumber());
            addLine(document, "Laboratory", detail.getLab());
            addLine(document, "Date issued", detail.getDateIssued());
            addLine(document, "Piece", detail.getProductName());
            addLine(document, "Carat", detail.getCarat());
            addLine(document, "Colour", detail.getColor());
            addLine(document, "Clarity", detail.getClarity());
            addLine(document, "Cut", detail.getCut());
            addLine(document, "Shape", detail.getShape());

            document.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Error generating PDF", e);
        }
    }

    /** One "label: value" line; a detail that was never recorded is left out rather than printed as "null". */
    private static void addLine(Document document, String label, Object value) throws DocumentException {
        if (value == null || value.toString().isBlank()) {
            return;
        }
        document.add(new Paragraph(label + ": " + value));
    }

    // ------------------------------------------------------------------
    // Back office: the register
    // ------------------------------------------------------------------

    /** Newest first; {@code search} matches any part of the report number, ignoring case. */
    @Transactional(readOnly = true)
    public Page<CertificateDTO> list(String search, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 200);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        String term = search == null ? "" : search.trim();
        Page<Certificate> found = term.isEmpty()
                ? certificateRepository.findAll(pageable)
                : certificateRepository.findByReportNumberContainingIgnoreCase(term, pageable);
        return found.map(this::toDTO);
    }

    @Transactional(readOnly = true)
    public CertificateDTO get(UUID id) {
        return toDTO(find(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public CertificateDTO create(CertificateDTO request) {
        Certificate certificate = new Certificate();
        apply(certificate, request);
        Certificate saved = certificateRepository.save(certificate);
        audit("CERTIFICATE_CREATE", "Added certificate " + describe(saved) + ".");
        return toDTO(saved);
    }

    /** Replaces every editable field: a value the request leaves out is cleared. */
    @Transactional(rollbackFor = Exception.class)
    public CertificateDTO update(UUID id, CertificateDTO request) {
        Certificate certificate = find(id);
        apply(certificate, request);
        Certificate saved = certificateRepository.save(certificate);
        audit("CERTIFICATE_UPDATE", "Updated certificate " + describe(saved) + ".");
        return toDTO(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(UUID id) {
        Certificate certificate = find(id);
        String what = describe(certificate);
        certificateRepository.delete(certificate);
        audit("CERTIFICATE_DELETE", "Deleted certificate " + what + ".");
    }

    private Certificate find(UUID id) {
        return certificateRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Certificate not found"));
    }

    /** Validates the request and copies it onto the certificate. Nothing is changed when a rule fails first. */
    private void apply(Certificate certificate, CertificateDTO request) {
        if (request == null) {
            throw new IllegalArgumentException("The certificate details are required.");
        }
        String lab = text(request.getLab(), "The laboratory", MAX_SHORT_TEXT);
        if (lab == null) {
            throw new IllegalArgumentException("The laboratory is required.");
        }
        String reportNumber = text(request.getReportNumber(), "The report number", MAX_SHORT_TEXT);
        if (reportNumber == null) {
            throw new IllegalArgumentException("The report number is required.");
        }
        // The number is part of the verify page's address, so it cannot carry characters that split a URL.
        for (char c : new char[] {'/', '\\', '?', '#', '%'}) {
            if (reportNumber.indexOf(c) >= 0) {
                throw new IllegalArgumentException("The report number cannot contain / \\ ? # or %.");
            }
        }
        Optional<Certificate> sameNumber = certificateRepository.findFirstByReportNumberIgnoreCase(reportNumber);
        if (sameNumber.isPresent() && !sameNumber.get().getId().equals(certificate.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A certificate with report number " + sameNumber.get().getReportNumber() + " is already registered.");
        }

        String dateIssued = isoDate(request.getDateIssued());
        String productName = text(request.getProductName(), "The description", MAX_TEXT);
        Double carat = request.getCarat();
        if (carat != null && (carat.isNaN() || carat.isInfinite() || carat <= 0)) {
            throw new IllegalArgumentException("The carat weight must be greater than zero.");
        }
        String color = text(request.getColor(), "The colour", MAX_TEXT);
        String clarity = text(request.getClarity(), "The clarity", MAX_TEXT);
        String cut = text(request.getCut(), "The cut", MAX_TEXT);
        String shape = text(request.getShape(), "The shape", MAX_TEXT);
        String fileUrl = fileUrl(request.getFileUrl());
        Product product = requestedProduct(request);

        certificate.setLab(lab);
        certificate.setReportNumber(reportNumber);
        certificate.setDateIssued(dateIssued);
        certificate.setProductName(productName);
        certificate.setCarat(carat);
        certificate.setColor(color);
        certificate.setClarity(clarity);
        certificate.setCut(cut);
        certificate.setShape(shape);
        certificate.setFileUrl(fileUrl);
        // The verify page shows a picture; a PDF cannot be one.
        certificate.setImageUrl(fileUrl != null && !isPdf(fileUrl) ? fileUrl : null);
        certificate.setProductId(product == null ? null : product.getId());
    }

    /** Trimmed text, null when empty; refused when longer than the column. */
    private static String text(String value, String label, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new IllegalArgumentException(label + " can be at most " + max + " characters.");
        }
        return trimmed;
    }

    /** The verify page formats this as a date, so only a real ISO date is stored. */
    private static String isoDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("The issue date must be a date like 2024-03-31.");
        }
    }

    /** The URL the upload endpoint returned: a web address ending in a PDF or picture extension. */
    private static String fileUrl(String value) {
        String url = text(value, "The certificate file address", MAX_TEXT);
        if (url == null) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        String extension = extensionOf(url);
        boolean web = lower.startsWith("https://") || lower.startsWith("http://");
        boolean supported = extension.equals("pdf") || extension.equals("jpg") || extension.equals("jpeg")
                || extension.equals("png") || extension.equals("webp");
        if (!web || !supported) {
            throw new IllegalArgumentException("The certificate file must be a PDF, JPEG, PNG or WebP uploaded from this screen.");
        }
        return url;
    }

    /** The product a request links to: by SKU when one is given, otherwise by id; null for no link. */
    private Product requestedProduct(CertificateDTO request) {
        String sku = request.getProductSku() == null ? "" : request.getProductSku().trim();
        if (!sku.isEmpty()) {
            return productRepository.findFirstBySkuIgnoreCase(sku)
                    .orElseThrow(() -> new IllegalArgumentException("No product has the SKU " + sku + "."));
        }
        UUID productId = request.getProductId();
        if (productId == null) {
            return null;
        }
        return productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("The linked product no longer exists."));
    }

    /** The linked product, or null when there is no link or the product has since been deleted. */
    private Product linkedProduct(Certificate certificate) {
        UUID productId = certificate.getProductId();
        if (productId == null) {
            return null;
        }
        return productRepository.findById(productId).orElse(null);
    }

    public CertificateDTO toDTO(Certificate certificate) {
        CertificateDTO dto = new CertificateDTO();
        dto.setId(certificate.getId());
        dto.setReportNumber(certificate.getReportNumber());
        dto.setLab(certificate.getLab());
        dto.setDateIssued(certificate.getDateIssued());
        dto.setProductName(certificate.getProductName());
        dto.setCarat(certificate.getCarat());
        dto.setColor(certificate.getColor());
        dto.setClarity(certificate.getClarity());
        dto.setCut(certificate.getCut());
        dto.setShape(certificate.getShape());
        dto.setFileUrl(certificate.getFileUrl());
        dto.setImageUrl(certificate.getImageUrl());
        dto.setCreatedAt(certificate.getCreatedAt());
        dto.setUpdatedAt(certificate.getUpdatedAt());
        Product product = linkedProduct(certificate);
        if (product != null) {
            dto.setProductId(product.getId());
            dto.setProductSku(product.getSku());
            dto.setLinkedProductName(product.getName());
        }
        return dto;
    }

    /** What the audit line calls a certificate: its lab and report number, nothing about a customer. */
    private static String describe(Certificate certificate) {
        return certificate.getLab() + " report " + certificate.getReportNumber();
    }

    private void audit(String type, String details) {
        AuditLog log = new AuditLog();
        log.setEventType(type);
        // audit_logs.details is a varchar(255); a long line must not fail the action.
        log.setDetails(details.length() > 250 ? details.substring(0, 247) + "..." : details);
        log.setUserEmail(access.currentEmailOr("system"));
        auditLogRepository.save(log);
    }
}
