package com.sciencebot.pos.stores;

import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import com.sciencebot.pos.stores.internal.mappers.PlanMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanMapperTest {

    private final PlanMapper mapper = new PlanMapper();

    private PlanEntity plan(BigDecimal monthly, BigDecimal yearly) {
        PlanEntity p = new PlanEntity();
        p.setCode("PRO");
        p.setName("Pro");
        p.setMaxAdditionalUsers(10);
        p.setSortOrder(3);
        p.setMonthlyPrice(monthly);
        p.setYearlyPrice(yearly);
        return p;
    }

    private PlanExtraPack pack(int documents, String price) {
        PlanExtraPack p = new PlanExtraPack();
        p.setPlanCode("PRO");
        p.setDocuments(documents);
        p.setPrice(new BigDecimal(price));
        return p;
    }

    @Test
    void toDto_CopiesPricesAndComputesActiveUserCap() {
        PlanDto dto = mapper.toDto(plan(new BigDecimal("99000.00"), new BigDecimal("990000.00")), List.of());

        assertEquals("PRO", dto.code());
        assertEquals("Pro", dto.name());
        assertEquals(10, dto.maxAdditionalUsers());
        assertEquals(11, dto.maxActiveUsers());
        assertEquals(new BigDecimal("99000.00"), dto.monthlyPrice());
        assertEquals(new BigDecimal("990000.00"), dto.yearlyPrice());
    }

    @Test
    void toDto_UndefinedPricesAndDocumentsStayNull_andBillingDefaultsToFalse() {
        PlanDto dto = mapper.toDto(plan(null, null), List.of());

        assertNull(dto.monthlyPrice());
        assertNull(dto.yearlyPrice());
        assertNull(dto.includedDocumentsPerYear());
        assertFalse(dto.billingIncluded());
    }

    @Test
    void toDto_CopiesDocumentsAndBillingFlag() {
        PlanEntity entity = plan(null, null);
        entity.setIncludedDocumentsPerYear(1500);
        entity.setBillingIncluded(true);

        PlanDto dto = mapper.toDto(entity, List.of());

        assertEquals(1500, dto.includedDocumentsPerYear());
        assertTrue(dto.billingIncluded());
    }

    @Test
    void toDto_PacksAreOrderedByDocumentsAscending_whateverTheInputOrder() {
        PlanDto dto = mapper.toDto(plan(null, null), List.of(pack(140, "60000.00"), pack(60, "26000.00"), pack(100, "1.00")));

        assertEquals(List.of(
                new PlanExtraPackDto(60, new BigDecimal("26000.00")),
                new PlanExtraPackDto(100, new BigDecimal("1.00")),
                new PlanExtraPackDto(140, new BigDecimal("60000.00"))), dto.extraPacks());
    }

    @Test
    void toDto_ExtraPacksAreNeverNull() {
        assertNotNull(mapper.toDto(plan(null, null), List.of()).extraPacks());
        assertTrue(mapper.toDto(plan(null, null), List.of()).extraPacks().isEmpty());
        assertNotNull(mapper.toDto(plan(null, null), null).extraPacks());
        assertTrue(mapper.toDto(plan(null, null), null).extraPacks().isEmpty());
    }
}
