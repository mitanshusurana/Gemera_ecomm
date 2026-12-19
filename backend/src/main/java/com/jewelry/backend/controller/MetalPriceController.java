package com.jewelry.backend.controller;

import com.jewelry.backend.dto.MetalRateBoardDTO;
import com.jewelry.backend.dto.MetalRateHistoryPointDTO;
import com.jewelry.backend.service.MetalRateBoardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public metal rates. {@code /today} is the rate board (locked for the day
 * or live); {@code /history} the locked rates over time.
 */
@RestController
@RequestMapping("/api/v1/metal-prices")
@Tag(name = "Metal rates", description = "Rate of the day and live metal prices in INR per gram")
public class MetalPriceController {

    @Autowired
    MetalRateBoardService boardService;

    @GetMapping("/today")
    @Transactional(readOnly = true)
    @Operation(summary = "Today's rate board (IST): the locked board when one exists, otherwise the live derivation")
    public ResponseEntity<MetalRateBoardDTO> today() {
        return ResponseEntity.ok(boardService.today());
    }

    @GetMapping("/history")
    @Transactional(readOnly = true)
    @Operation(summary = "Locked rates for one metal and purity over the last N days (default 30, max 366)")
    public ResponseEntity<List<MetalRateHistoryPointDTO>> history(
            @RequestParam(defaultValue = "GOLD") String metal,
            @RequestParam(required = false) String purity,
            @RequestParam(required = false) Integer days) {
        return ResponseEntity.ok(boardService.history(metal, purity, days));
    }
}
