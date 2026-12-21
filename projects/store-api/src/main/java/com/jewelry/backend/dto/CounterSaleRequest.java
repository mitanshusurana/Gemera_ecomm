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
    /** The custom-design enquiry this sale settles, if any; it is closed when the sale is recorded. */
    private UUID inquiryId;

    @Data
    public static class Line {
        /** The catalogue piece sold; absent for a custom piece, which needs a description and a price. */
        private UUID productId;
        private Integer quantity;
        /** Price charged per piece before tax; the product's price when absent. Required for a custom piece. */
        private BigDecimal unitPrice;
        /** What a custom piece is: printed on the invoice. Ignored for a catalogue piece. */
        private String description;
        /** Days the workshop needs for a custom piece that is still to be made; absent or 0 when it is handed over now. */
        private Integer makingDays;
    }
}
