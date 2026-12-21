package com.jewelry.backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Body of POST /api/v1/admin/counter-sales: a sale made in the shop and paid
 * on the spot. Rules are checked in CounterSaleService.
 */
@Data
public class CounterSaleRequest {
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    /** Buyer's state name when it is not the shop's own; decides CGST/SGST or IGST. */
    private String state;
    private List<Line> lines;
    /** The shop the pieces are taken from; absent means the main (warehouse) stock. */
    private UUID storeId;
    /** Rupees taken off the whole bill before tax. */
    private BigDecimal discount;
    /** CASH, UPI, CARD or BANK_TRANSFER. */
    private String paymentMode;
    /** UPI, card slip or bank reference. */
    private String paymentReference;
    private String buyerPan;
    private String buyerGstin;
    private String note;

    @Data
    public static class Line {
        private UUID productId;
        private Integer quantity;
        /** Price charged per piece before tax; the product's price when absent. */
        private BigDecimal unitPrice;
    }
}
