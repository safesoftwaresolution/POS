package com.sciencebot.pos.combos.internal.mappers;

import com.sciencebot.pos.combos.ComboComponentDto;
import com.sciencebot.pos.combos.ComboDto;
import com.sciencebot.pos.combos.internal.entities.Combo;
import com.sciencebot.pos.combos.internal.entities.ComboItem;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Combo → DTO. The components show what their product says today (name, price, active), so the products module stays
 * the only source of names, prices and presentations.
 */
@Component
public class ComboMapper {

    private final ProductFacade productFacade;

    public ComboMapper(@Lazy ProductFacade productFacade) {
        this.productFacade = productFacade;
    }

    public ComboDto toDto(Combo combo) {
        return toDto(combo, new Catalog());
    }

    /** Several combos reading each product and its presentations once. */
    public List<ComboDto> toDtos(List<Combo> combos) {
        Catalog catalog = new Catalog();
        return combos.stream().map(combo -> toDto(combo, catalog)).toList();
    }

    private ComboDto toDto(Combo combo, Catalog catalog) {
        List<ComboComponentDto> components = combo.getItems().stream()
                .map(item -> toComponent(item, catalog))
                .toList();
        BigDecimal regularPrice = components.stream()
                .map(c -> c.unitPrice().multiply(BigDecimal.valueOf(c.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean sellable = combo.isActive() && components.stream().allMatch(ComboComponentDto::active);
        return new ComboDto(combo.getId(), combo.getName(), combo.getSalePrice(), combo.getTaxRate(), combo.isActive(),
                components, regularPrice, sellable);
    }

    private ComboComponentDto toComponent(ComboItem item, Catalog catalog) {
        ProductDto product = catalog.product(item.getProductId());
        if (item.getPresentationId() == null) {
            return new ComboComponentDto(product.id(), product.name(), null, null, item.getQuantity(), 1,
                    product.salePrice(), product.active());
        }
        PresentationDto presentation = catalog.presentation(item.getProductId(), item.getPresentationId());
        if (presentation == null) {
            // Presentations are never deleted; this only guards against a broken reference.
            return new ComboComponentDto(product.id(), product.name(), item.getPresentationId(), null,
                    item.getQuantity(), 1, BigDecimal.ZERO, false);
        }
        return new ComboComponentDto(product.id(), product.name(), presentation.id(), presentation.name(),
                item.getQuantity(), presentation.unitsPerPresentation(), presentation.salePrice(),
                product.active() && presentation.active());
    }

    /** Products and presentations already read while mapping one response. */
    private final class Catalog {
        private final Map<Long, ProductDto> products = new HashMap<>();
        private final Map<Long, List<PresentationDto>> presentations = new HashMap<>();

        ProductDto product(Long productId) {
            return products.computeIfAbsent(productId, id -> productFacade.getById(id).orElseThrow());
        }

        PresentationDto presentation(Long productId, Long presentationId) {
            return presentations.computeIfAbsent(productId, productFacade::listPresentations).stream()
                    .filter(p -> p.id().equals(presentationId))
                    .findFirst()
                    .orElse(null);
        }
    }
}
