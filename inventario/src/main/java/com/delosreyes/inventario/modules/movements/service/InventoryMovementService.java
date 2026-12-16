package com.delosreyes.inventario.modules.movements.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.delosreyes.inventario.modules.audit.service.AuditService;
import com.delosreyes.inventario.modules.movements.dto.MovementDtos;
import com.delosreyes.inventario.modules.movements.entity.GoodsReceipt;
import com.delosreyes.inventario.modules.movements.entity.InventoryMovement;
import com.delosreyes.inventario.modules.movements.repository.GoodsReceiptRepository;
import com.delosreyes.inventario.modules.movements.repository.InventoryMovementRepository;
import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.products.repository.ProductRepository;
import com.delosreyes.inventario.modules.products.service.ProductService;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.shared.constants.AppConstants;
import com.delosreyes.inventario.shared.exceptions.BusinessException;
import com.delosreyes.inventario.shared.responses.PagedResponse;
import com.delosreyes.inventario.shared.utils.SaleNumberGenerator;

/**
 * InventoryMovementService — Única puerta para modificar el stock.
 *
 * REGLAS:
 *  - Todo cambio de stock deja un movimiento con stock antes/después (kardex).
 *  - El producto se lee con bloqueo de fila (SELECT ... FOR UPDATE) antes de
 *    cambiar su stock: dos PCs que venden/descargan el mismo producto a la vez
 *    se ordenan y ninguna pisa el stock de la otra.
 *  - El stock nunca queda negativo (además lo garantiza un CHECK en BD).
 *  - Las salidas manuales exigen motivo (merma, pérdida, devolución a proveedor).
 */
@Service
@Transactional
public class InventoryMovementService {

    private static final Logger log = LoggerFactory.getLogger(InventoryMovementService.class);
    private static final int MAX_RECENT = 50;

    private final InventoryMovementRepository movementRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final AuditService auditService;
    private final SaleNumberGenerator numberGenerator;

    public InventoryMovementService(InventoryMovementRepository movementRepository,
                                    GoodsReceiptRepository goodsReceiptRepository,
                                    ProductRepository productRepository,
                                    ProductService productService,
                                    AuditService auditService,
                                    SaleNumberGenerator numberGenerator) {
        this.movementRepository = movementRepository;
        this.goodsReceiptRepository = goodsReceiptRepository;
        this.productRepository = productRepository;
        this.productService = productService;
        this.auditService = auditService;
        this.numberGenerator = numberGenerator;
    }

    // ============================================================
    // ENTRADA / SALIDA MANUAL
    // ============================================================
    @Caching(evict = {
        @CacheEvict(value = AppConstants.CACHE_DASHBOARD, allEntries = true),
        @CacheEvict(value = AppConstants.CACHE_PRODUCTS,  allEntries = true),
    })
    public MovementDtos.MovementResponse register(
            MovementDtos.CreateRequest request, User currentUser) {

        InventoryMovement.Type type = request.getType();

        if (type == InventoryMovement.Type.SALE) {
            throw new BusinessException("INVALID_TYPE",
                "Las ventas se registran a través del módulo de ventas");
        }
        if (type == InventoryMovement.Type.ADJUSTMENT) {
            throw new BusinessException("INVALID_TYPE",
                "Los ajustes se registran a través del endpoint de ajuste de inventario");
        }
        if (type == InventoryMovement.Type.EXIT && request.getExitReason() == null) {
            throw new BusinessException("EXIT_REASON_REQUIRED",
                "Indique el motivo de la salida (merma, pérdida o devolución a proveedor)");
        }

        Product product = productService.findEntityByIdForUpdate(request.getProductId());

        InventoryMovement movement = applyMovement(
            product, type, request.getQuantity(), request.getUnitCost(),
            request.getObservation(), null, currentUser);

        if (type == InventoryMovement.Type.EXIT) {
            movement.setExitReason(request.getExitReason());
        }

        return toResponse(movementRepository.save(movement));
    }

    // ============================================================
    // GUÍA DE ENTRADA (PB10): varios productos de un proveedor
    // ============================================================
    @Caching(evict = {
        @CacheEvict(value = AppConstants.CACHE_DASHBOARD, allEntries = true),
        @CacheEvict(value = AppConstants.CACHE_PRODUCTS,  allEntries = true),
    })
    public MovementDtos.GoodsReceiptResponse registerGoodsReceipt(
            MovementDtos.GoodsReceiptRequest request, User currentUser) {

        GoodsReceipt receipt = new GoodsReceipt();
        receipt.setReceiptNumber(numberGenerator.generateReceiptNumber());
        receipt.setSupplier(request.getSupplier().trim());
        receipt.setInvoiceNumber(blankToNull(request.getInvoiceNumber()));
        receipt.setObservation(blankToNull(request.getObservation()));
        receipt.setUser(currentUser);
        GoodsReceipt savedReceipt = goodsReceiptRepository.save(receipt);

        // Se bloquean los productos en orden de id para evitar interbloqueos
        // entre dos guías con los mismos productos.
        List<MovementDtos.GoodsReceiptItemRequest> items = new ArrayList<>(request.getItems());
        items.sort(Comparator.comparing(MovementDtos.GoodsReceiptItemRequest::getProductId));

        String observation = "Guía " + savedReceipt.getReceiptNumber() + " | " + savedReceipt.getSupplier()
            + (savedReceipt.getInvoiceNumber() != null ? " | Factura " + savedReceipt.getInvoiceNumber() : "");

        List<MovementDtos.MovementResponse> responses = new ArrayList<>();
        for (MovementDtos.GoodsReceiptItemRequest item : items) {
            Product product = productService.findEntityByIdForUpdate(item.getProductId());

            InventoryMovement movement = applyMovement(
                product, InventoryMovement.Type.ENTRY, item.getQuantity(), item.getUnitCost(),
                observation, null, currentUser);
            movement.setGoodsReceipt(savedReceipt);

            responses.add(toResponse(movementRepository.save(movement)));
        }

        auditService.log(AppConstants.MODULE_INVENTORY, "GOODS_RECEIPT",
            currentUser.getId(), currentUser.getEmail(),
            String.valueOf(savedReceipt.getId()),
            "Guía de entrada " + savedReceipt.getReceiptNumber() + " | proveedor: "
            + savedReceipt.getSupplier() + " | productos: " + items.size());

        MovementDtos.GoodsReceiptResponse r = new MovementDtos.GoodsReceiptResponse();
        r.setId(savedReceipt.getId());
        r.setReceiptNumber(savedReceipt.getReceiptNumber());
        r.setSupplier(savedReceipt.getSupplier());
        r.setInvoiceNumber(savedReceipt.getInvoiceNumber());
        r.setObservation(savedReceipt.getObservation());
        r.setUserName(currentUser.getName());
        r.setCreatedAt(savedReceipt.getCreatedAt());
        r.setItems(responses);
        return r;
    }

    // ============================================================
    // AJUSTE POR CONTEO FÍSICO
    // ============================================================
    @Caching(evict = {
        @CacheEvict(value = AppConstants.CACHE_DASHBOARD, allEntries = true),
        @CacheEvict(value = AppConstants.CACHE_PRODUCTS,  allEntries = true),
    })
    public MovementDtos.MovementResponse registerAdjustment(
            Long productId,
            Integer newStock,
            String observation,
            User currentUser) {

        if (newStock == null || newStock < 0) {
            throw new BusinessException("INVALID_STOCK", "El stock nuevo no puede ser negativo");
        }

        Product product = productService.findEntityByIdForUpdate(productId);

        int stockBefore = product.getStock();
        int difference = newStock - stockBefore;

        if (difference == 0) {
            throw new BusinessException("NO_CHANGE", "El stock ya es " + newStock);
        }

        product.setStock(newStock);
        productRepository.save(product);

        InventoryMovement movement = buildMovement(
            product, currentUser, InventoryMovement.Type.ADJUSTMENT,
            Math.abs(difference), stockBefore, newStock, null, observation, null);

        InventoryMovement saved = movementRepository.save(movement);

        auditService.log(AppConstants.MODULE_INVENTORY, "ADJUSTMENT",
            currentUser.getId(), currentUser.getEmail(), String.valueOf(productId),
            "Ajuste de stock: " + product.getCode() + " | " + stockBefore + " → " + newStock);

        return toResponse(saved);
    }

    // ============================================================
    // USO INTERNO (ventas). El producto YA viene bloqueado por SaleService.
    // ============================================================
    public void registerSaleMovement(Product product, int quantity, BigDecimal unitCost,
                                     Long saleId, User currentUser) {
        InventoryMovement movement = applyMovement(product, InventoryMovement.Type.SALE,
            quantity, unitCost, "Venta #" + saleId, saleId, currentUser);
        movementRepository.save(movement);
    }

    /** Devuelve al stock lo vendido en una venta cancelada (movimiento ENTRY). */
    public void registerSaleReversal(Product product, int quantity, BigDecimal unitCost,
                                     Long saleId, String saleNumber, User currentUser) {
        InventoryMovement movement = applyMovement(product, InventoryMovement.Type.ENTRY,
            quantity, unitCost, "Reversión por cancelación de venta " + saleNumber, saleId, currentUser);
        movementRepository.save(movement);
    }

    // ============================================================
    // CONSULTAS
    // ============================================================
    @Transactional(readOnly = true)
    public PagedResponse<MovementDtos.MovementResponse> findByProduct(Long productId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), clampSize(size));
        return PagedResponse.from(
            movementRepository.findByProductIdOrderByCreatedAtDesc(productId, pageable).map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public PagedResponse<MovementDtos.MovementResponse> findAll(InventoryMovement.Type type, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), clampSize(size),
            Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<InventoryMovement> result = type != null
            ? movementRepository.findByTypeOrderByCreatedAtDesc(type, PageRequest.of(Math.max(page, 0), clampSize(size)))
            : movementRepository.findAll(pageable);

        return PagedResponse.from(result.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public PagedResponse<MovementDtos.MovementResponse> findByDateRange(
            LocalDateTime from, LocalDateTime to, int page, int size) {
        if (from.isAfter(to)) {
            throw new BusinessException("INVALID_RANGE", "La fecha inicial no puede ser posterior a la final");
        }
        Pageable pageable = PageRequest.of(Math.max(page, 0), clampSize(size));
        return PagedResponse.from(movementRepository.findByDateRange(from, to, pageable).map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public List<MovementDtos.MovementResponse> findRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_RECENT));
        return movementRepository.findRecent(PageRequest.of(0, safeLimit))
            .stream().map(this::toResponse).collect(Collectors.toList());
    }

    // ============================================================
    // PRIVADOS
    // ============================================================

    /** Aplica el cambio de stock y devuelve el movimiento (sin guardar). */
    private InventoryMovement applyMovement(Product product, InventoryMovement.Type type, int quantity,
                                            BigDecimal unitCost, String observation, Long saleId,
                                            User currentUser) {
        if (quantity <= 0) {
            throw new BusinessException("INVALID_QUANTITY", "La cantidad debe ser mayor a 0");
        }

        int stockBefore = product.getStock();
        int stockAfter;

        switch (type) {
            case ENTRY -> stockAfter = stockBefore + quantity;
            case EXIT, SALE -> {
                if (stockBefore < quantity) {
                    throw new BusinessException("INSUFFICIENT_STOCK",
                        "Stock insuficiente para [" + product.getCode() + "] " + product.getName()
                        + ". Disponible: " + stockBefore + " | Solicitado: " + quantity);
                }
                stockAfter = stockBefore - quantity;
            }
            default -> throw new BusinessException("INVALID_TYPE", "Tipo inválido: " + type);
        }

        product.setStock(stockAfter);
        productRepository.save(product);

        auditService.log(AppConstants.MODULE_INVENTORY, type.name(),
            currentUser.getId(), currentUser.getEmail(), String.valueOf(product.getId()),
            type + " | " + product.getCode() + " | qty=" + quantity
            + " | stock: " + stockBefore + "→" + stockAfter);

        log.info("Movimiento [{}]: {} qty={} stock:{}→{}", type, product.getCode(), quantity, stockBefore, stockAfter);

        return buildMovement(product, currentUser, type, quantity, stockBefore, stockAfter,
            unitCost, observation, saleId);
    }

    private InventoryMovement buildMovement(Product product, User user, InventoryMovement.Type type,
                                            int quantity, int stockBefore, int stockAfter,
                                            BigDecimal unitCost, String observation, Long saleId) {
        InventoryMovement m = new InventoryMovement();
        m.setProduct(product);
        m.setUser(user);
        m.setType(type);
        m.setQuantity(quantity);
        m.setStockBefore(stockBefore);
        m.setStockAfter(stockAfter);
        m.setUnitCost(unitCost);
        m.setObservation(observation);
        m.setSaleId(saleId);
        return m;
    }

    private MovementDtos.MovementResponse toResponse(InventoryMovement m) {
        MovementDtos.MovementResponse r = new MovementDtos.MovementResponse();
        r.setId(m.getId());
        r.setProductId(m.getProduct().getId());
        r.setProductCode(m.getProduct().getCode());
        r.setProductName(m.getProduct().getName());
        r.setUserId(m.getUser().getId());
        r.setUserName(m.getUser().getName());
        r.setSaleId(m.getSaleId());
        r.setType(m.getType());
        r.setQuantity(m.getQuantity());
        r.setStockBefore(m.getStockBefore());
        r.setStockAfter(m.getStockAfter());
        r.setUnitCost(m.getUnitCost());
        r.setObservation(m.getObservation());
        r.setExitReason(m.getExitReason());
        if (m.getGoodsReceipt() != null) {
            r.setReceiptNumber(m.getGoodsReceipt().getReceiptNumber());
            r.setSupplier(m.getGoodsReceipt().getSupplier());
        }
        r.setCreatedAt(m.getCreatedAt());
        return r;
    }

    private static int clampSize(int size) {
        return Math.max(1, Math.min(size, AppConstants.MAX_PAGE_SIZE));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
