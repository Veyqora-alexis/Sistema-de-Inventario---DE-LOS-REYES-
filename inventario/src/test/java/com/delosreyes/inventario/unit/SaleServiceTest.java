package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.delosreyes.inventario.modules.audit.service.AuditService;
import com.delosreyes.inventario.modules.customers.service.CustomerService;
import com.delosreyes.inventario.modules.movements.service.InventoryMovementService;
import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.products.service.ProductService;
import com.delosreyes.inventario.modules.sales.dto.SaleDtos;
import com.delosreyes.inventario.modules.sales.entity.Sale;
import com.delosreyes.inventario.modules.sales.entity.SaleItem;
import com.delosreyes.inventario.modules.sales.repository.SaleRepository;
import com.delosreyes.inventario.modules.sales.service.SaleService;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.shared.exceptions.BusinessException;
import com.delosreyes.inventario.shared.utils.SaleNumberGenerator;

/** Reglas de negocio de ventas (sin base de datos: dependencias simuladas). */
class SaleServiceTest {

    private SaleRepository saleRepository;
    private ProductService productService;
    private InventoryMovementService movementService;
    private SaleService service;
    private User cajero;

    @BeforeEach
    void setUp() {
        saleRepository = mock(SaleRepository.class);
        productService = mock(ProductService.class);
        movementService = mock(InventoryMovementService.class);
        SaleNumberGenerator numbers = mock(SaleNumberGenerator.class);
        when(numbers.generate()).thenReturn("VTA-20261128-00001");
        when(saleRepository.save(any(Sale.class))).thenAnswer(inv -> {
            Sale s = inv.getArgument(0);
            if (s.getId() == null) s.setId(100L);
            return s;
        });
        service = new SaleService(saleRepository, productService, mock(CustomerService.class),
            movementService, mock(AuditService.class), numbers);
        cajero = TestData.user("WORKER");
    }

    private static SaleDtos.ItemRequest item(long productId, int qty, String discount) {
        SaleDtos.ItemRequest i = new SaleDtos.ItemRequest();
        i.setProductId(productId);
        i.setQuantity(qty);
        i.setDiscount(new BigDecimal(discount));
        return i;
    }

    private static SaleDtos.CreateRequest request(String globalDiscount, SaleDtos.ItemRequest... items) {
        SaleDtos.CreateRequest r = new SaleDtos.CreateRequest();
        r.setPaymentMethod(Sale.PaymentMethod.CASH);
        r.setItems(List.of(items));
        r.setGlobalDiscount(new BigDecimal(globalDiscount));
        return r;
    }

    @Test
    void elIgvVaIncluidoEnElPrecioYNoSeSumaAlTotal() {
        Product p = TestData.product(1, "FIL-001", "23.60", 10);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        SaleDtos.SaleResponse sale = service.create(request("0", item(1, 1, "0")), cajero);

        assertThat(sale.getTotal()).isEqualByComparingTo("23.60");   // lo que se cobró en caja
        assertThat(sale.getTax()).isEqualByComparingTo("3.60");      // IGV desglosado
        assertThat(sale.getSubtotal()).isEqualByComparingTo("23.60");
    }

    @Test
    void ejemploConDescuentoGlobalCoincideConElFrontend() {
        Product p = TestData.product(1, "PAS-002", "23.60", 10);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        // 2 × 23.60 = 47.20 − 10.00 de descuento = 37.20 → IGV incluido 5.67
        SaleDtos.SaleResponse sale = service.create(request("10.00", item(1, 2, "0")), cajero);

        assertThat(sale.getTotal()).isEqualByComparingTo("37.20");
        assertThat(sale.getTax()).isEqualByComparingTo("5.67");
        assertThat(sale.getDiscount()).isEqualByComparingTo("10.00");
    }

    @Test
    void descuentaStockConUnMovimientoPorLinea() {
        Product p = TestData.product(1, "ACE-003", "50.00", 5);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        service.create(request("0", item(1, 3, "0")), cajero);

        verify(movementService).registerSaleMovement(eq(p), eq(3), any(), eq(100L), eq(cajero));
    }

    @Test
    void validaElStockSumandoLineasRepetidasDelMismoProducto() {
        Product p = TestData.product(1, "BUJ-004", "10.00", 5);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        assertThatThrownBy(() -> service.create(request("0", item(1, 3, "0"), item(1, 3, "0")), cajero))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("Stock insuficiente")
            .hasMessageContaining("Solicitado: 6");
        verify(saleRepository, never()).save(any());
    }

    @Test
    void rechazaUnDescuentoMayorQueLaLinea() {
        Product p = TestData.product(1, "LUZ-005", "10.00", 5);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        assertThatThrownBy(() -> service.create(request("0", item(1, 1, "15.00")), cajero))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("descuento");
    }

    @Test
    void rechazaUnDescuentoGlobalMayorQueElSubtotal() {
        Product p = TestData.product(1, "LUZ-006", "10.00", 5);
        when(productService.findEntityByIdForUpdate(1L)).thenReturn(p);

        assertThatThrownBy(() -> service.create(request("11.00", item(1, 1, "0")), cajero))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("descuento global");
    }

    @Test
    void cancelarDevuelveElStockUnaSolaVezConCantidadPositiva() {
        Product p = TestData.product(1, "FIL-007", "20.00", 4);
        Sale sale = new Sale();
        sale.setId(55L);
        sale.setStatus(Sale.Status.COMPLETED);
        sale.setUser(cajero);
        sale.setSubtotal(new BigDecimal("40.00"));
        sale.setDiscount(BigDecimal.ZERO);
        sale.setTax(new BigDecimal("6.10"));
        sale.setTotal(new BigDecimal("40.00"));
        SaleItem it = new SaleItem();
        it.setProduct(p);
        it.setQuantity(2);
        it.setUnitPrice(new BigDecimal("20.00"));
        it.setDiscount(BigDecimal.ZERO);
        it.setSubtotal(new BigDecimal("40.00"));
        sale.addItem(it);
        when(saleRepository.findById(55L)).thenReturn(Optional.of(sale));
        when(productService.findEntityByIdForUpdateIncludingDeleted(1L)).thenReturn(p);

        SaleDtos.SaleResponse result = service.cancel(55L, "Cliente devolvió", TestData.user("ADMIN"));

        assertThat(result.getStatus()).isEqualTo(Sale.Status.CANCELLED);
        verify(movementService).registerSaleReversal(eq(p), eq(2), any(), eq(55L), any(), any());
        verify(movementService, never()).registerSaleMovement(any(), anyInt(), any(), anyLong(), any());
        assertThat(p.getStock()).as("el stock lo cambia solo registerSaleReversal").isEqualTo(4);
    }

    @Test
    void noSeCancelaDosVeces() {
        Sale sale = new Sale();
        sale.setId(56L);
        sale.setStatus(Sale.Status.CANCELLED);
        when(saleRepository.findById(56L)).thenReturn(Optional.of(sale));

        assertThatThrownBy(() -> service.cancel(56L, "otra vez", TestData.user("ADMIN")))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("ya está cancelada");
    }

    @Test
    void cancelarExigeMotivo() {
        assertThatThrownBy(() -> service.cancel(57L, "  ", TestData.user("ADMIN")))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("motivo");
    }
}
