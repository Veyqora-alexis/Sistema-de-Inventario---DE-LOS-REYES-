package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.delosreyes.inventario.modules.movements.entity.InventoryMovement;
import com.delosreyes.inventario.modules.movements.repository.InventoryMovementRepository;
import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.products.repository.ProductRepository;
import com.delosreyes.inventario.modules.reports.dto.ValuedInventoryDtos;
import com.delosreyes.inventario.modules.reports.service.ValuedInventoryService;
import com.delosreyes.inventario.shared.exceptions.BusinessException;

/** Inventario valorizado: el stock de cada fecha se reconstruye desde el kardex. */
class ValuedInventoryServiceTest {

    private static List<Object[]> rows(Object[]... r) {
        return new ArrayList<>(List.of(r));
    }

    @Test
    void reconstruyeStockInicialYFinalYCuadra() {
        ProductRepository products = mock(ProductRepository.class);
        InventoryMovementRepository movements = mock(InventoryMovementRepository.class);

        Product p1 = TestData.product(1, "FIL-01", "10.00", 10);   // costo 6.00
        Product p2 = TestData.product(2, "BUJ-02", "5.00", 1);      // costo 3.00, mínimo 2
        when(products.findAllActiveWithCategory()).thenReturn(List.of(p1, p2));

        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 15);

        // Desde el 1/11 hasta hoy: p1 +3 (entró 8, vendió 3 en el período y 2
        // después); p2 −4 (vendió 1, ajuste −3)
        when(movements.netDeltaSince(eq(from.atStartOfDay())))
            .thenReturn(rows(new Object[]{1L, 3L}, new Object[]{2L, -4L}));
        // Después del 15/11: p1 vendió 2 más
        when(movements.netDeltaSince(eq(to.plusDays(1).atStartOfDay())))
            .thenReturn(rows(new Object[]{1L, -2L}));
        when(movements.sumByProductAndType(any(), any())).thenReturn(rows(
            new Object[]{1L, InventoryMovement.Type.ENTRY, 8L, 8L},
            new Object[]{1L, InventoryMovement.Type.SALE, 3L, -3L},
            new Object[]{2L, InventoryMovement.Type.SALE, 1L, -1L},
            new Object[]{2L, InventoryMovement.Type.ADJUSTMENT, 3L, -3L}));

        ValuedInventoryDtos.Report report = new ValuedInventoryService(products, movements).getReport(from, to);

        ValuedInventoryDtos.Row r1 = report.rows().get(0);
        assertThat(r1.initialStock()).isEqualTo(7);
        assertThat(r1.entries()).isEqualTo(8);
        assertThat(r1.sales()).isEqualTo(3);
        assertThat(r1.finalStock()).isEqualTo(12);
        assertThat(r1.value()).isEqualByComparingTo("72.00");

        ValuedInventoryDtos.Row r2 = report.rows().get(1);
        assertThat(r2.initialStock()).isEqualTo(5);
        assertThat(r2.adjustments()).isEqualTo(-3);
        assertThat(r2.finalStock()).isEqualTo(1);
        assertThat(r2.lowStock()).isTrue();

        for (ValuedInventoryDtos.Row r : report.rows()) {
            assertThat(r.initialStock() + r.entries() - r.exits() - r.sales() + r.adjustments())
                .as("cuadre de " + r.code()).isEqualTo(r.finalStock());
        }
        assertThat(report.totalUnits()).isEqualTo(13);
        assertThat(report.totalValue()).isEqualByComparingTo("75.00");
        assertThat(report.lowStockCount()).isEqualTo(1);
    }

    @Test
    void rechazaRangoInvertido() {
        ValuedInventoryService s = new ValuedInventoryService(mock(ProductRepository.class), mock(InventoryMovementRepository.class));
        assertThatThrownBy(() -> s.getReport(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)))
            .isInstanceOf(BusinessException.class);
    }
}
