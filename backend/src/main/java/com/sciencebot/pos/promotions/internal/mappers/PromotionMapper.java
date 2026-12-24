package com.sciencebot.pos.promotions.internal.mappers;

import com.sciencebot.pos.promotions.PromotionDto;
import com.sciencebot.pos.promotions.internal.entities.Promotion;
import org.springframework.stereotype.Component;

@Component
public class PromotionMapper {

    public PromotionDto toDto(Promotion promotion) {
        return new PromotionDto(promotion.getId(), promotion.getName(), promotion.getAmount(),
                promotion.getMinPurchase(), promotion.getValidFrom(), promotion.getValidUntil(), promotion.blockedDateList());
    }
}
