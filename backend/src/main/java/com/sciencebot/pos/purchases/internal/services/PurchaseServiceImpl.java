package com.sciencebot.pos.purchases.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchases.*;
import com.sciencebot.pos.purchases.internal.entities.Purchase;
import com.sciencebot.pos.purchases.internal.entities.PurchaseItem;
import com.sciencebot.pos.purchases.internal.repositories.PurchaseRepository;
import com.sciencebot.pos.purchases.internal.mappers.PurchaseMapper;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.WeightPricing;
import com.sciencebot.pos.suppliers.SupplierFacade;
import com.sciencebot.pos.suppliers.SupplierDto;
import com.sciencebot.pos.users.UserFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class PurchaseServiceImpl implements PurchaseFacade {

    private final PurchaseRepository purchaseRepository;
    private final PurchaseMapper purchaseMapper;
    private final SupplierFacade supplierFacade;
    private final ProductFacade productFacade;
    private final InventoryFacade inventoryFacade;
    private final UserFacade userFacade;

    public PurchaseServiceImpl(
            PurchaseRepository purchaseRepository,
            PurchaseMapper purchaseMapper,
            @Lazy SupplierFacade supplierFacade,
            @Lazy ProductFacade productFacade,
            @Lazy InventoryFacade inventoryFacade,
            @Lazy UserFacade userFacade
    ) {
        this.purchaseRepository = purchaseRepository;
        this.purchaseMapper = purchaseMapper;
        this.supplierFacade = supplierFacade;
        this.productFacade = productFacade;
        this.inventoryFacade = inventoryFacade;
        this.userFacade = userFacade;
    }

    @Override
    @Transactional
    public PurchaseDto registerPurchase(CreatePurchaseCommand command) {
        return registerPurchase(command, null);
    }

    @Override
    @Transactional
    public PurchaseDto registerPurchase(CreatePurchaseCommand command, String idempotencyKey) {
        final String key = normalizeIdempotencyKey(idempotencyKey);
        final Long storeId = requireCurrentStoreId();

        // Fast-path de idempotencia: un reenvio secuencial con la misma clave devuelve la
        // compra original sin volver a incrementar inventario ni actualizar precios.
        if (key != null) {
            Optional<PurchaseDto> existing = purchaseRepository.findByIdempotencyKey(key)
                    .filter(p -> p.getStoreId().equals(storeId))
                    .map(purchaseMapper::toDto);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        if (command.supplierId() == null) {
            throw new IllegalArgumentException("El proveedor es obligatorio");
        }
        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("La compra debe contener al menos un ítem");
        }

        // 1. Validate active supplier (RN-SUPP-001)
        SupplierDto supplier = supplierFacade.getById(command.supplierId())
                .orElseThrow(() -> new EntityNotFoundException("Proveedor no encontrado con ID: " + command.supplierId()));
        if (!supplier.active()) {
            throw new IllegalArgumentException("No se pueden asociar compras a proveedores inactivos (RN-SUPP-001)");
        }

        // Get current user
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String username = (auth != null) ? auth.getName() : "admin";
        Long userId = userFacade.findByUsername(username)
                .map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));

        Purchase purchase = new Purchase();
        purchase.setStoreId(storeId);
        purchase.setSupplierId(command.supplierId());
        purchase.setInvoiceNumber(command.invoiceNumber() != null ? command.invoiceNumber().trim() : null);
        purchase.setUserId(userId);
        purchase.setTotalAmount(BigDecimal.ZERO);

        BigDecimal total = BigDecimal.ZERO;
        List<PurchaseItem> items = new ArrayList<>();

        // Before the first price or stock write: see ProductFacade.lockStock.
        productFacade.lockStock(command.items().stream().map(CreatePurchaseItemCommand::productId).toList());

        for (CreatePurchaseItemCommand itemCommand : command.items()) {
            if (itemCommand.productId() == null) {
                throw new IllegalArgumentException("El ID del producto es obligatorio en los ítems");
            }
            if (itemCommand.quantity() <= 0) {
                throw new IllegalArgumentException("La cantidad en cada ítem debe ser mayor a cero");
            }
            if (itemCommand.unitCost() == null || itemCommand.unitCost().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("El costo unitario de los productos no puede ser negativo");
            }

            ProductDto product = productFacade.getById(itemCommand.productId())
                    .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + itemCommand.productId()));
            // Bought by weight: quantity is grams (1 g – 100 kg) and unitCost is the cost per kilo, which stays the
            // product's purchase price (weighed-products.md, RN-PESO-006).
            boolean weighed = product.soldByWeight();
            if (weighed) {
                if (itemCommand.presentationId() != null) {
                    throw new IllegalArgumentException("Un producto por peso no se compra por presentación");
                }
                WeightPricing.requireValidWeight(itemCommand.quantity());
            }

            // By presentation: quantity is in packs and unitCost is the cost of one pack; the stock takes loose units and
            // the product's purchase price stays per loose unit (RN-PRES-006).
            PresentationDto presentation = null;
            int units = itemCommand.quantity();
            BigDecimal costPerUnit = itemCommand.unitCost();
            if (itemCommand.presentationId() != null) {
                presentation = productFacade.findActivePresentation(itemCommand.productId(), itemCommand.presentationId())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "La presentación " + itemCommand.presentationId() + " no existe o está inactiva para este producto"));
                try {
                    units = Math.multiplyExact(itemCommand.quantity(), presentation.unitsPerPresentation());
                } catch (ArithmeticException e) {
                    throw new IllegalArgumentException("La cantidad de presentaciones es demasiado grande");
                }
                costPerUnit = itemCommand.unitCost()
                        .divide(BigDecimal.valueOf(presentation.unitsPerPresentation()), 2, RoundingMode.HALF_UP);
            }

            // Update product purchase price (RN-PUR-002)
            productFacade.updatePurchasePrice(itemCommand.productId(), costPerUnit);

            // Register movement in Inventory module (incrementa stock internamente)
            String movementReason = "Compra registrada " + (command.invoiceNumber() != null ? "Factura: " + command.invoiceNumber() : "");
            // Con expirationDate la entrada guarda también el lote (misma transacción: si falla, no queda stock subido).
            inventoryFacade.registerMovement(itemCommand.productId(), "COMPRA", units, movementReason,
                    itemCommand.expirationDate(), itemCommand.lotCode());

            BigDecimal subtotal = WeightPricing.amount(itemCommand.unitCost(), itemCommand.quantity(), weighed);
            total = total.add(subtotal);

            PurchaseItem purchaseItem = new PurchaseItem();
            purchaseItem.setPurchase(purchase);
            purchaseItem.setProductId(itemCommand.productId());
            purchaseItem.setQuantity(itemCommand.quantity());
            purchaseItem.setUnitCost(itemCommand.unitCost());
            purchaseItem.setSubtotal(subtotal);
            purchaseItem.setUnits(units);
            purchaseItem.setSoldByWeight(weighed);
            if (presentation != null) {
                purchaseItem.setPresentationId(presentation.id());
                purchaseItem.setPresentationName(presentation.name());
            }
            items.add(purchaseItem);
        }

        purchase.setTotalAmount(total);
        purchase.setItems(items);
        purchase.setIdempotencyKey(key);

        // saveAndFlush fuerza la validacion de las restricciones unicas (idempotency_key y
        // supplier_id+invoice_number) dentro de esta transaccion; una violacion revierte el
        // incremento de inventario y la actualizacion de precios ya aplicados arriba.
        Purchase saved = purchaseRepository.saveAndFlush(purchase);
        return purchaseMapper.toDto(saved);
    }

    @Override
    public Optional<PurchaseDto> findByIdempotencyKey(String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key == null) {
            return Optional.empty();
        }
        return purchaseRepository.findByIdempotencyKey(key)
                .filter(p -> p.getStoreId().equals(TenantContext.getStoreId()))
                .map(purchaseMapper::toDto);
    }

    @Override
    public Optional<PurchaseDto> getById(Long id) {
        return purchaseRepository.findById(id)
                .filter(p -> p.getStoreId().equals(TenantContext.getStoreId()))
                .map(purchaseMapper::toDto);
    }

    @Override
    public Optional<PurchaseDto> findBySupplierInvoice(Long supplierId, String invoiceNumber) {
        String invoiceKey = invoiceNumber == null ? "" : invoiceNumber.replace(" ", "").toUpperCase(Locale.ROOT);
        if (supplierId == null || invoiceKey.isEmpty()) {
            return Optional.empty();
        }
        return purchaseRepository.findBySupplierInvoiceKey(requireCurrentStoreId(), supplierId, invoiceKey).stream()
                .findFirst()
                .map(purchaseMapper::toDto);
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public Page<PurchaseDto> searchPurchases(
            Long supplierId,
            LocalDateTime dateFrom,
            LocalDateTime dateTo,
            Pageable pageable
    ) {
        return purchaseRepository.searchPurchases(requireCurrentStoreId(), supplierId, dateFrom, dateTo, pageable)
                .map(purchaseMapper::toDto);
    }

    private static Long requireCurrentStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
