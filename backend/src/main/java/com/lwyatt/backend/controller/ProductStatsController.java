package com.lwyatt.backend.controller;

import com.lwyatt.backend.service.ProductStats;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
public class ProductStatsController {
    private final ProductStats stats;

    public ProductStatsController(ProductStats stats) {
        this.stats = stats;
    }

    @GetMapping("/api/products/stats")
    public ResponseEntity<ProductStats.Result> summary(@RequestParam(defaultValue = "all") String category) {
        if (!Set.of("all", "game", "gear", "figure", "merch").contains(category)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(stats.query(category));
    }
}
