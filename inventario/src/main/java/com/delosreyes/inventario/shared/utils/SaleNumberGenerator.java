package com.delosreyes.inventario.shared.utils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.delosreyes.inventario.shared.constants.AppConstants;

/**
 * Genera números de documento correlativos (ventas y guías de entrada).
 *
 * Formato: PREFIJO-yyyyMMdd-NNNNN  (ej. VTA-20261128-00042)
 *
 * El correlativo sale de una SECUENCIA de PostgreSQL (V5/V6), no de memoria:
 * sobrevive a reinicios y es seguro con varias PCs vendiendo a la vez. Antes
 * se usaba un AtomicLong que volvía a 1 en cada arranque y provocaba números
 * repetidos (violación del UNIQUE de sales.sale_number).
 */
@Component
public class SaleNumberGenerator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    public static final String RECEIPT_PREFIX = "GE";

    private final JdbcTemplate jdbcTemplate;

    public SaleNumberGenerator(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Número de la próxima venta. */
    public String generate() {
        return format(AppConstants.SALE_PREFIX, next("sale_number_seq"));
    }

    /** Número de la próxima guía de entrada. */
    public String generateReceiptNumber() {
        return format(RECEIPT_PREFIX, next("goods_receipt_number_seq"));
    }

    private long next(String sequence) {
        Long value = jdbcTemplate.queryForObject("SELECT nextval('" + sequence + "')", Long.class);
        if (value == null) {
            throw new IllegalStateException("La secuencia " + sequence + " no devolvió valor");
        }
        return value;
    }

    static String format(String prefix, long seq) {
        return String.format("%s-%s-%05d", prefix, LocalDate.now().format(DATE_FMT), seq);
    }
}
