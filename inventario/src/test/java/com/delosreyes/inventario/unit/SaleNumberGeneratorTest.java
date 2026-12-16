package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.delosreyes.inventario.shared.utils.SaleNumberGenerator;

/** El correlativo viene de la secuencia de la BD (sobrevive a reinicios). */
class SaleNumberGeneratorTest {

    @Test
    void usaLaSecuenciaDeLaBaseDeDatos() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(eq("SELECT nextval('sale_number_seq')"), eq(Long.class))).thenReturn(42L);
        when(jdbc.queryForObject(eq("SELECT nextval('goods_receipt_number_seq')"), eq(Long.class))).thenReturn(7L);

        SaleNumberGenerator gen = new SaleNumberGenerator(jdbc);
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));

        assertThat(gen.generate()).isEqualTo("VTA-" + today + "-00042");
        assertThat(gen.generateReceiptNumber()).isEqualTo("GE-" + today + "-00007");
    }

    @Test
    void unNuevoGeneradorNoReiniciaElCorrelativo() {
        // Simula reiniciar el backend: la secuencia sigue donde quedó
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(eq("SELECT nextval('sale_number_seq')"), eq(Long.class))).thenReturn(1L, 2L);

        String first = new SaleNumberGenerator(jdbc).generate();
        String afterRestart = new SaleNumberGenerator(jdbc).generate();

        assertThat(afterRestart).isNotEqualTo(first).endsWith("-00002");
    }
}
