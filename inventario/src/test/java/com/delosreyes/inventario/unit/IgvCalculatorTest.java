package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.delosreyes.inventario.shared.utils.IgvCalculator;

/** Mismos casos que src/lib/igv.test.ts del frontend: ambos deben calcular igual. */
class IgvCalculatorTest {

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    @Test
    void quitaElIgvDelPrecioConIgv() {
        assertThat(IgvCalculator.withoutIgv(bd("23.60"))).isEqualByComparingTo("20.00");
        assertThat(IgvCalculator.withoutIgv(bd("94.40"))).isEqualByComparingTo("80.00");
    }

    @Test
    void desglosaElIgvIncluidoEnUnTotal() {
        assertThat(IgvCalculator.includedIgv(bd("23.60"))).isEqualByComparingTo("3.60");
        assertThat(IgvCalculator.includedIgv(bd("37.20"))).isEqualByComparingTo("5.67");
        assertThat(IgvCalculator.includedIgv(bd("100"))).isEqualByComparingTo("15.25");
        assertThat(IgvCalculator.includedIgv(BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test
    void baseMasIgvEsIgualAlTotal() {
        for (String t : new String[]{"0.01", "1.00", "19.99", "37.20", "1234.56"}) {
            BigDecimal total = bd(t);
            assertThat(IgvCalculator.withoutIgv(total).add(IgvCalculator.includedIgv(total)))
                .isEqualByComparingTo(total);
        }
    }
}
