package com.jewelry.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jewelry.backend.dto.AddressDTO;
import com.jewelry.backend.entity.ErpSyncEvent;
import com.jewelry.backend.entity.ExchangeRequest;
import com.jewelry.backend.entity.GiftCard;
import com.jewelry.backend.entity.Invoice;
import com.jewelry.backend.entity.InvoiceLine;
import com.jewelry.backend.entity.Order;
import com.jewelry.backend.entity.RepairJob;
import com.jewelry.backend.entity.TreasureChestAccount;
import com.jewelry.backend.entity.TreasureInstallment;
import com.jewelry.backend.entity.User;
import com.jewelry.backend.repository.ErpSyncEventRepository;
import com.jewelry.backend.repository.ExchangeRequestRepository;
import com.jewelry.backend.repository.GiftCardRepository;
import com.jewelry.backend.repository.InvoiceRepository;
import com.jewelry.backend.repository.OrderRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Outbox that pushes store invoices (sales, including repair service
 * invoices), refunds (credit notes), old gold purchases and Treasure plan
 * installments (advances) to the ERP's e-commerce integration endpoints.
 *
 * Writing the event is part of the order flow; delivering it is not. The
 * scheduler retries failed deliveries every five minutes, except after a
 * 409 (the ERP disagrees with our totals), which needs a human: those rows
 * wait for the admin's "sync now". With no ERP_BASE_URL / ERP_API_KEY the
 * rows simply accumulate as PENDING until the integration is switched on.
 */
@Service
public class ErpSyncService {

    private static final Logger LOGGER = Logger.getLogger(ErpSyncService.class.getName());

    static final int MAX_ATTEMPTS = 30;
    static final String NOT_CONFIGURED = "ERP integration is not configured";
    static final String SALES_PATH = "/api/v1/integrations/ecommerce/sales";
    static final String CREDIT_NOTES_PATH = "/api/v1/integrations/ecommerce/credit-notes";
    static final String OLD_GOLD_PATH = "/api/v1/integrations/ecommerce/old-gold-purchases";
    static final String ADVANCES_PATH = "/api/v1/integrations/ecommerce/advances";
    static final String ADVANCE_REFUNDS_PATH = "/api/v1/integrations/ecommerce/advance-refunds";
    // lastError prefix that marks a totals mismatch (HTTP 409); flush() skips these.
    private static final String CONFLICT_PREFIX = "HTTP 409";

    @Value("${erp.base-url:}")
    private String baseUrl;

    @Value("${erp.api-key:}")
    private String apiKey;

    @Autowired
    ErpSyncEventRepository eventRepository;

    @Autowired
    InvoiceRepository invoiceRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    GiftCardRepository giftCardRepository;

    @Autowired
    ExchangeRequestRepository exchangeRequestRepository;

    @Autowired
    ObjectMapper objectMapper;

    private volatile RestClient restClient;
    private final AtomicBoolean unconfiguredLogged = new AtomicBoolean(false);

    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
    }

    // ------------------------------------------------------------------
    // Enqueue
    // ------------------------------------------------------------------

    /** Records the sale for the ERP; called once, right after the invoice is created. Idempotent. */
    @Transactional(rollbackFor = Exception.class)
    public ErpSyncEvent enqueueSale(Order order, Invoice invoice) {
        Optional<ErpSyncEvent> existing = eventRepository.findByOrderIdAndEventType(order.getId(), ErpSyncEvent.TYPE_SALE);
        if (existing.isPresent()) {
            return existing.get();
        }
        ErpSyncEvent event = newEvent(order, ErpSyncEvent.TYPE_SALE, salePayload(order, invoice));
        return eventRepository.save(event);
    }

    /**
     * Records a credit note against the order's invoice. Nothing is queued
     * when the order has no invoice (nothing to reverse in the ERP).
     * {@code refund_paid} is the money actually returned through Razorpay
     * (order.refundedAmount, 0 for COD / gift-card / Treasure settlements),
     * so the ERP posts a refund voucher only for what really went back.
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<ErpSyncEvent> enqueueCreditNote(Order order, BigDecimal amount, String reason) {
        Optional<Invoice> invoice = invoiceRepository.findByOrderId(order.getId());
        if (invoice.isEmpty()) {
            return Optional.empty();
        }
        Optional<ErpSyncEvent> existing = eventRepository.findByOrderIdAndEventType(order.getId(), ErpSyncEvent.TYPE_CREDIT_NOTE);
        if (existing.isPresent()) {
            return existing;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", order.getOrderNumber());
        body.put("invoice_no", invoice.get().getInvoiceNumber());
        body.put("amount", money(amount));
        body.put("reason", reason == null || reason.isBlank() ? "Refund" : reason.trim());
        body.put("date", LocalDate.now(InvoiceService.INDIA).toString());
        body.put("refund_paid", money(order.getRefundedAmount()));
        putRefundMode(body, order);
        ErpSyncEvent event = newEvent(order, ErpSyncEvent.TYPE_CREDIT_NOTE, toJson(body));
        return Optional.of(eventRepository.save(event));
    }

    /**
     * Credit note for one return (RMA): keyed on the RMA number so an order
     * can carry several partial returns. {@code refundPaid} is what went back
     * through the gateway (0 for store credit and exchanges). Empty when the
     * order has no invoice.
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<ErpSyncEvent> enqueueReturnCreditNote(Order order, String rmaNumber, BigDecimal amount,
                                                          BigDecimal refundPaid, String reason) {
        Optional<Invoice> invoice = invoiceRepository.findByOrderId(order.getId());
        if (invoice.isEmpty() || rmaNumber == null || rmaNumber.isBlank()) {
            return Optional.empty();
        }
        Optional<ErpSyncEvent> existing = eventRepository.findByReferenceAndEventType(rmaNumber, ErpSyncEvent.TYPE_CREDIT_NOTE);
        if (existing.isPresent()) {
            return existing;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", rmaNumber);
        body.put("invoice_no", invoice.get().getInvoiceNumber());
        body.put("amount", money(amount));
        body.put("reason", reason == null || reason.isBlank() ? "Return " + rmaNumber : reason.trim());
        body.put("date", LocalDate.now(InvoiceService.INDIA).toString());
        body.put("refund_paid", money(refundPaid));
        putRefundMode(body, order);
        ErpSyncEvent event = newEvent(order, ErpSyncEvent.TYPE_CREDIT_NOTE, toJson(body));
        event.setReference(rmaNumber);
        return Optional.of(eventRepository.save(event));
    }

    /**
     * Records a PAID Treasure plan installment as an advance receipt for the
     * ERP; called from TreasurePlanService.applyPayment. Idempotent per
     * installment.
     */
    @Transactional(rollbackFor = Exception.class)
    public ErpSyncEvent enqueueAdvance(TreasureInstallment installment) {
        Optional<ErpSyncEvent> existing = eventRepository.findByTreasureInstallmentIdAndEventType(
                installment.getId(), ErpSyncEvent.TYPE_ADVANCE);
        if (existing.isPresent()) {
            return existing.get();
        }
        ErpSyncEvent event = newEvent(null, ErpSyncEvent.TYPE_ADVANCE, advancePayload(installment));
        event.setTreasureInstallment(installment);
        return eventRepository.save(event);
    }

    /**
     * A counter sale is refunded over the counter the way it was paid, so the
     * credit note says how ("Cash", "UPI", ...) and the ERP takes the money
     * from the matching ledger. Web orders carry no mode: their refunds leave
     * the settlement account.
     */
    private static void putRefundMode(Map<String, Object> body, Order order) {
        if (!notBlank(order.getRazorpayPaymentId())) {
            String mode = counterPaymentMode(order.getPaymentMethod());
            if (mode != null) {
                body.put("refund_mode", mode);
            }
        }
    }

    /** The ERP reference of a gift card's value: "GC-" and the card code. */
    public static String giftCardReference(String code) {
        return "GC-" + (code == null ? "" : code.trim().toUpperCase());
    }

    /**
     * True when money was taken for the card: one bought on the storefront, or
     * one issued by staff and paid for at the counter. Cards the shop gave
     * away, cards for old gold and store credit for a return carry no money.
     */
    static boolean giftCardWasPaidFor(GiftCard card) {
        if (card == null) {
            return false;
        }
        if (GiftCard.SOURCE_PURCHASE.equals(card.getSource())) {
            return true;
        }
        return GiftCard.SOURCE_ADMIN.equals(card.getSource()) && counterPaymentMode(card.getPaymentMode()) != null;
    }

    /** True for a card issued by staff and marked as given away by the shop. */
    static boolean giftCardWasGiven(GiftCard card) {
        return card != null && GiftCard.SOURCE_ADMIN.equals(card.getSource())
                && GiftCardService.PAYMENT_FREE.equalsIgnoreCase(card.getPaymentMode() == null ? "" : card.getPaymentMode().trim());
    }

    /**
     * Records the sale of a gift card as an advance receipt: money taken
     * before any sale exists. Queued for a card bought on the storefront and
     * for one staff issued against a counter payment; never for a card the
     * shop gave away, one for old gold or store credit for a return.
     * Idempotent per card.
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<ErpSyncEvent> enqueueGiftCardSale(GiftCard card) {
        if (!giftCardWasPaidFor(card) || !notBlank(card.getCode())
                || card.getInitialAmount() == null || card.getInitialAmount().signum() <= 0) {
            return Optional.empty();
        }
        String reference = giftCardReference(card.getCode());
        Optional<ErpSyncEvent> existing = eventRepository.findByReferenceAndEventType(reference, ErpSyncEvent.TYPE_ADVANCE);
        if (existing.isPresent()) {
            return existing;
        }
        ErpSyncEvent event = newEvent(null, ErpSyncEvent.TYPE_ADVANCE, giftCardSalePayload(card, reference));
        event.setReference(reference);
        return Optional.of(eventRepository.save(event));
    }

    /**
     * Records money paid back to the customer when a Treasure plan is closed
     * early: the reverse of the plan's advance receipts. Nothing is queued
     * for a zero amount. Idempotent per plan.
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<ErpSyncEvent> enqueueAdvanceRefund(TreasureChestAccount account, BigDecimal amount,
                                                       String mode, String paymentReference, LocalDate paidOn) {
        if (account == null || account.getId() == null || amount == null || amount.signum() <= 0) {
            return Optional.empty();
        }
        String reference = "TRS-" + account.getId() + "-CLOSE";
        Optional<ErpSyncEvent> existing = eventRepository.findByReferenceAndEventType(reference, ErpSyncEvent.TYPE_ADVANCE_REFUND);
        if (existing.isPresent()) {
            return existing;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", reference);
        body.put("customer", customerBlock(account.getUser()));
        body.put("amount", money(amount));
        body.put("date", (paidOn == null ? LocalDate.now(InvoiceService.INDIA) : paidOn).toString());
        body.put("mode", notBlank(mode) ? mode.trim() : "Bank transfer");
        body.put("reference", notBlank(paymentReference) ? paymentReference.trim() : null);
        body.put("scheme", "Treasure plan " + account.getId());
        ErpSyncEvent event = newEvent(null, ErpSyncEvent.TYPE_ADVANCE_REFUND, toJson(body));
        event.setReference(reference);
        return Optional.of(eventRepository.save(event));
    }

    /**
     * Records the RCM purchase of a customer's old gold for the ERP; called
     * when the exchange request is credited. Idempotent per request.
     */
    @Transactional(rollbackFor = Exception.class)
    public ErpSyncEvent enqueueOldGoldPurchase(ExchangeRequest request) {
        Optional<ErpSyncEvent> existing = eventRepository.findByExchangeRequestIdAndEventType(
                request.getId(), ErpSyncEvent.TYPE_OLD_GOLD_PURCHASE);
        if (existing.isPresent()) {
            return existing.get();
        }
        ErpSyncEvent event = newEvent(null, ErpSyncEvent.TYPE_OLD_GOLD_PURCHASE, oldGoldPayload(request));
        event.setExchangeRequest(request);
        return eventRepository.save(event);
    }

    /**
     * Records a repair job's service invoice (kind SERVICE) as a sale for
     * the ERP: the same endpoint as an order's invoice, keyed on the invoice
     * because the job has no order. Idempotent per invoice; while the row
     * has not been sent, the payload is refreshed on every call so a payment
     * that completes after the invoice was issued (a job delivered before
     * it was paid) still travels with it. Empty for any other invoice.
     */
    @Transactional(rollbackFor = Exception.class)
    public Optional<ErpSyncEvent> enqueueServiceInvoice(Invoice invoice) {
        if (invoice == null || invoice.getId() == null || invoice.kind() != Invoice.Kind.SERVICE
                || invoice.getRepairJob() == null) {
            return Optional.empty();
        }
        Optional<ErpSyncEvent> existing = eventRepository.findByInvoiceIdAndEventType(invoice.getId(), ErpSyncEvent.TYPE_SALE);
        if (existing.isPresent()) {
            ErpSyncEvent event = existing.get();
            if (!ErpSyncEvent.STATUS_SENT.equals(event.getStatus())) {
                String payload = serviceInvoicePayload(invoice);
                if (!payload.equals(event.getPayload())) {
                    event.setPayload(payload);
                    return Optional.of(eventRepository.save(event));
                }
            }
            return existing;
        }
        ErpSyncEvent event = newEvent(null, ErpSyncEvent.TYPE_SALE, serviceInvoicePayload(invoice));
        event.setInvoice(invoice);
        return Optional.of(eventRepository.save(event));
    }

    /** Admin action for one service invoice: send its SALE now, ignoring the attempt cap and the 409 hold. */
    public void syncServiceInvoiceNow(UUID invoiceId) {
        if (!isConfigured()) {
            throw new IllegalStateException(NOT_CONFIGURED + ". Set ERP_BASE_URL and ERP_API_KEY on the API.");
        }
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found"));
        ErpSyncEvent event = enqueueServiceInvoice(invoice)
                .orElseThrow(() -> new IllegalArgumentException("Only a repair service invoice is posted this way."));
        if (!ErpSyncEvent.STATUS_SENT.equals(event.getStatus())) {
            deliver(event);
        }
    }

    /** Admin action for one exchange request: send its OLD_GOLD_PURCHASE now, ignoring the attempt cap. */
    public void syncExchangeNow(UUID exchangeRequestId) {
        if (!isConfigured()) {
            throw new IllegalStateException(NOT_CONFIGURED + ". Set ERP_BASE_URL and ERP_API_KEY on the API.");
        }
        ExchangeRequest request = exchangeRequestRepository.findById(exchangeRequestId)
                .orElseThrow(() -> new EntityNotFoundException("Exchange request not found"));
        if (!ExchangeRequest.STATUS_CREDITED.equals(request.getStatus())) {
            throw new IllegalArgumentException("Only a credited exchange is posted to the ERP.");
        }
        ErpSyncEvent event = eventRepository.findByExchangeRequestIdAndEventType(
                        exchangeRequestId, ErpSyncEvent.TYPE_OLD_GOLD_PURCHASE)
                .orElseGet(() -> enqueueOldGoldPurchase(request));
        if (!ErpSyncEvent.STATUS_SENT.equals(event.getStatus())) {
            deliver(event);
        }
    }

    /** The outbox row for an exchange request, if any (admin detail view). */
    @Transactional(readOnly = true)
    public Optional<ErpSyncEvent> findExchangeEvent(UUID exchangeRequestId) {
        return eventRepository.findByExchangeRequestIdAndEventType(exchangeRequestId, ErpSyncEvent.TYPE_OLD_GOLD_PURCHASE);
    }

    private ErpSyncEvent newEvent(Order order, String type, String payload) {
        ErpSyncEvent event = new ErpSyncEvent();
        event.setOrder(order);
        event.setEventType(type);
        event.setStatus(ErpSyncEvent.STATUS_PENDING);
        event.setAttempts(0);
        event.setPayload(payload);
        if (!isConfigured()) {
            event.setLastError(NOT_CONFIGURED);
        }
        return event;
    }

    // ------------------------------------------------------------------
    // Delivery
    // ------------------------------------------------------------------

    /** Scheduled delivery of everything still owed to the ERP, oldest first. */
    @Scheduled(fixedDelay = 300000, initialDelay = 60000)
    public void flush() {
        if (!isConfigured()) {
            if (unconfiguredLogged.compareAndSet(false, true)) {
                LOGGER.info(NOT_CONFIGURED + " (ERP_BASE_URL / ERP_API_KEY); outbox events stay PENDING.");
            }
            return;
        }
        List<ErpSyncEvent> due = eventRepository.findDeliverable(
                List.of(ErpSyncEvent.STATUS_PENDING, ErpSyncEvent.STATUS_FAILED), MAX_ATTEMPTS);
        for (ErpSyncEvent event : due) {
            if (event.getLastError() != null && event.getLastError().startsWith(CONFLICT_PREFIX)) {
                continue; // a totals mismatch does not fix itself; wait for syncNow
            }
            try {
                deliver(event);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "ERP sync of event " + event.getId() + " threw", e);
            }
        }
    }

    /**
     * Admin action: send the order's SALE (queuing it first if the invoice
     * exists but no event does) and then any outstanding CREDIT_NOTE,
     * ignoring the attempt cap and the 409 hold.
     */
    public void syncNow(UUID orderId) {
        if (!isConfigured()) {
            throw new IllegalStateException(NOT_CONFIGURED + ". Set ERP_BASE_URL and ERP_API_KEY on the API.");
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("Order not found"));
        Invoice invoice = invoiceRepository.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "The order has no tax invoice yet; it is issued once the order is paid "
                                + "(or shipped, for cash on delivery)."));

        ErpSyncEvent sale = eventRepository.findByOrderIdAndEventType(orderId, ErpSyncEvent.TYPE_SALE)
                .orElseGet(() -> enqueueSale(order, invoice));
        if (!ErpSyncEvent.STATUS_SENT.equals(sale.getStatus())) {
            deliver(sale);
        }
        eventRepository.findByOrderIdAndEventType(orderId, ErpSyncEvent.TYPE_CREDIT_NOTE)
                .filter(e -> !ErpSyncEvent.STATUS_SENT.equals(e.getStatus()))
                .ifPresent(this::deliver);
    }

    /**
     * One HTTP round trip and the resulting state change. Not transactional
     * on purpose: the call may take seconds and must not hold a connection.
     */
    private void deliver(ErpSyncEvent event) {
        String type = event.getEventType();
        boolean oldGold = ErpSyncEvent.TYPE_OLD_GOLD_PURCHASE.equals(type);
        boolean advance = ErpSyncEvent.TYPE_ADVANCE.equals(type);
        String path = ErpSyncEvent.TYPE_SALE.equals(type) ? SALES_PATH
                : oldGold ? OLD_GOLD_PATH
                : advance ? ADVANCES_PATH
                : ErpSyncEvent.TYPE_ADVANCE_REFUND.equals(type) ? ADVANCE_REFUNDS_PATH
                : CREDIT_NOTES_PATH;
        String referenceKey = ErpSyncEvent.TYPE_SALE.equals(type) ? "invoice_id"
                : oldGold ? "purchase_invoice_no"
                : "voucher_no";
        event.setAttempts(event.getAttempts() + 1);
        try {
            ResponseEntity<String> response = client().post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(event.getPayload() == null ? "{}" : event.getPayload())
                    .retrieve()
                    .toEntity(String.class);
            String body = response.getBody() == null ? "" : response.getBody();
            JsonNode node = body.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(body);
            if (!"success".equalsIgnoreCase(node.path("status").asText())) {
                fail(event, "HTTP " + response.getStatusCode().value() + " without status=success: " + abbreviate(body));
            } else {
                String reference = node.path(referenceKey).asText(null);
                event.setStatus(ErpSyncEvent.STATUS_SENT);
                event.setErpReference(reference == null || reference.isBlank() ? null : reference);
                event.setSentAt(LocalDateTime.now());
                event.setLastError(null);
                if (oldGold && event.getExchangeRequest() != null) {
                    recordPurchaseRef(event.getExchangeRequest().getId(), event.getErpReference());
                }
                LOGGER.info("ERP accepted " + event.getEventType() + " for " + label(event) + " as " + reference);
            }
        } catch (RestClientResponseException e) {
            // 409 = totals mismatch: recorded with the ERP's detail and held
            // for manual retry; every other status retries on schedule.
            fail(event, "HTTP " + e.getStatusCode().value() + ": " + abbreviate(e.getResponseBodyAsString()));
        } catch (Exception e) {
            fail(event, e.getClass().getSimpleName() + ": " + abbreviate(e.getMessage()));
        }
        eventRepository.save(event);
    }

    private void fail(ErpSyncEvent event, String error) {
        event.setStatus(ErpSyncEvent.STATUS_FAILED);
        event.setLastError(error);
        LOGGER.warning("ERP sync " + event.getEventType() + " for " + label(event)
                + " failed (attempt " + event.getAttempts() + "): " + error);
    }

    private static String label(ErpSyncEvent event) {
        if (event.getOrder() != null) {
            return "order " + event.getOrder().getOrderNumber();
        }
        if (event.getExchangeRequest() != null) {
            return "exchange " + event.getExchangeRequest().getRequestNumber();
        }
        if (event.getTreasureInstallment() != null) {
            return "treasure installment " + event.getTreasureInstallment().getId();
        }
        if (event.getInvoice() != null) {
            return "service invoice " + event.getInvoice().getInvoiceNumber();
        }
        if (event.getReference() != null) {
            return event.getReference();
        }
        return "?";
    }

    /** Stores the purchase invoice number the ERP issued on the exchange request (own transaction; deliver() has none). */
    private void recordPurchaseRef(UUID exchangeRequestId, String purchaseRef) {
        if (purchaseRef == null) {
            return;
        }
        try {
            exchangeRequestRepository.findById(exchangeRequestId).ifPresent(request -> {
                request.setErpPurchaseRef(purchaseRef);
                exchangeRequestRepository.save(request);
            });
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not store ERP purchase ref on exchange " + exchangeRequestId, e);
        }
    }

    private RestClient client() {
        RestClient current = restClient;
        if (current == null) {
            synchronized (this) {
                if (restClient == null) {
                    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
                    factory.setConnectTimeout(Duration.ofSeconds(10));
                    factory.setReadTimeout(Duration.ofSeconds(30));
                    String base = baseUrl.trim();
                    while (base.endsWith("/")) {
                        base = base.substring(0, base.length() - 1);
                    }
                    restClient = RestClient.builder()
                            .baseUrl(base)
                            .requestFactory(factory)
                            .defaultHeader("X-Api-Key", apiKey.trim())
                            .build();
                }
                current = restClient;
            }
        }
        return current;
    }

    // ------------------------------------------------------------------
    // Payloads
    // ------------------------------------------------------------------

    private String salePayload(Order order, Invoice invoice) {
        AddressDTO address = parseAddress(order.getBillingAddress());
        if (address == null) {
            address = parseAddress(order.getShippingAddress());
        }

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", invoice.getBuyerName());
        customer.put("email", order.getUser() == null ? null : order.getUser().getEmail());
        String phone = address != null && notBlank(address.getPhone()) ? address.getPhone().trim()
                : (order.getUser() == null ? null : order.getUser().getPhone());
        customer.put("phone", phone);
        customer.put("gstin", invoice.getBuyerGstin());
        customer.put("pan", invoice.getBuyerPan());
        customer.put("state_code", invoice.getBuyerStateCode() != null ? invoice.getBuyerStateCode() : invoice.getPlaceOfSupply());
        customer.put("address_line1", address == null ? null : address.getStreet());
        customer.put("city", address == null ? null : address.getCity());
        customer.put("pincode", address == null ? null : address.getZipCode());

        List<Map<String, Object>> lines = new ArrayList<>();
        for (InvoiceLine line : invoice.getLines()) {
            if (InvoiceService.isShippingLine(line)) {
                continue; // travels as other_charges
            }
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("description", line.getDescription());
            l.put("sku", line.getSku());
            // Null when the product is not mapped; the ERP then books the sale without a stock movement.
            l.put("material_code", line.getErpMaterialCode());
            l.put("hsn_sac_code", line.getHsnCode());
            l.put("quantity", line.getQuantity());
            l.put("taxable_value", money(line.getTaxableValue()));
            l.put("gst_rate", money(line.getGstRate()));
            lines.add(l);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("taxable", money(invoice.getTaxableValue()));
        totals.put("cgst", money(invoice.getCgst()));
        totals.put("sgst", money(invoice.getSgst()));
        totals.put("igst", money(invoice.getIgst()));
        totals.put("grand_total", money(invoice.getGrandTotal()));

        // A gift card issued for old gold is not money the customer paid; it
        // is metal the shop bought (already posted as an RCM purchase). The
        // ERP nets it against the invoice as exchange credit, so it leaves
        // the payment and travels in its own block.
        Map<String, Object> exchangeCredit = exchangeCredit(order);
        BigDecimal creditAmount = exchangeCredit == null ? BigDecimal.ZERO : (BigDecimal) exchangeCredit.get("amount");

        // Treasure plan money was received earlier as ADVANCE receipts, so
        // it is not part of this invoice's payment; the ERP sets the advance
        // off against the invoice from its own advance_applied block.
        BigDecimal treasureAmount = money(order.getTreasureAmount());
        Map<String, Object> advanceApplied = null;
        if (treasureAmount.signum() > 0 && order.getAppliedTreasureAccountId() != null) {
            advanceApplied = new LinkedHashMap<>();
            advanceApplied.put("amount", treasureAmount);
            advanceApplied.put("reference", "TRS-" + order.getAppliedTreasureAccountId());
        }

        // Any other gift card is not new money either. A card bought online
        // reached the ERP as an advance from its buyer, and store credit for
        // a return sits on the customer as a credit: both are set off from
        // the gift_card_applied block. A card issued by staff carries no
        // money the ERP knows of, so that part of the invoice stays open for
        // the accountant (counter receipt or discount).
        BigDecimal cardAmount = exchangeCredit != null || order.getGiftCardAmount() == null
                ? BigDecimal.ZERO : money(order.getGiftCardAmount()).max(BigDecimal.ZERO);
        Map<String, Object> giftCardApplied = cardAmount.signum() > 0 ? giftCardApplied(order, cardAmount) : null;
        Map<String, Object> giftCardGiven = cardAmount.signum() > 0 && giftCardApplied == null
                ? giftCardGiven(order, cardAmount) : null;

        Map<String, Object> payment = null;
        if (!InvoiceService.isCashOnDelivery(order)) {
            BigDecimal paid = money(invoice.getGrandTotal()).subtract(creditAmount).subtract(treasureAmount)
                    .subtract(cardAmount);
            String mode = notBlank(order.getRazorpayPaymentId()) ? "Razorpay" : counterPaymentMode(order.getPaymentMethod());
            if (paid.signum() > 0 && mode != null) {
                payment = new LinkedHashMap<>();
                payment.put("mode", mode);
                payment.put("reference", notBlank(order.getRazorpayPaymentId()) ? order.getRazorpayPaymentId().trim()
                        : (notBlank(order.getPaymentReference()) ? order.getPaymentReference().trim() : null));
                payment.put("amount", paid);
                payment.put("date", invoice.getInvoiceDate() == null ? LocalDate.now(InvoiceService.INDIA).toString()
                        : invoice.getInvoiceDate().toString());
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", order.getOrderNumber());
        body.put("invoice_no", invoice.getInvoiceNumber());
        body.put("invoice_date", invoice.getInvoiceDate() == null ? null : invoice.getInvoiceDate().toString());
        body.put("customer", customer);
        body.put("place_of_supply", invoice.getPlaceOfSupply());
        body.put("lines", lines);
        // Untaxed charges: shipping plus any positive round-off. The round-off
        // is where a fee the order never itemised (gift wrap) ends up, and the
        // ERP recomputes the tax from the lines and refuses a total it cannot
        // explain, so that amount has to travel as a charge, not vanish.
        BigDecimal roundOff = money(invoice.getRoundOff());
        BigDecimal otherCharges = money(invoice.getShipping())
                .add(roundOff.signum() > 0 ? roundOff : BigDecimal.ZERO);
        body.put("other_charges", money(otherCharges));
        body.put("totals", totals);
        if (exchangeCredit != null || advanceApplied != null || giftCardApplied != null || giftCardGiven != null) {
            // Settled wholly by exchange credit / advance / gift card: no payment block at all.
            if (payment != null) {
                body.put("payment", payment);
            }
            if (exchangeCredit != null) {
                body.put("exchange_credit", exchangeCredit);
            }
            if (advanceApplied != null) {
                body.put("advance_applied", advanceApplied);
            }
            if (giftCardApplied != null) {
                body.put("gift_card_applied", giftCardApplied);
            }
            if (giftCardGiven != null) {
                body.put("gift_card_given", giftCardGiven);
            }
        } else {
            body.put("payment", payment);
        }
        return toJson(body);
    }

    /**
     * Body for POST /api/v1/integrations/ecommerce/sales for a repair
     * service invoice. A repair collects no address, so the customer's state
     * is the seller's (supply at the counter, CGST + SGST). Each line is a
     * service (SAC, no material code) that the ERP books as service income
     * rather than material sales. The payment block is present only once the
     * job is fully paid: the mode and reference are what the job recorded
     * (Razorpay online, or cash / UPI / card entered by staff).
     */
    private String serviceInvoicePayload(Invoice invoice) {
        RepairJob job = invoice.getRepairJob();

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", notBlank(invoice.getBuyerName()) ? invoice.getBuyerName()
                : (notBlank(job.getCustomerName()) ? job.getCustomerName().trim() : "Customer"));
        customer.put("email", notBlank(job.getEmail()) ? job.getEmail().trim() : null);
        customer.put("phone", notBlank(job.getPhone()) ? job.getPhone().trim() : null);
        customer.put("gstin", null);
        customer.put("pan", null);
        String state = invoice.getPlaceOfSupply() != null ? invoice.getPlaceOfSupply()
                : (invoice.getBuyerStateCode() != null ? invoice.getBuyerStateCode() : invoice.getSellerStateCode());
        customer.put("state_code", state);
        customer.put("address_line1", null);
        customer.put("city", null);
        customer.put("pincode", null);

        List<Map<String, Object>> lines = new ArrayList<>();
        for (InvoiceLine line : invoice.getLines()) {
            Map<String, Object> l = new LinkedHashMap<>();
            String description = line.getDescription() == null ? "" : line.getDescription().trim();
            l.put("description", description.startsWith("Service - ") ? description : "Service - " + description);
            l.put("sku", null);
            l.put("material_code", null);
            l.put("hsn_sac_code", line.getHsnCode());
            l.put("quantity", line.getQuantity() <= 0 ? 1 : line.getQuantity());
            l.put("taxable_value", money(line.getTaxableValue()));
            l.put("gst_rate", money(line.getGstRate()));
            l.put("is_service", Boolean.TRUE);
            lines.add(l);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("taxable", money(invoice.getTaxableValue()));
        totals.put("cgst", money(invoice.getCgst()));
        totals.put("sgst", money(invoice.getSgst()));
        totals.put("igst", money(invoice.getIgst()));
        totals.put("grand_total", money(invoice.getGrandTotal()));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", job.getJobNumber());
        body.put("invoice_no", invoice.getInvoiceNumber());
        body.put("invoice_date", invoice.getInvoiceDate() == null ? null : invoice.getInvoiceDate().toString());
        body.put("customer", customer);
        body.put("place_of_supply", state);
        body.put("lines", lines);
        body.put("other_charges", BigDecimal.ZERO.setScale(2));
        body.put("totals", totals);
        if (InvoiceService.isFullyPaid(job) && money(invoice.getGrandTotal()).signum() > 0) {
            Map<String, Object> payment = new LinkedHashMap<>();
            payment.put("mode", paymentModeLabel(job.getPaymentMode()));
            payment.put("reference", notBlank(job.getPaymentReference()) ? job.getPaymentReference().trim() : null);
            payment.put("amount", money(invoice.getGrandTotal()));
            payment.put("date", invoice.getInvoiceDate() == null ? LocalDate.now(InvoiceService.INDIA).toString()
                    : invoice.getInvoiceDate().toString());
            body.put("payment", payment);
        }
        return toJson(body);
    }

    /** The ERP's payment mode label for what the repair job recorded; a missing mode is a counter (cash) payment. */
    static String paymentModeLabel(RepairJob.PaymentMode mode) {
        if (mode == null) {
            return "Cash";
        }
        switch (mode) {
            case RAZORPAY:
                return "Razorpay";
            case CASH:
                return "Cash";
            case UPI:
                return "UPI";
            case CARD:
                return "Card";
            default:
                return "Other";
        }
    }

    /**
     * Body for POST /api/v1/integrations/ecommerce/advances: one paid
     * Treasure installment. The customer block has the same shape as the
     * sale's; address fields are null because an installment carries none.
     */
    private String advancePayload(TreasureInstallment installment) {
        TreasureChestAccount account = installment.getAccount();
        User user = account == null ? null : account.getUser();

        Map<String, Object> customer = new LinkedHashMap<>();
        String first = user == null || user.getFirstName() == null ? "" : user.getFirstName().trim();
        String last = user == null || user.getLastName() == null ? "" : user.getLastName().trim();
        String name = (first + " " + last).trim();
        customer.put("name", name.isEmpty() ? (user == null ? null : user.getEmail()) : name);
        customer.put("email", user == null ? null : user.getEmail());
        customer.put("phone", user == null ? null : user.getPhone());
        customer.put("gstin", null);
        customer.put("pan", null);
        customer.put("state_code", null);
        customer.put("address_line1", null);
        customer.put("city", null);
        customer.put("pincode", null);

        boolean gateway = TreasureInstallment.METHOD_RAZORPAY.equals(installment.getMethod())
                && notBlank(installment.getRazorpayPaymentId());
        LocalDateTime paidAt = installment.getPaidAt() != null ? installment.getPaidAt() : LocalDateTime.now();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", "TRS-" + (account == null ? "?" : account.getId()) + "-" + installment.getInstallmentNumber());
        body.put("customer", customer);
        body.put("amount", money(installment.getAmount()));
        body.put("date", paidAt.toLocalDate().toString());
        body.put("mode", gateway ? "Razorpay" : "Cash");
        body.put("reference", gateway ? installment.getRazorpayPaymentId().trim() : null);
        body.put("scheme", "Treasure plan " + (account == null ? "?" : account.getId()));
        return toJson(body);
    }

    /**
     * {amount, reference, purchase_ref} when the order was (partly) paid with
     * a gift card whose source is EXCHANGE; null for every other order.
     */
    private Map<String, Object> exchangeCredit(Order order) {
        if (!notBlank(order.getAppliedGiftCard()) || order.getGiftCardAmount() == null
                || order.getGiftCardAmount().signum() <= 0) {
            return null;
        }
        Optional<GiftCard> card = giftCardRepository.findByCodeIgnoreCase(order.getAppliedGiftCard().trim());
        if (card.isEmpty() || !GiftCard.SOURCE_EXCHANGE.equals(card.get().getSource())) {
            return null;
        }
        ExchangeRequest request = card.get().getExchangeRequestId() == null ? null
                : exchangeRequestRepository.findById(card.get().getExchangeRequestId()).orElse(null);
        Map<String, Object> credit = new LinkedHashMap<>();
        credit.put("amount", money(order.getGiftCardAmount()));
        credit.put("reference", request == null ? order.getAppliedGiftCard() : request.getRequestNumber());
        credit.put("purchase_ref", request == null ? null : request.getErpPurchaseRef());
        return credit;
    }

    /**
     * {amount, reference, holder} when the order was (partly) paid with a gift
     * card bought online or issued as store credit for a return; null for a
     * card issued by staff, an unknown card, or an old-gold card (which
     * travels as exchange credit). The holder of a bought card is its buyer;
     * store credit has no holder block, so the ERP sets it off on the
     * customer of this sale.
     */
    private Map<String, Object> giftCardApplied(Order order, BigDecimal amount) {
        if (!notBlank(order.getAppliedGiftCard())) {
            return null;
        }
        Optional<GiftCard> found = giftCardRepository.findByCodeIgnoreCase(order.getAppliedGiftCard().trim());
        if (found.isEmpty()) {
            return null;
        }
        GiftCard card = found.get();
        boolean paidFor = giftCardWasPaidFor(card);
        if (!paidFor && !GiftCard.SOURCE_RETURN.equals(card.getSource())) {
            return null;
        }
        Map<String, Object> applied = new LinkedHashMap<>();
        applied.put("amount", amount);
        applied.put("reference", giftCardReference(card.getCode() == null ? order.getAppliedGiftCard() : card.getCode()));
        if (paidFor && notBlank(giftCardPayerEmail(card))) {
            applied.put("holder", giftCardBuyer(card));
        }
        return applied;
    }

    /**
     * {amount, reference} when the order was (partly) paid with a card the
     * shop gave away: the ERP books that part as an expense and settles the
     * invoice by it. Null for every other card.
     */
    private Map<String, Object> giftCardGiven(Order order, BigDecimal amount) {
        if (!notBlank(order.getAppliedGiftCard())) {
            return null;
        }
        Optional<GiftCard> found = giftCardRepository.findByCodeIgnoreCase(order.getAppliedGiftCard().trim());
        if (found.isEmpty() || !giftCardWasGiven(found.get())) {
            return null;
        }
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("amount", amount);
        given.put("reference", giftCardReference(found.get().getCode() == null ? order.getAppliedGiftCard() : found.get().getCode()));
        return given;
    }

    /**
     * Whose money the card is: the buyer of a card bought online, or the
     * person a staff-issued card was made out to (the counter takes no other
     * detail of who paid).
     */
    private static String giftCardPayerEmail(GiftCard card) {
        String email = GiftCard.SOURCE_PURCHASE.equals(card.getSource()) ? card.getPurchaserEmail() : card.getRecipientEmail();
        return email == null ? null : email.trim().toLowerCase();
    }

    /** Customer block for whoever paid for a gift card: the e-mail, and the name when staff typed one. */
    private static Map<String, Object> giftCardBuyer(GiftCard card) {
        String email = giftCardPayerEmail(card);
        boolean staffIssued = GiftCard.SOURCE_ADMIN.equals(card.getSource());
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", staffIssued && notBlank(card.getRecipientName()) ? card.getRecipientName().trim()
                : (notBlank(email) ? email : "Gift card buyer"));
        customer.put("email", notBlank(email) ? email : null);
        customer.put("phone", null);
        customer.put("gstin", null);
        customer.put("pan", null);
        customer.put("state_code", null);
        customer.put("address_line1", null);
        customer.put("city", null);
        customer.put("pincode", null);
        return customer;
    }

    /** Body for POST /api/v1/integrations/ecommerce/advances: the sale of one gift card. */
    private String giftCardSalePayload(GiftCard card, String reference) {
        boolean gateway = notBlank(card.getRazorpayPaymentId());
        String counterMode = counterPaymentMode(card.getPaymentMode());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", reference);
        body.put("customer", giftCardBuyer(card));
        body.put("amount", money(card.getInitialAmount()));
        body.put("date", LocalDate.now(InvoiceService.INDIA).toString());
        body.put("mode", gateway ? "Razorpay" : (counterMode != null ? counterMode : "Cash"));
        body.put("reference", gateway ? card.getRazorpayPaymentId().trim()
                : (notBlank(card.getPaymentReference()) ? card.getPaymentReference().trim() : null));
        body.put("scheme", "Gift card " + card.getCode());
        return toJson(body);
    }

    /** Customer block (same shape as the sale's) for a user with no address at hand. */
    private static Map<String, Object> customerBlock(User user) {
        Map<String, Object> customer = new LinkedHashMap<>();
        String first = user == null || user.getFirstName() == null ? "" : user.getFirstName().trim();
        String last = user == null || user.getLastName() == null ? "" : user.getLastName().trim();
        String name = (first + " " + last).trim();
        customer.put("name", name.isEmpty() ? (user == null ? null : user.getEmail()) : name);
        customer.put("email", user == null ? null : user.getEmail());
        customer.put("phone", user == null ? null : user.getPhone());
        customer.put("gstin", null);
        customer.put("pan", null);
        customer.put("state_code", null);
        customer.put("address_line1", null);
        customer.put("city", null);
        customer.put("pincode", null);
        return customer;
    }

    /**
     * The ERP payment mode of a sale paid at the counter, from the order's
     * payment method; null for every method that is not a counter payment.
     * "Cash" is the one the ERP banks in the cash ledger.
     */
    static String counterPaymentMode(String paymentMethod) {
        if (paymentMethod == null) {
            return null;
        }
        return switch (paymentMethod.trim().toUpperCase()) {
            case "CASH" -> "Cash";
            case "UPI" -> "UPI";
            case "CARD" -> "Card";
            case "BANK_TRANSFER" -> "Bank transfer";
            default -> null;
        };
    }

    /** Body for POST /api/v1/integrations/ecommerce/old-gold-purchases. */
    private String oldGoldPayload(ExchangeRequest request) {
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", request.getCustomerName());
        customer.put("email", request.getEmail());
        customer.put("phone", request.getPhone());
        customer.put("pan", request.getPan());
        customer.put("state_code", request.getStateCode());
        customer.put("address_line1", null);
        customer.put("city", null);
        customer.put("pincode", null);

        BigDecimal purity = request.getAssayedPurityFraction() != null ? request.getAssayedPurityFraction()
                : request.getDeclaredPurityFraction();
        BigDecimal netWeight = request.getAssayedNetWeightGrams() != null ? request.getAssayedNetWeightGrams()
                : request.getDeclaredWeightGrams();
        BigDecimal grossWeight = request.getDeclaredWeightGrams() != null ? request.getDeclaredWeightGrams() : netWeight;
        BigDecimal rate = request.getAssayedRatePerGram() != null ? request.getAssayedRatePerGram()
                : request.getQuotedRatePerGram();
        BigDecimal value = request.getFinalValue() != null ? request.getFinalValue() : request.getQuotedValue();

        String description = "Old gold exchange " + request.getRequestNumber();
        if (notBlank(request.getItemDescription())) {
            description += ": " + abbreviate(request.getItemDescription().trim());
        } else if (notBlank(request.getDeclaredPurity())) {
            description += ": " + request.getDeclaredPurity() + " " + request.getMetal().toLowerCase();
        }

        LocalDateTime creditedAt = request.getCreditedAt() != null ? request.getCreditedAt() : LocalDateTime.now();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("external_ref", request.getRequestNumber());
        body.put("purchase_date", creditedAt.toLocalDate().toString());
        body.put("customer", customer);
        body.put("metal", request.getMetal());
        body.put("purity", purity == null ? null : purity.setScale(3, RoundingMode.HALF_UP));
        body.put("gross_weight", grossWeight == null ? null : grossWeight.setScale(3, RoundingMode.HALF_UP));
        body.put("net_weight", netWeight == null ? null : netWeight.setScale(3, RoundingMode.HALF_UP));
        body.put("rate_per_gram", money(rate));
        body.put("value", money(value));
        body.put("description", description);
        return toJson(body);
    }

    private String toJson(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException("Could not serialise ERP payload", e);
        }
    }

    private AddressDTO parseAddress(String json) {
        if (json == null || json.isBlank() || "null".equals(json.trim())) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AddressDTO.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String trimmed = s.trim();
        return trimmed.length() > 2000 ? trimmed.substring(0, 2000) + "..." : trimmed;
    }
}
