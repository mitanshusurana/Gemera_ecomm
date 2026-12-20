package com.jewelry.backend.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Optional body of the admin POST /api/v1/treasure/accounts/{id}/close: what
 * the shop paid back to the customer when it closed the plan. The money
 * itself moves outside the software (bank transfer, UPI or cash); this
 * records it and sends it to the ERP. Absent or zero means nothing was paid
 * back.
 */
@Data
public class TreasureCloseRequest {
    private BigDecimal refundAmount;
    /** BANK_TRANSFER, UPI or CASH. */
    private String refundMode;
    /** Bank or UPI reference of the payment. */
    private String refundReference;
    /** Day the money was paid; today when absent. */
    private LocalDate refundDate;
    private String note;
}
