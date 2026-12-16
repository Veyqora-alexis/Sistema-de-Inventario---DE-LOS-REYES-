package com.delosreyes.inventario.modules.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Inventario valorizado (PB14). Los nombres coinciden con
 * ValuedInventoryRow / ValuedInventoryReport del frontend (api.types.ts).
 *
 * Cuadre de cada fila:
 *   initialStock + entries - exits - sales + adjustments = finalStock
 * (adjustments es con signo: positivo si el conteo físico subió el stock).
 */
public final class ValuedInventoryDtos {

    private ValuedInventoryDtos() {}

    public record Row(
        Long productId,
        String code,
        String name,
        String category,
        BigDecimal costPrice,
        int minimumStock,
        int initialStock,
        long entries,
        long exits,
        long sales,
        long adjustments,
        int finalStock,
        BigDecimal value,
        boolean lowStock
    ) {}

    public record Report(
        LocalDate from,
        LocalDate to,
        List<Row> rows,
        int productCount,
        int lowStockCount,
        long totalUnits,
        BigDecimal totalValue
    ) {}
}
