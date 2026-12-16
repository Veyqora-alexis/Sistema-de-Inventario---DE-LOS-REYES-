package com.delosreyes.inventario.shared.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * IgvCalculator — IGV (18 %) INCLUIDO en los precios de venta.
 *
 * Los precios de venta de los productos se registran CON IGV. En una venta el
 * IGV no se suma al final: se desglosa del total. Es la misma fórmula que usa
 * el frontend (src/lib/igv.ts) para la vista previa del punto de venta, así el
 * total que ve el cajero es el total que se registra.
 *
 *   total S/ 23.60 → base S/ 20.00 → IGV incluido S/ 3.60
 *
 * Antes el backend SUMABA el 18 % encima, y la venta quedaba registrada con
 * un total 18 % mayor que el mostrado en caja.
 */
public final class IgvCalculator {

    public static final BigDecimal IGV_RATE = new BigDecimal("0.18");
    private static final BigDecimal ONE_PLUS_RATE = BigDecimal.ONE.add(IGV_RATE);

    private IgvCalculator() {}

    /** Redondeo a céntimos (HALF_UP, como Math.round del frontend para montos positivos). */
    public static BigDecimal round2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Monto con IGV → monto sin IGV. */
    public static BigDecimal withoutIgv(BigDecimal amountWithIgv) {
        return amountWithIgv.divide(ONE_PLUS_RATE, 2, RoundingMode.HALF_UP);
    }

    /** Parte del monto (que ya incluye IGV) que corresponde al IGV. */
    public static BigDecimal includedIgv(BigDecimal amountWithIgv) {
        BigDecimal total = round2(amountWithIgv);
        return total.subtract(withoutIgv(total));
    }
}
