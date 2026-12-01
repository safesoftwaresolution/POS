package com.sciencebot.pos.stores.internal.mappers;

import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.PlanExtraPackDto;
import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class PlanMapper {

    /** The packs go ordered by documents ascending whatever order they come in; a null list means no packs. */
    public PlanDto toDto(PlanEntity plan, List<PlanExtraPack> packs) {
        List<PlanExtraPackDto> extraPacks = packs == null ? List.of() : packs.stream()
                .sorted(Comparator.comparingInt(PlanExtraPack::getDocuments))
                .map(this::toDto)
                .toList();
        return new PlanDto(plan.getCode(), plan.getName(), plan.getMaxAdditionalUsers(),
                1 + plan.getMaxAdditionalUsers(), plan.getMonthlyPrice(), plan.getYearlyPrice(),
                plan.getIncludedDocumentsPerYear(), plan.isBillingIncluded(), extraPacks);
    }

    public PlanExtraPackDto toDto(PlanExtraPack pack) {
        return new PlanExtraPackDto(pack.getDocuments(), pack.getPrice());
    }
}
