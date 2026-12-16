package com.delosreyes.inventario.modules.movements.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.delosreyes.inventario.modules.movements.entity.InventoryMovement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class MovementDtos {

    private MovementDtos() {}

    // ============================================================
    // REQUEST: Registrar movimiento manual (ENTRY, EXIT, ADJUSTMENT)
    // ============================================================
    public static class CreateRequest {

        @NotNull(message = "El producto es obligatorio")
        private Long productId;

        // Lo asigna el controller según la ruta (/entry, /exit). Antes tenía
        // @NotNull y la validación corría ANTES de asignarlo: toda salida
        // enviada por el frontend (sin "type") fallaba con 400.
        private InventoryMovement.Type type;

        // Obligatorio solo en salidas (se valida en el service)
        private InventoryMovement.ExitReason exitReason;

        @NotNull(message = "La cantidad es obligatoria")
        @Min(value = 1, message = "La cantidad debe ser mayor a 0")
        private Integer quantity;

        @DecimalMin(value = "0.0", message = "El costo unitario no puede ser negativo")
        private BigDecimal unitCost;

        @Size(max = 500, message = "La observación no debe superar 500 caracteres")
        private String observation;

        public Long getProductId() { return productId; }
        public void setProductId(Long productId) { this.productId = productId; }
        public InventoryMovement.Type getType() { return type; }
        public void setType(InventoryMovement.Type type) { this.type = type; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public BigDecimal getUnitCost() { return unitCost; }
        public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
        public String getObservation() { return observation; }
        public void setObservation(String observation) { this.observation = observation; }
        public InventoryMovement.ExitReason getExitReason() { return exitReason; }
        public void setExitReason(InventoryMovement.ExitReason exitReason) { this.exitReason = exitReason; }
    }

    // ============================================================
    // REQUEST: Guía de entrada (PB10)
    // ============================================================
    public static class GoodsReceiptItemRequest {

        @NotNull(message = "El producto es obligatorio")
        private Long productId;

        @NotNull(message = "La cantidad es obligatoria")
        @Min(value = 1, message = "La cantidad debe ser mayor a 0")
        private Integer quantity;

        @NotNull(message = "El costo unitario es obligatorio")
        @DecimalMin(value = "0.0", message = "El costo unitario no puede ser negativo")
        private BigDecimal unitCost;

        public Long getProductId() { return productId; }
        public void setProductId(Long productId) { this.productId = productId; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public BigDecimal getUnitCost() { return unitCost; }
        public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
    }

    public static class GoodsReceiptRequest {

        @NotBlank(message = "El proveedor es obligatorio")
        @Size(max = 150, message = "El proveedor no debe superar 150 caracteres")
        private String supplier;

        @Size(max = 50, message = "El N° de factura no debe superar 50 caracteres")
        private String invoiceNumber;

        @Size(max = 500, message = "La observación no debe superar 500 caracteres")
        private String observation;

        @NotEmpty(message = "La guía debe tener al menos un producto")
        @Valid
        private List<GoodsReceiptItemRequest> items;

        public String getSupplier() { return supplier; }
        public void setSupplier(String supplier) { this.supplier = supplier; }
        public String getInvoiceNumber() { return invoiceNumber; }
        public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
        public String getObservation() { return observation; }
        public void setObservation(String observation) { this.observation = observation; }
        public List<GoodsReceiptItemRequest> getItems() { return items; }
        public void setItems(List<GoodsReceiptItemRequest> items) { this.items = items; }
    }

    public static class GoodsReceiptResponse {
        private Long id;
        private String receiptNumber;
        private String supplier;
        private String invoiceNumber;
        private String observation;
        private String userName;
        private LocalDateTime createdAt;
        private List<MovementResponse> items;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getReceiptNumber() { return receiptNumber; }
        public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }
        public String getSupplier() { return supplier; }
        public void setSupplier(String supplier) { this.supplier = supplier; }
        public String getInvoiceNumber() { return invoiceNumber; }
        public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
        public String getObservation() { return observation; }
        public void setObservation(String observation) { this.observation = observation; }
        public String getUserName() { return userName; }
        public void setUserName(String userName) { this.userName = userName; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
        public List<MovementResponse> getItems() { return items; }
        public void setItems(List<MovementResponse> items) { this.items = items; }
    }

    // ============================================================
    // RESPONSE
    // ============================================================
    public static class MovementResponse {

        private Long id;
        private Long productId;
        private String productCode;
        private String productName;
        private Long userId;
        private String userName;
        private Long saleId;
        private InventoryMovement.Type type;
        private Integer quantity;
        private Integer stockBefore;
        private Integer stockAfter;
        private BigDecimal unitCost;
        private String observation;
        private String receiptNumber;
        private String supplier;
        private InventoryMovement.ExitReason exitReason;
        private LocalDateTime createdAt;

        public String getReceiptNumber() { return receiptNumber; }
        public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }
        public String getSupplier() { return supplier; }
        public void setSupplier(String supplier) { this.supplier = supplier; }
        public InventoryMovement.ExitReason getExitReason() { return exitReason; }
        public void setExitReason(InventoryMovement.ExitReason exitReason) { this.exitReason = exitReason; }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getProductId() { return productId; }
        public void setProductId(Long productId) { this.productId = productId; }
        public String getProductCode() { return productCode; }
        public void setProductCode(String productCode) { this.productCode = productCode; }
        public String getProductName() { return productName; }
        public void setProductName(String productName) { this.productName = productName; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getUserName() { return userName; }
        public void setUserName(String userName) { this.userName = userName; }
        public Long getSaleId() { return saleId; }
        public void setSaleId(Long saleId) { this.saleId = saleId; }
        public InventoryMovement.Type getType() { return type; }
        public void setType(InventoryMovement.Type type) { this.type = type; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public Integer getStockBefore() { return stockBefore; }
        public void setStockBefore(Integer stockBefore) { this.stockBefore = stockBefore; }
        public Integer getStockAfter() { return stockAfter; }
        public void setStockAfter(Integer stockAfter) { this.stockAfter = stockAfter; }
        public BigDecimal getUnitCost() { return unitCost; }
        public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
        public String getObservation() { return observation; }
        public void setObservation(String observation) { this.observation = observation; }
        public LocalDateTime getCreatedAt() { return createdAt; }
        public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    }
}