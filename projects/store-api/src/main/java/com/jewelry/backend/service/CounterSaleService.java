package com.jewelry.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jewelry.backend.dto.AddressDTO;
import com.jewelry.backend.dto.CounterSaleRequest;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.entity.Order;
import com.jewelry.backend.entity.OrderItem;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.repository.AuditLogRepository;
import com.jewelry.backend.repository.OrderItemRepository;
import com.jewelry.backend.repository.OrderRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * A sale made in the shop and paid on the spot (cash, UPI, card or bank
 * transfer). It becomes an ordinary order, so the GST invoice, the ERP sale,
 * stock, returns and reports all work as they do for a web order. The
 * differences: staff enter it, there is no shipping, the customer needs no
 * account, and a piece handed over the counter is DELIVERED at once. An order
 * that holds a made-to-order piece stays PAID until the workshop finishes it.
 */
@Service
public class CounterSaleService {

    private static final Logger LOGGER = Logger.getLogger(CounterSaleService.class.getName());

    public static final String CHANNEL = "COUNTER";
    public static final Set<String> PAYMENT_MODES = Set.of("CASH", "UPI", "CARD", "BANK_TRANSFER");
    /** Rule 114B (PAN) and Section 269ST (no cash) both start here. */
    static final BigDecimal PAN_THRESHOLD = new BigDecimal("200000");
    private static final Pattern PAN_FORMAT = Pattern.compile("[A-Z]{5}[0-9]{4}[A-Z]");
    private static final Pattern GSTIN_FORMAT = Pattern.compile("[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]");

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderItemRepository orderItemRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    CartService cartService;

    @Autowired
    InvoiceService invoiceService;

    @Autowired
    LoyaltyService loyaltyService;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    StockService stockService;

    /** One priced line, after the product was locked and checked. */
    private record Priced(Product product, int quantity, BigDecimal unitPrice, BigDecimal value) {
    }

    /** What the customer is to be told before paying; nothing is saved to produce it. */
    public record Quote(BigDecimal subtotal, BigDecimal discount, BigDecimal tax, BigDecimal total,
                        boolean panRequired, boolean cashAllowed) {
    }

    /**
     * The totals of a sale as {@link #create} would compute them, without
     * saving anything or touching stock. Only the lines and the discount are
     * read, so staff can quote the customer before taking the details.
     */
    @Transactional(readOnly = true)
    public Quote quote(CounterSaleRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new IllegalArgumentException("Add at least one piece to the sale.");
        }
        List<Priced> priced = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (CounterSaleRequest.Line line : request.getLines()) {
            if (line == null || line.getProductId() == null) {
                throw new IllegalArgumentException("Every line needs a product.");
            }
            int quantity = line.getQuantity() == null ? 1 : line.getQuantity();
            if (quantity < 1) {
                throw new IllegalArgumentException("Quantities must be at least 1.");
            }
            Product product = productRepository.findById(line.getProductId())
                    .orElseThrow(() -> new EntityNotFoundException("Product not found"));
            BigDecimal unitPrice = line.getUnitPrice() != null ? money(line.getUnitPrice()) : money(product.getPrice());
            if (unitPrice.signum() <= 0) {
                throw new IllegalArgumentException(product.getName() + " has no price; enter the price charged.");
            }
            BigDecimal value = unitPrice.multiply(BigDecimal.valueOf(quantity));
            subtotal = subtotal.add(value);
            priced.add(new Priced(product, quantity, unitPrice, value));
        }
        subtotal = money(subtotal);
        BigDecimal discount = request.getDiscount() == null ? BigDecimal.ZERO.setScale(2) : money(request.getDiscount());
        if (discount.signum() < 0 || discount.compareTo(subtotal) > 0) {
            throw new IllegalArgumentException("The discount must be between 0 and the value of the pieces.");
        }
        BigDecimal tax = taxOn(priced, subtotal, discount);
        BigDecimal total = subtotal.subtract(discount).add(tax);
        boolean large = total.compareTo(PAN_THRESHOLD) >= 0;
        return new Quote(subtotal, discount, tax, total, large, !large);
    }

    /**
     * Tax as the cart and the invoice work it out: the discount is spread over
     * the lines by value and each line is taxed at its own rate.
     */
    private BigDecimal taxOn(List<Priced> priced, BigDecimal subtotal, BigDecimal discount) {
        BigDecimal tax = BigDecimal.ZERO;
        for (Priced p : priced) {
            BigDecimal proportion = p.value().divide(subtotal, 4, RoundingMode.HALF_UP);
            BigDecimal taxable = p.value().subtract(discount.multiply(proportion)).max(BigDecimal.ZERO);
            tax = tax.add(taxable.multiply(cartService.taxRateFor(p.product())));
        }
        return money(tax);
    }

    @Transactional(rollbackFor = Exception.class)
    public Order create(CounterSaleRequest request, String staffEmail) {
        if (request == null) {
            throw new IllegalArgumentException("The sale is empty.");
        }
        String name = clean(request.getCustomerName());
        if (name == null) {
            throw new IllegalArgumentException("Enter the customer's name.");
        }
        String phone = phoneDigits(request.getCustomerPhone());
        if (phone == null) {
            throw new IllegalArgumentException("Enter the customer's 10-digit mobile number.");
        }
        String mode = request.getPaymentMode() == null ? "" : request.getPaymentMode().trim().toUpperCase();
        if (!PAYMENT_MODES.contains(mode)) {
            throw new IllegalArgumentException("Choose how the customer paid: CASH, UPI, CARD or BANK_TRANSFER.");
        }
        if (request.getLines() == null || request.getLines().isEmpty()) {
            throw new IllegalArgumentException("Add at least one piece to the sale.");
        }

        UUID storeId = request.getStoreId();
        if (storeId != null && !stockService.storeExists(storeId)) {
            throw new IllegalArgumentException("Choose a store from the list.");
        }

        List<Priced> priced = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int makingDays = 0;
        for (CounterSaleRequest.Line line : request.getLines()) {
            if (line == null || line.getProductId() == null) {
                throw new IllegalArgumentException("Every line needs a product.");
            }
            int quantity = line.getQuantity() == null ? 1 : line.getQuantity();
            if (quantity < 1) {
                throw new IllegalArgumentException("Quantities must be at least 1.");
            }
            Product product = productRepository.findByIdWithPessimisticWrite(line.getProductId())
                    .orElseThrow(() -> new EntityNotFoundException("Product not found"));
            BigDecimal unitPrice = line.getUnitPrice() != null ? money(line.getUnitPrice()) : money(product.getPrice());
            if (unitPrice.signum() <= 0) {
                throw new IllegalArgumentException(product.getName() + " has no price; enter the price charged.");
            }
            // Main stock is checked here; a store's own count is checked when it is taken, below.
            if (storeId == null && product.getStock() != null && product.getStock() < quantity) {
                throw new IllegalArgumentException("Only " + product.getStock() + " of " + product.getName()
                        + " in stock; the sale asks for " + quantity + ".");
            }
            BigDecimal value = unitPrice.multiply(BigDecimal.valueOf(quantity));
            subtotal = subtotal.add(value);
            makingDays = Math.max(makingDays, ProductRulesService.makingDays(product));
            priced.add(new Priced(product, quantity, unitPrice, value));
        }
        subtotal = money(subtotal);

        BigDecimal discount = request.getDiscount() == null ? BigDecimal.ZERO.setScale(2) : money(request.getDiscount());
        if (discount.signum() < 0 || discount.compareTo(subtotal) > 0) {
            throw new IllegalArgumentException("The discount must be between 0 and the value of the pieces.");
        }

        BigDecimal tax = taxOn(priced, subtotal, discount);
        BigDecimal total = subtotal.subtract(discount).add(tax);

        String pan = identifier(request.getBuyerPan());
        String gstin = identifier(request.getBuyerGstin());
        if (pan != null && !PAN_FORMAT.matcher(pan).matches()) {
            throw new IllegalArgumentException("The PAN must be 10 characters in the form AAAAA9999A.");
        }
        if (gstin != null && !GSTIN_FORMAT.matcher(gstin).matches()) {
            throw new IllegalArgumentException("The GSTIN must be 15 characters, e.g. 08AAAAA9999A1Z5.");
        }
        if (total.compareTo(PAN_THRESHOLD) >= 0) {
            if (pan == null) {
                throw new IllegalArgumentException(
                        "A PAN is required for purchases of Rs 2,00,000 or more (Income-tax Rule 114B).");
            }
            if ("CASH".equals(mode)) {
                throw new IllegalArgumentException(
                        "Cash cannot be accepted for a sale of Rs 2,00,000 or more (Income-tax Act Section 269ST).");
            }
        }

        String email = clean(request.getCustomerEmail());
        String addressJson = addressJson(name, phone, clean(request.getState()));

        Order order = new Order();
        // Link the sale to the customer's account when the e-mail is one, so it
        // shows in their order history and earns points; never create an account.
        order.setUser(email == null ? null : userRepository.findByEmail(email.toLowerCase()).orElse(null));
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setChannel(CHANNEL);
        order.setCounterStoreId(storeId);
        order.setSubtotal(subtotal);
        order.setDiscount(discount);
        order.setTax(tax);
        order.setShipping(BigDecimal.ZERO.setScale(2));
        order.setTotal(total);
        order.setGiftCardAmount(BigDecimal.ZERO.setScale(2));
        order.setTreasureAmount(BigDecimal.ZERO.setScale(2));
        order.setLoyaltyPointsRedeemed(0);
        order.setLoyaltyDiscount(BigDecimal.ZERO.setScale(2));
        order.setPaymentMethod(mode);
        order.setPaymentReference(clean(request.getPaymentReference()));
        order.setShippingMethod(CHANNEL);
        order.setShippingAddress(addressJson);
        order.setBillingAddress(addressJson);
        order.setBuyerPan(pan);
        order.setBuyerGstin(gstin);
        String note = clean(request.getNote());
        order.setInternalNotes("Counter sale by " + (staffEmail == null ? "staff" : staffEmail)
                + (note == null ? "" : ". " + note));
        if (makingDays > 0) {
            // Paid now, made afterwards: the workshop has until dispatchBy.
            order.setStatus("PAID");
            order.setDispatchBy(LocalDate.now().plusDays(makingDays));
            order.setEstimatedDelivery(LocalDate.now().plusDays(makingDays));
        } else {
            order.setStatus("DELIVERED");
            order.setDeliveredAt(LocalDateTime.now());
            order.setEstimatedDelivery(LocalDate.now());
        }

        Order saved = orderRepository.save(order);
        for (Priced p : priced) {
            // Every check has passed: take the pieces out of stock (the rows are locked).
            // A made-to-order piece has no stock anywhere. A sale at a store takes
            // from that store's count and refuses when it holds fewer; otherwise
            // the main stock goes down.
            if (ProductRulesService.isMadeToOrder(p.product())) {
                // nothing on a shelf to take
            } else if (storeId != null) {
                stockService.sellFromStore(p.product().getId(), storeId, p.quantity());
            } else if (p.product().getStock() != null) {
                p.product().setStock(p.product().getStock() - p.quantity());
                productRepository.save(p.product());
            }
            OrderItem item = new OrderItem();
            item.setOrder(saved);
            item.setProduct(p.product());
            item.setDescription(p.product().getName());
            item.setQuantity(p.quantity());
            item.setPrice(p.unitPrice());
            item.setUnitCost(p.product().getCostPrice());
            item.setMakingDays(ProductRulesService.isMadeToOrder(p.product())
                    ? ProductRulesService.makingDays(p.product()) : null);
            orderItemRepository.save(item);
            saved.getItems().add(item);
        }

        loyaltyService.earnForOrder(saved);
        invoiceService.issueAfterCommit(saved);
        audit(staffEmail, "Counter sale " + saved.getOrderNumber() + ": " + priced.size() + " line(s), Rs "
                + total.toPlainString() + ", " + mode + ".");
        LOGGER.info("Counter sale " + saved.getOrderNumber() + " recorded (" + saved.getStatus() + ", total " + total + ")");
        return saved;
    }

    private String addressJson(String name, String phone, String state) {
        AddressDTO address = new AddressDTO();
        int space = name.indexOf(' ');
        address.setFirstName(space < 0 ? name : name.substring(0, space));
        address.setLastName(space < 0 ? "" : name.substring(space + 1).trim());
        address.setPhone(phone);
        address.setState(state);
        address.setCountry("India");
        try {
            return objectMapper.writeValueAsString(address);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the customer's details", e);
        }
    }

    private void audit(String staffEmail, String details) {
        AuditLog log = new AuditLog();
        log.setEventType("COUNTER_SALE");
        log.setDetails(details.length() > 250 ? details.substring(0, 247) + "..." : details);
        log.setUserEmail(staffEmail == null ? "system" : staffEmail);
        auditLogRepository.save(log);
    }

    /** Ten digits of an Indian mobile number, or null when the input is not one. */
    static String phoneDigits(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        return digits.matches("[6-9][0-9]{9}") ? digits : null;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String identifier(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : cleaned.replace(" ", "").toUpperCase();
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
