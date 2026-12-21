package com.jewelry.backend.controller;

import com.jewelry.backend.dto.CounterSaleRequest;
import com.jewelry.backend.dto.OrderDTO;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.service.CounterSaleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * Sales made in the shop. The order it creates is read, invoiced and
 * refunded through the ordinary order endpoints.
 */
@RestController
@RequestMapping("/api/v1/admin/counter-sales")
@Tag(name = "Admin Counter Sales", description = "A sale made in the shop and paid on the spot")
public class AdminCounterSaleController {

    @Autowired
    CounterSaleService counterSaleService;

    @Autowired
    EntityMapper entityMapper;

    @PostMapping("/quote")
    @PreAuthorize("@access.has('orders.write')")
    @Operation(summary = "Totals of a counter sale (subtotal, discount, GST, total) without saving anything")
    public ResponseEntity<CounterSaleService.Quote> quote(@RequestBody CounterSaleRequest request) {
        return ResponseEntity.ok(counterSaleService.quote(request));
    }

    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    @PreAuthorize("@access.has('orders.write')")
    @Operation(summary = "Record a counter sale; returns the order it created")
    public ResponseEntity<OrderDTO> create(@RequestBody CounterSaleRequest request, Principal principal) {
        return ResponseEntity.ok(entityMapper.toOrderDTO(
                counterSaleService.create(request, principal == null ? null : principal.getName())));
    }
}
