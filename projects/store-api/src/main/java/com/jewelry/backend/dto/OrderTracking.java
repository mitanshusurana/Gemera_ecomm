package com.jewelry.backend.dto;

import lombok.Data;
import java.time.LocalDate;

@Data
public class OrderTracking {
    private String orderId;
    private String orderNumber;
    private String status;
    private LocalDate estimatedDelivery;
    private String trackingNumber;
}
