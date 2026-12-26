package com.sciencebot.pos.sales.internal.services;

import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.services.ServiceFacade;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.sales.*;
import com.sciencebot.pos.sales.internal.entities.SaleItem;
import com.sciencebot.pos.combos.ComboComponentDto;
import com.sciencebot.pos.combos.ComboDto;
import com.sciencebot.pos.promotions.ProductPromotionPriceDto;
import com.sciencebot.pos.sales.internal.entities.SaleItemComponent;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.WeightPricing;
import com.sciencebot.pos.services.ServiceDto;
import org.springframework.context.annotation.Lazy;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** Turns a requested line into a sale line, priced from the store catalog, and moves its stock. */
@Component
class SaleLineBuilder {

    /** sale_items.item_name length: the promotion name is added to the line name only when it fits. */
    private static final int ITEM_NAME_MAX_LENGTH = 150;

    private final ProductFacade productFacade;
    private final ServiceFacade serviceFacade;
    private final InventoryFacade inventoryFacade;
    private final ComboFacade comboFacade;
    private final PromotionFacade promotionFacade;

    SaleLineBuilder(@Lazy ProductFacade productFacade, @Lazy ServiceFacade serviceFacade,
                    @Lazy InventoryFacade inventoryFacade, @Lazy ComboFacade comboFacade,
                    @Lazy PromotionFacade promotionFacade) {
        this.productFacade = productFacade;
        this.serviceFacade = serviceFacade;
        this.inventoryFacade = inventoryFacade;
        this.comboFacade = comboFacade;
        this.promotionFacade = promotionFacade;
    }

    /**
     * One line priced from the store catalog, moving its stock. {@code checkStock} is off for a correction: the atomic
     * update still refuses to oversell, and the product already loaded may not show what was just put back.
     */
    SaleItem build(CreateSaleItemCommand itemCommand, String invoiceNumber, boolean checkStock) {
        if (itemCommand.serviceId() != null) {
            return buildServiceItem(itemCommand);
        }
        return itemCommand.comboId() != null ? buildComboItem(itemCommand, invoiceNumber)
                : buildProductItem(itemCommand, invoiceNumber, checkStock);
    }

    /** Línea de producto: valida stock (RN-INV-001) y descuenta inventario con un movimiento VENTA. */
    private SaleItem buildProductItem(CreateSaleItemCommand itemCommand, String invoiceNumber, boolean checkStock) {
        ProductDto product = productFacade.getById(itemCommand.productId())
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + itemCommand.productId()));
        if (!product.active()) {
            throw new IllegalArgumentException("El producto " + product.name() + " está inactivo y no se puede vender");
        }
        // Sold by weight: the quantity is grams (1 g – 100 kg) and the price is per kilo (weighed-products.md, RN-PESO-002).
        if (product.soldByWeight()) {
            if (itemCommand.presentationId() != null) {
                throw new IllegalArgumentException("Un producto por peso no se vende por presentación");
            }
            WeightPricing.requireValidWeight(itemCommand.quantity());
        }
        // Presentación (paquete...): el precio y las unidades por presentación salen del servidor, nunca del cliente.
        PresentationDto presentation = null;
        if (itemCommand.presentationId() != null) {
            presentation = productFacade.findActivePresentation(itemCommand.productId(), itemCommand.presentationId())
                    .orElseThrow(() -> new IllegalArgumentException("La presentación no existe o está inactiva para el producto " + product.name()));
        }
        int perPresentation = presentation == null ? 1 : presentation.unitsPerPresentation();
        int units;
        try {
            units = Math.multiplyExact(itemCommand.quantity(), perPresentation);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("La cantidad es demasiado grande para el producto " + product.name());
        }
        if (checkStock && product.quantityAvailable() < units) {
            throw new IllegalArgumentException("Stock insuficiente para el producto: " + product.name() + " (Disponible: "
                    + product.quantityAvailable() + (product.soldByWeight() ? " g)" : " unidades)"));
        }

        // Register movement in Inventory module (descuenta stock internamente, siempre en unidades sueltas)
        inventoryFacade.registerMovement(itemCommand.productId(), "VENTA", units, "Venta registrada Factura: " + invoiceNumber);

        BigDecimal unitPrice = presentation == null ? product.salePrice() : presentation.salePrice();
        String itemName = presentation == null ? product.name() : product.name() + " — " + presentation.name();
        // Product promotion: a fixed price valid today for exactly this product and presentation. The server takes the
        // price from it and the line keeps its name and the regular price it replaced (receipt and invoice show it).
        ProductPromotionPriceDto promotion = null;
        BigDecimal regularPrice = null;
        if (itemCommand.productPromotionId() != null) {
            if (product.soldByWeight()) {
                throw new IllegalArgumentException("Un producto por peso no admite promociones de precio fijo");
            }
            promotion = promotionFacade.priceForSale(itemCommand.productPromotionId(), product.id(),
                    presentation == null ? null : presentation.id());
            promotion.requireCompleteGroups(itemCommand.quantity());
            regularPrice = unitPrice;
            unitPrice = promotion.price();
            String tagged = itemName + " (" + promotion.name() + ")";
            if (tagged.length() <= ITEM_NAME_MAX_LENGTH) {
                itemName = tagged;
            }
        }
        SaleItem saleItem = priced(SaleItemType.PRODUCT, itemName, unitPrice, product.taxRate(), itemCommand.quantity(),
                product.soldByWeight());
        saleItem.setProductId(itemCommand.productId());
        saleItem.setUnits(units);
        if (promotion != null) {
            saleItem.setProductPromotionId(promotion.id());
            saleItem.setPromotionName(promotion.name());
            saleItem.setRegularUnitPrice(regularPrice);
            saleItem.setPromotionQuantity(promotion.requiredQuantity() > 1 ? promotion.requiredQuantity() : null);
        }
        if (presentation != null) {
            saleItem.setPresentationId(presentation.id());
            saleItem.setPresentationName(presentation.name());
            saleItem.setUnitMeasureCode(presentation.unitMeasureCode());
        }
        return saleItem;
    }

    /** Línea de servicio: no tiene stock, así que no valida existencias ni mueve inventario. */
    private SaleItem buildServiceItem(CreateSaleItemCommand itemCommand) {
        ServiceDto service = serviceFacade.getById(itemCommand.serviceId())
                .orElseThrow(() -> new EntityNotFoundException("Servicio no encontrado con ID: " + itemCommand.serviceId()));
        if (!service.active()) {
            throw new IllegalArgumentException("El servicio " + service.name() + " está inactivo y no se puede vender");
        }

        SaleItem saleItem = priced(SaleItemType.SERVICE, service.name(), service.price(), service.taxRate(), itemCommand.quantity());
        saleItem.setServiceId(itemCommand.serviceId());
        saleItem.setUnitMeasureCode(service.unitMeasureCode());
        saleItem.setUnspscCode(service.unspscCode());
        return saleItem;
    }

    /**
     * Línea de combo: UNA línea con el nombre, el precio y el IVA del combo (RN-COMBO-005). Descuenta el stock de cada
     * componente con el mismo movimiento VENTA (UPDATE atómico); si uno no alcanza, la excepción revierte toda la venta.
     * Guarda una copia de lo que movió cada producto para devoluciones y reportes.
     */
    private SaleItem buildComboItem(CreateSaleItemCommand itemCommand, String invoiceNumber) {
        if (itemCommand.presentationId() != null) {
            throw new IllegalArgumentException("Una línea de combo no lleva presentación: la traen sus productos");
        }
        ComboDto combo = comboFacade.getById(itemCommand.comboId())
                .orElseThrow(() -> new EntityNotFoundException("Combo no encontrado con ID: " + itemCommand.comboId()));
        if (!combo.active()) {
            throw new IllegalArgumentException("El combo " + combo.name() + " está inactivo y no se puede vender");
        }
        if (!combo.sellable()) {
            throw new IllegalArgumentException("El combo " + combo.name()
                    + " tiene productos o presentaciones inactivos y no se puede vender");
        }

        SaleItem saleItem = priced(SaleItemType.COMBO, combo.name(), combo.salePrice(), combo.taxRate(), itemCommand.quantity());
        saleItem.setComboId(combo.id());
        for (ComboComponentDto component : combo.components()) {
            int units;
            try {
                units = Math.multiplyExact(itemCommand.quantity(), Math.multiplyExact(component.quantity(), component.unitsPerPresentation()));
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("La cantidad es demasiado grande para el combo " + combo.name());
            }
            inventoryFacade.registerMovement(component.productId(), "VENTA", units,
                    "Venta registrada Factura: " + invoiceNumber + " (combo " + combo.name() + ")");
            SaleItemComponent sold = new SaleItemComponent();
            sold.setSaleItem(saleItem);
            sold.setProductId(component.productId());
            sold.setPresentationId(component.presentationId());
            sold.setUnits(units);
            saleItem.getComponents().add(sold);
        }
        return saleItem;
    }

    /** Precio con IVA incluido: el impuesto se desglosa del subtotal. */
    private static SaleItem priced(SaleItemType type, String name, BigDecimal unitPrice, BigDecimal rate, int quantity) {
        return priced(type, name, unitPrice, rate, quantity, false);
    }

    /** Same, for a product that may be sold by weight: grams at a price per kilo, priced by {@link WeightPricing}. */
    private static SaleItem priced(SaleItemType type, String name, BigDecimal unitPrice, BigDecimal rate, int quantity,
                                   boolean soldByWeight) {
        BigDecimal subtotal = WeightPricing.amount(unitPrice, quantity, soldByWeight);
        BigDecimal taxRate = rate != null ? rate : BigDecimal.ZERO;
        SaleItem saleItem = new SaleItem();
        saleItem.setSoldByWeight(soldByWeight);
        saleItem.setItemType(type);
        saleItem.setItemName(name);
        saleItem.setQuantity(quantity);
        saleItem.setUnits(quantity);
        saleItem.setUnitPrice(unitPrice);
        saleItem.setSubtotal(subtotal);
        saleItem.setTaxRate(taxRate);
        saleItem.setTaxAmount(taxIncluded(subtotal, taxRate));
        return saleItem;
    }

    static BigDecimal taxIncluded(BigDecimal subtotal, BigDecimal taxRate) {
        BigDecimal taxFactor = BigDecimal.ONE.add(taxRate.divide(BigDecimal.valueOf(100), 4, java.math.RoundingMode.HALF_UP));
        return subtotal.subtract(subtotal.divide(taxFactor, 2, java.math.RoundingMode.HALF_UP));
    }
}
