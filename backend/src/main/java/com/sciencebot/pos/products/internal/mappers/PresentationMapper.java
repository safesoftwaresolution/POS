package com.sciencebot.pos.products.internal.mappers;

import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.internal.entities.ProductPresentation;
import org.springframework.stereotype.Component;

@Component
public class PresentationMapper {

    public PresentationDto toDto(ProductPresentation presentation) {
        return new PresentationDto(
                presentation.getId(),
                presentation.getProductId(),
                presentation.getName(),
                presentation.getUnitsPerPresentation(),
                presentation.getSalePrice(),
                presentation.getBarcode(),
                presentation.getUnitMeasureCode(),
                presentation.isActive()
        );
    }
}
