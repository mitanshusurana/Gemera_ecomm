package com.jewelry.backend.dto;

import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.Map;

@Data
public class OrderItemDTO {
    private UUID id;
    /** Null for a custom line (accepted quote for a made-to-order piece); read {@code description} then. */
    private ProductDTO product;
    private String description;
    private int quantity;
    private BigDecimal price;
    private Map<String, Object> options;
    /** Making time in days when the piece was bought made to order; null for a stocked piece. */
    private Integer makingDays;
}
