package com.jewelry.backend.dto;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;

@Data
public class OrderDTO {
    private UUID id;
    private String orderNumber;
    private List<OrderItemDTO> items;
    private BigDecimal total;
    private BigDecimal subtotal;
    private BigDecimal tax;
    private BigDecimal shipping;
    private BigDecimal discount;
    private String appliedCoupon;
    private String appliedGiftCard;
    private BigDecimal giftCardAmount;

    // Treasure plan balance applied (a payment) and loyalty points burned (a discount inside `discount`).
    private UUID appliedTreasureAccountId;
    private BigDecimal treasureAmount;
    private Integer loyaltyPointsRedeemed;
    private BigDecimal loyaltyDiscount;

    private String status;
    private LocalDate estimatedDelivery;
    private String trackingNumber;
    private String internalNotes;
    private AddressDTO shippingAddress;
    private AddressDTO billingAddress;
    private String paymentMethod;
    private String shippingMethod;
    private String razorpayOrderId;
    /** Null or WEB for the storefront, COUNTER for a sale entered in the shop. */
    private String channel;
    private String paymentReference;
    /** The shop a counter sale took its pieces from; null for the main stock. */
    private java.util.UUID counterStoreId;
    /** Set when the order holds a made-to-order piece: the day it should leave the workshop. */
    private LocalDate dispatchBy;

    // Buyer tax identifiers captured at checkout (GST invoice, Rule 114B).
    private String buyerGstin;
    private String buyerPan;

    // GST tax invoice, null until the order becomes eligible (see InvoiceService).
    private String invoiceNumber;
    private LocalDate invoiceDate;

    // ERP outbox state of the SALE event; all null when no invoice exists yet.
    private String erpSyncStatus;
    private String erpReference;
    private String erpLastError;

    // Refund bookkeeping (REFUNDED / CANCELLED after online payment).
    private String razorpayRefundId;
    private BigDecimal refundedAmount;

    // The quote this order was created from, when any.
    private UUID rfqId;
    private String rfqNumber;

    // Returns: when the order was delivered (window start) and the RMAs raised on it.
    private LocalDateTime deliveredAt;
    private List<String> returnNumbers;

    // Admin order flow (OPERATIONS-CONTRACT.md section 3)
    private String customerEmail;
    private String customerName;
    private List<String> nextStatuses; // from OrderService.ALLOWED_TRANSITIONS
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
