package com.delosreyes.inventario.modules.reports.service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.delosreyes.inventario.modules.movements.entity.InventoryMovement;
import com.delosreyes.inventario.modules.movements.repository.InventoryMovementRepository;
import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.products.repository.ProductRepository;
import com.delosreyes.inventario.modules.reports.dto.ValuedInventoryDtos;
import com.delosreyes.inventario.shared.exceptions.BusinessException;
import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Chunk;
import com.itextpdf.text.Document;
import com.itextpdf.text.Element;
import com.itextpdf.text.FontFactory;
import com.itextpdf.text.PageSize;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.PdfPCell;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfWriter;

/**
 * ValuedInventoryService — Inventario valorizado por período (PB14).
 *
 * El stock de cada producto en una fecha pasada se RECONSTRUYE desde el
 * kardex: stock actual menos la variación de todos los movimientos
 * posteriores a esa fecha. Así no hace falta guardar "fotos" del stock.
 *
 * Valor = stock final × costo unitario actual del producto.
 */
@Service
@Transactional(readOnly = true)
public class ValuedInventoryService {

    private static final int MAX_RANGE_DAYS = 3660;

    private final ProductRepository productRepository;
    private final InventoryMovementRepository movementRepository;

    public ValuedInventoryService(ProductRepository productRepository,
                                  InventoryMovementRepository movementRepository) {
        this.productRepository = productRepository;
        this.movementRepository = movementRepository;
    }

    public ValuedInventoryDtos.Report getReport(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BusinessException("INVALID_RANGE", "La fecha inicial no puede ser posterior a la final");
        }
        if (from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw new BusinessException("INVALID_RANGE", "El rango máximo es de 10 años");
        }

        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();

        Map<Long, Long> deltaSinceStart = toMap(movementRepository.netDeltaSince(start));
        Map<Long, Long> deltaSinceEnd = toMap(movementRepository.netDeltaSince(end));

        // productId → [entries, exits, sales, adjustmentsDelta]
        Map<Long, long[]> byType = new HashMap<>();
        for (Object[] r : movementRepository.sumByProductAndType(start, end)) {
            Long productId = (Long) r[0];
            InventoryMovement.Type type = (InventoryMovement.Type) r[1];
            long qty = ((Number) r[2]).longValue();
            long delta = ((Number) r[3]).longValue();
            long[] acc = byType.computeIfAbsent(productId, k -> new long[4]);
            switch (type) {
                case ENTRY -> acc[0] += qty;
                case EXIT -> acc[1] += qty;
                case SALE -> acc[2] += qty;
                case ADJUSTMENT -> acc[3] += delta;
            }
        }

        List<ValuedInventoryDtos.Row> rows = new ArrayList<>();
        long totalUnits = 0;
        BigDecimal totalValue = BigDecimal.ZERO;
        int lowStockCount = 0;

        for (Product p : productRepository.findAllActiveWithCategory()) {
            if (p.getCreatedAt() != null && !p.getCreatedAt().isBefore(end)) {
                continue; // el producto aún no existía en el período
            }

            int current = p.getStock();
            int initialStock = (int) (current - deltaSinceStart.getOrDefault(p.getId(), 0L));
            int finalStock = (int) (current - deltaSinceEnd.getOrDefault(p.getId(), 0L));
            long[] acc = byType.getOrDefault(p.getId(), new long[4]);

            BigDecimal cost = p.getCostPrice() != null ? p.getCostPrice() : BigDecimal.ZERO;
            BigDecimal value = cost.multiply(BigDecimal.valueOf(Math.max(finalStock, 0)))
                .setScale(2, RoundingMode.HALF_UP);
            boolean low = finalStock <= p.getMinimumStock();

            rows.add(new ValuedInventoryDtos.Row(
                p.getId(), p.getCode(), p.getName(),
                p.getCategory() != null ? p.getCategory().getName() : "",
                cost, p.getMinimumStock(), initialStock,
                acc[0], acc[1], acc[2], acc[3],
                finalStock, value, low));

            totalUnits += Math.max(finalStock, 0);
            totalValue = totalValue.add(value);
            if (low) lowStockCount++;
        }

        return new ValuedInventoryDtos.Report(from, to, rows, rows.size(), lowStockCount,
            totalUnits, totalValue.setScale(2, RoundingMode.HALF_UP));
    }

    // ============================================================
    // EXCEL
    // ============================================================
    public byte[] exportExcel(LocalDate from, LocalDate to) throws Exception {
        ValuedInventoryDtos.Report report = getReport(from, to);

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Inventario valorizado");

            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle titleStyle = wb.createCellStyle();
            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleStyle.setFont(titleFont);

            CellStyle header = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            header.setFont(headerFont);
            header.setFillForegroundColor(IndexedColors.GREY_80_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.createDataFormat().getFormat("\"S/\" #,##0.00"));

            CellStyle lowStyle = wb.createCellStyle();
            Font red = wb.createFont();
            red.setBold(true);
            red.setColor(IndexedColors.RED.getIndex());
            lowStyle.setFont(red);

            Row t = sheet.createRow(0);
            Cell tc = t.createCell(0);
            tc.setCellValue("Inventario valorizado — De los Reyes (" + from + " al " + to + ")");
            tc.setCellStyle(titleStyle);

            String[] headers = {"Código", "Producto", "Categoría", "Costo unit.", "Stock inicial", "Entradas",
                "Salidas", "Ventas", "Ajustes", "Stock final", "Mínimo", "Valor"};
            Row h = sheet.createRow(2);
            for (int i = 0; i < headers.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(header);
            }

            int rowIdx = 3;
            for (ValuedInventoryDtos.Row r : report.rows()) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(r.code());
                row.createCell(1).setCellValue(r.name());
                row.createCell(2).setCellValue(r.category());
                Cell cost = row.createCell(3);
                cost.setCellValue(r.costPrice().doubleValue());
                cost.setCellStyle(money);
                row.createCell(4).setCellValue(r.initialStock());
                row.createCell(5).setCellValue(r.entries());
                row.createCell(6).setCellValue(r.exits());
                row.createCell(7).setCellValue(r.sales());
                row.createCell(8).setCellValue(r.adjustments());
                Cell fin = row.createCell(9);
                fin.setCellValue(r.finalStock());
                if (r.lowStock()) fin.setCellStyle(lowStyle);
                row.createCell(10).setCellValue(r.minimumStock());
                Cell val = row.createCell(11);
                val.setCellValue(r.value().doubleValue());
                val.setCellStyle(money);
            }

            Row total = sheet.createRow(rowIdx + 1);
            Cell label = total.createCell(8);
            label.setCellValue("TOTAL");
            CellStyle boldStyle = wb.createCellStyle();
            boldStyle.setFont(bold);
            label.setCellStyle(boldStyle);
            total.createCell(9).setCellValue(report.totalUnits());
            Cell tv = total.createCell(11);
            tv.setCellValue(report.totalValue().doubleValue());
            tv.setCellStyle(money);

            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            wb.write(out);
            return out.toByteArray();
        }
    }

    // ============================================================
    // PDF
    // ============================================================
    public byte[] exportPdf(LocalDate from, LocalDate to) throws Exception {
        ValuedInventoryDtos.Report report = getReport(from, to);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
        PdfWriter.getInstance(document, out);
        document.open();

        document.add(new Paragraph("De los Reyes — Inventario valorizado",
            FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, BaseColor.DARK_GRAY)));
        com.itextpdf.text.Font sub = FontFactory.getFont(FontFactory.HELVETICA, 11, BaseColor.GRAY);
        document.add(new Paragraph("Período: " + from + " al " + to, sub));
        document.add(new Paragraph("Productos: " + report.productCount()
            + " | Con stock bajo: " + report.lowStockCount()
            + " | Unidades: " + report.totalUnits()
            + " | Valor total: S/ " + report.totalValue(), sub));
        document.add(Chunk.NEWLINE);

        String[] headers = {"Código", "Producto", "Categoría", "Costo", "Inicial", "Entr.",
            "Salid.", "Ventas", "Ajust.", "Final", "Mín.", "Valor"};
        PdfPTable table = new PdfPTable(headers.length);
        table.setWidthPercentage(100);
        table.setWidths(new float[]{1.3f, 3f, 1.6f, 1.1f, 0.9f, 0.8f, 0.8f, 0.8f, 0.8f, 0.9f, 0.7f, 1.2f});

        com.itextpdf.text.Font hf = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, BaseColor.WHITE);
        for (String hdr : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(hdr, hf));
            cell.setBackgroundColor(BaseColor.DARK_GRAY);
            cell.setPadding(4);
            table.addCell(cell);
        }

        com.itextpdf.text.Font f = FontFactory.getFont(FontFactory.HELVETICA, 8, BaseColor.BLACK);
        com.itextpdf.text.Font fLow = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, BaseColor.RED);
        for (ValuedInventoryDtos.Row r : report.rows()) {
            table.addCell(new Phrase(r.code(), f));
            table.addCell(new Phrase(r.name(), f));
            table.addCell(new Phrase(r.category(), f));
            table.addCell(right("S/ " + r.costPrice(), f));
            table.addCell(right(String.valueOf(r.initialStock()), f));
            table.addCell(right(String.valueOf(r.entries()), f));
            table.addCell(right(String.valueOf(r.exits()), f));
            table.addCell(right(String.valueOf(r.sales()), f));
            table.addCell(right(String.valueOf(r.adjustments()), f));
            table.addCell(right(String.valueOf(r.finalStock()), r.lowStock() ? fLow : f));
            table.addCell(right(String.valueOf(r.minimumStock()), f));
            table.addCell(right("S/ " + r.value(), f));
        }

        document.add(table);
        document.close();
        return out.toByteArray();
    }

    private static PdfPCell right(String text, com.itextpdf.text.Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        return cell;
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] r : rows) {
            map.put((Long) r[0], r[1] != null ? ((Number) r[1]).longValue() : 0L);
        }
        return map;
    }
}
