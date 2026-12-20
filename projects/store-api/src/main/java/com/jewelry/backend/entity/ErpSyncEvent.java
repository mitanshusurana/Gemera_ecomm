package com.jewelry.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Outbox row for pushing a store document to the ERP.
 *
 * The store must never block a payment on the ERP being reachable, so the
 * order flow only writes a row here (with the JSON snapshot it will send)
 * and ErpSyncService.flush() delivers it later. One row per (order, event
 * type): a sale is posted once, and a credit note once. Old-gold purchases
 * are keyed on the exchange request, advances (Treasure installments) on
 * the installment and repair service invoices (which have no order) on the
 * invoice instead of an order, so the uniqueness covers (order, exchange
 * request, installment, invoice, event type); in PostgreSQL the NULL side
 * never collides.
 */
@Entity
@Table(name = "erp_sync_events",
        uniqueConstraints = @UniqueConstraint(columnNames = {"order_id", "exchange_request_id", "treasure_installment_id", "invoice_id", "event_type"}))
@Getter
@Setter
public class ErpSyncEvent extends BaseEntity {

    public static final String TYPE_SALE = "SALE";
    public static final String TYPE_CREDIT_NOTE = "CREDIT_NOTE";
    public static final String TYPE_OLD_GOLD_PURCHASE = "OLD_GOLD_PURCHASE";
    /** A paid Treasure plan installment: money received in advance of a sale. */
    public static final String TYPE_ADVANCE = "ADVANCE";
    /** Advance money paid back without a sale: a Treasure plan closed early. Keyed on {@code reference}. */
    public static final String TYPE_ADVANCE_REFUND = "ADVANCE_REFUND";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_SENT = "SENT";
    public static final String STATUS_FAILED = "FAILED";

    @ManyToOne
    @JoinColumn(name = "order_id")
    private Order order;

    // Set instead of order for OLD_GOLD_PURCHASE events.
    @ManyToOne
    @JoinColumn(name = "exchange_request_id")
    private ExchangeRequest exchangeRequest;

    // Set instead of order for ADVANCE events (one per paid installment).
    @ManyToOne
    @JoinColumn(name = "treasure_installment_id")
    private TreasureInstallment treasureInstallment;

    // Set instead of order for the SALE of a repair service invoice (kind
    // SERVICE): the invoice belongs to a repair job, not an order.
    @ManyToOne
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    // Business key for events that may repeat per order or have no order at
    // all: the RMA number of a return's credit note, "GC-<code>" for the sale
    // of a gift card (an ADVANCE), "TRS-<account>-CLOSE" for the refund of a
    // closed Treasure plan. Null on the one-per-order rows.
    @Column(length = 64)
    private String reference;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String status = STATUS_PENDING;

    private int attempts;

    @Column(columnDefinition = "TEXT")
    private String lastError;

    // Identifier the ERP returned (invoice_id, voucher_no or purchase_invoice_no).
    private String erpReference;

    @Column(columnDefinition = "TEXT")
    private String payload;

    private LocalDateTime sentAt;
}
