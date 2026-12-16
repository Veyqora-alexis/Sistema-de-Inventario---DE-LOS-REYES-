package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.delosreyes.inventario.modules.audit.service.AuditService;
import com.delosreyes.inventario.modules.movements.dto.MovementDtos;
import com.delosreyes.inventario.modules.movements.entity.GoodsReceipt;
import com.delosreyes.inventario.modules.movements.entity.InventoryMovement;
import com.delosreyes.inventario.modules.movements.repository.GoodsReceiptRepository;
import com.delosreyes.inventario.modules.movements.repository.InventoryMovementRepository;
import com.delosreyes.inventario.modules.movements.service.InventoryMovementService;
import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.products.repository.ProductRepository;
import com.delosreyes.inventario.modules.products.service.ProductService;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.shared.exceptions.BusinessException;
import com.delosreyes.inventario.shared.utils.SaleNumberGenerator;

/** Entradas, salidas, guías y ajustes de stock (dependencias simuladas). */
class InventoryMovementServiceTest {

    private InventoryMovementRepository movementRepository;
    private ProductService productService;
    private InventoryMovementService service;
    private User user;

    @BeforeEach
    void setUp() {
        movementRepository = mock(InventoryMovementRepository.class);
        when(movementRepository.save(any(InventoryMovement.class))).thenAnswer(inv -> inv.getArgument(0));
        GoodsReceiptRepository receipts = mock(GoodsReceiptRepository.class);
        when(receipts.save(any(GoodsReceipt.class))).thenAnswer(inv -> inv.getArgument(0));
        productService = mock(ProductService.class);
        SaleNumberGenerator numbers = mock(SaleNumberGenerator.class);
        when(numbers.generateReceiptNumber()).thenReturn("GE-20261128-00001");
        service = new InventoryMovementService(movementRepository, receipts, mock(ProductRepository.class),
            productService, mock(AuditService.class), numbers);
        user = TestData.user("WORKER");
    }

    private static MovementDtos.CreateRequest req(InventoryMovement.Type type, long productId, int qty,
                                                  InventoryMovement.ExitReason reason) {
        MovementDtos.CreateRequest r = new MovementDtos.CreateRequest();
        r.setType(type);
        r.setProductId(productId);
        r.setQuantity(qty);
        r.setExitReason(reason);
        return r;
    }

    @Test
    void entradaSumaStockYRegistraAntesYDespues() {
        Product p = TestData.product(1, "A", "10.00", 4);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        MovementDtos.MovementResponse r = service.register(req(InventoryMovement.Type.ENTRY, 1, 6, null), user);

        assertThat(p.getStock()).isEqualTo(10);
        assertThat(r.getStockBefore()).isEqualTo(4);
        assertThat(r.getStockAfter()).isEqualTo(10);
    }

    @Test
    void salidaExigeMotivo() {
        assertThatThrownBy(() -> service.register(req(InventoryMovement.Type.EXIT, 1, 1, null), user))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("motivo");
        verify(productService, never()).findEntityByIdForUpdate(any());
    }

    @Test
    void salidaGuardaElMotivoYDescuentaStock() {
        Product p = TestData.product(1, "B", "10.00", 5);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        MovementDtos.MovementResponse r = service.register(
            req(InventoryMovement.Type.EXIT, 1, 2, InventoryMovement.ExitReason.SHRINKAGE), user);

        assertThat(p.getStock()).isEqualTo(3);
        assertThat(r.getExitReason()).isEqualTo(InventoryMovement.ExitReason.SHRINKAGE);
    }

    @Test
    void salidaNoDejaStockNegativo() {
        Product p = TestData.product(1, "C", "10.00", 1);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        assertThatThrownBy(() -> service.register(
                req(InventoryMovement.Type.EXIT, 1, 2, InventoryMovement.ExitReason.LOSS), user))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("Stock insuficiente");
        assertThat(p.getStock()).isEqualTo(1);
    }

    @Test
    void lasVentasNoEntranPorElEndpointManual() {
        assertThatThrownBy(() -> service.register(req(InventoryMovement.Type.SALE, 1, 1, null), user))
            .isInstanceOf(BusinessException.class);
    }

    @Test
    void guiaDeEntradaRegistraCadaProductoConSuNumeroYProveedor() {
        Product a = TestData.product(1, "A", "10.00", 0);
        Product b = TestData.product(2, "B", "20.00", 3);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(a);
        when(productService.findEntityByIdForUpdate(2L)).thenReturn(b);

        MovementDtos.GoodsReceiptItemRequest i1 = new MovementDtos.GoodsReceiptItemRequest();
        i1.setProductId(2L); i1.setQuantity(4); i1.setUnitCost(new BigDecimal("12.00"));
        MovementDtos.GoodsReceiptItemRequest i2 = new MovementDtos.GoodsReceiptItemRequest();
        i2.setProductId(1L); i2.setQuantity(10); i2.setUnitCost(new BigDecimal("6.00"));
        MovementDtos.GoodsReceiptRequest req = new MovementDtos.GoodsReceiptRequest();
        req.setSupplier("  Repuestos Lima SAC ");
        req.setInvoiceNumber("F001-123");
        req.setItems(List.of(i1, i2));

        MovementDtos.GoodsReceiptResponse r = service.registerGoodsReceipt(req, user);

        assertThat(r.getReceiptNumber()).isEqualTo("GE-20261128-00001");
        assertThat(r.getSupplier()).isEqualTo("Repuestos Lima SAC");
        assertThat(r.getItems()).hasSize(2);
        assertThat(r.getItems()).allSatisfy(m -> {
            assertThat(m.getType()).isEqualTo(InventoryMovement.Type.ENTRY);
            assertThat(m.getReceiptNumber()).isEqualTo("GE-20261128-00001");
        });
        assertThat(a.getStock()).isEqualTo(10);
        assertThat(b.getStock()).isEqualTo(7);
    }

    @Test
    void ajusteGuardaLaDiferenciaYRechazaSinCambios() {
        Product p = TestData.product(1, "D", "10.00", 8);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        MovementDtos.MovementResponse r = service.registerAdjustment(1L, 5, "Conteo físico", user);
        assertThat(r.getStockBefore()).isEqualTo(8);
        assertThat(r.getStockAfter()).isEqualTo(5);
        assertThat(r.getQuantity()).isEqualTo(3);

        assertThatThrownBy(() -> service.registerAdjustment(1L, 5, null, user))
            .isInstanceOf(BusinessException.class).hasMessageContaining("ya es 5");
        assertThatThrownBy(() -> service.registerAdjustment(1L, -1, null, user))
            .isInstanceOf(BusinessException.class);
    }

    @Test
    void reversionDeVentaEsUnaEntradaPositiva() {
        Product p = TestData.product(1, "E", "10.00", 2);

        service.registerSaleReversal(p, 3, BigDecimal.ONE, 9L, "VTA-1", user);

        assertThat(p.getStock()).isEqualTo(5);
        verify(movementRepository).save(org.mockito.ArgumentMatchers.argThat(m ->
            m.getType() == InventoryMovement.Type.ENTRY && m.getQuantity() == 3 && m.getSaleId() == 9L));
    }
}
