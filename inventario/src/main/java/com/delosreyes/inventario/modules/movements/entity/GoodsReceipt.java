package com.delosreyes.inventario.modules.movements.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.delosreyes.inventario.modules.users.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * GoodsReceipt — Guía de entrada de mercadería (PB10).
 *
 * Agrupa los productos recibidos de un proveedor en una sola operación.
 * Cada producto es un InventoryMovement de tipo ENTRY con goods_receipt_id.
 */
@Entity
@Table(name = "goods_receipts")
public class GoodsReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "receipt_number", nullable = false, unique = true, length = 30)
    private String receiptNumber;

    @Column(nullable = false, length = 150)
    private String supplier;

    @Column(name = "invoice_number", length = 50)
    private String invoiceNumber;

    @Column(columnDefinition = "TEXT")
    private String observation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @OneToMany(mappedBy = "goodsReceipt")
    @OrderBy("id ASC")
    private List<InventoryMovement> movements = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() { createdAt = LocalDateTime.now(); }

    public Long getId() { return id; }
    public String getReceiptNumber() { return receiptNumber; }
    public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }
    public String getSupplier() { return supplier; }
    public void setSupplier(String supplier) { this.supplier = supplier; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public String getObservation() { return observation; }
    public void setObservation(String observation) { this.observation = observation; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public List<InventoryMovement> getMovements() { return movements; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
