package com.razor.api.dto;

import com.razor.api.model.Product;
import java.math.BigDecimal;
import java.util.UUID;

/** Produto do balcao como o painel consome. */
public record ProductResponse(UUID id, String name, BigDecimal price, boolean active,
                              boolean trackStock, int stockQuantity, int minStock, boolean lowStock,
                              String commissionMode, BigDecimal commissionPercent) {

    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getId(), p.getName(), p.getPrice(), p.isActive(),
                p.isTrackStock(), p.getStockQuantity(), p.getMinStock(), p.isLowStock(),
                p.getCommissionMode() == null ? "BARBEIRO" : p.getCommissionMode(), p.getCommissionPercent());
    }
}
