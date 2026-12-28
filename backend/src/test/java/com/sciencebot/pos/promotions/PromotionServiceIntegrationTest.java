package com.sciencebot.pos.promotions;

import com.sciencebot.pos.config.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fixed-amount promotions of the store and the switch that turns them on. Real beans on H2. */
@SpringBootTest
class PromotionServiceIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9700);

    @Autowired private PromotionFacade promotions;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;

    @BeforeEach
    void setUp() {
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from promotions where store_id in (?, ?)", storeId, storeId + 1000);
        jdbc.update("delete from settings where id in (?, ?)", storeId, storeId + 1000);
        TenantContext.clear();
    }

    private static SavePromotionCommand promo(String name, String amount) {
        return new SavePromotionCommand(name, amount == null ? null : new BigDecimal(amount));
    }

    @Test
    void theSwitchStartsOffAndThePosSeesNoPromotionsWhileOff() {
        promotions.create(promo("Cliente frecuente", "2000"));

        PromotionCatalogDto admin = promotions.list();
        assertFalse(admin.enabled());
        assertEquals(1, admin.promotions().size());

        PromotionCatalogDto pos = promotions.listForPos();
        assertFalse(pos.enabled());
        assertTrue(pos.promotions().isEmpty());
    }

    @Test
    void turningTheSwitchOnShowsThePromotionsToThePosByName() {
        promotions.create(promo("Vecino", "1000"));
        promotions.create(promo("Cliente frecuente", "2500.50"));

        promotions.setEnabled(true);

        PromotionCatalogDto pos = promotions.listForPos();
        assertTrue(pos.enabled());
        assertEquals(List.of("Cliente frecuente", "Vecino"), pos.promotions().stream().map(PromotionDto::name).toList());
        assertEquals(0, new BigDecimal("2500.50").compareTo(pos.promotions().getFirst().amount()));

        promotions.setEnabled(false);
        assertTrue(promotions.listForPos().promotions().isEmpty());
        assertFalse(promotions.list().enabled());
    }

    @Test
    void createUpdateAndDelete() {
        PromotionDto created = promotions.create(promo("  Vecino  ", "1000"));
        assertEquals("Vecino", created.name());

        PromotionDto updated = promotions.update(created.id(), promo("Vecino del barrio", "1500"));
        assertEquals(created.id(), updated.id());
        assertEquals("Vecino del barrio", updated.name());
        assertEquals(0, new BigDecimal("1500").compareTo(updated.amount()));

        promotions.delete(created.id());
        assertTrue(promotions.list().promotions().isEmpty());
        assertThrows(EntityNotFoundException.class, () -> promotions.delete(created.id()));
    }

    @Test
    void nameIsRequiredShortAndUniqueInTheStoreIgnoringCase() {
        assertEquals("Indica el nombre de la promoción",
                assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("  ", "1000"))).getMessage());
        assertEquals("El nombre de la promoción admite máximo 60 caracteres",
                assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("x".repeat(61), "1000"))).getMessage());

        PromotionDto vecino = promotions.create(promo("Vecino", "1000"));
        assertEquals("Ya existe una promoción con ese nombre",
                assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("VECINO", "500"))).getMessage());
        // Renaming a promotion to its own name is not a duplicate.
        promotions.update(vecino.id(), promo("vecino", "1000"));

        // Another store can use the same name.
        TenantContext.setStoreId(storeId + 1000);
        promotions.create(promo("Vecino", "1000"));
    }

    @Test
    void amountMustBePositiveWithAtMostTwoDecimals() {
        String message = "El valor de la promoción debe ser mayor que cero, con máximo dos decimales";
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("A", null))).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("A", "0"))).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("A", "-100"))).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("A", "10.001"))).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> promotions.create(promo("A", "1000000001"))).getMessage());
    }

    @Test
    void anotherStoresPromotionIsInvisible() {
        PromotionDto mine = promotions.create(promo("Vecino", "1000"));

        TenantContext.setStoreId(storeId + 1000);
        assertTrue(promotions.list().promotions().isEmpty());
        assertThrows(EntityNotFoundException.class, () -> promotions.update(mine.id(), promo("Robada", "1")));
        assertThrows(EntityNotFoundException.class, () -> promotions.delete(mine.id()));
        promotions.setEnabled(true);
        assertThrows(EntityNotFoundException.class, () -> promotions.amountForSale(mine.id()));
    }

    @Test
    void amountForSaleNeedsTheSwitchOn() {
        PromotionDto vecino = promotions.create(promo("Vecino", "1000"));

        assertEquals("Las promociones están apagadas en este local",
                assertThrows(IllegalArgumentException.class, () -> promotions.amountForSale(vecino.id())).getMessage());

        promotions.setEnabled(true);
        assertEquals(0, new BigDecimal("1000").compareTo(promotions.amountForSale(vecino.id())));
        assertThrows(EntityNotFoundException.class, () -> promotions.amountForSale(999_999L));
    }
}
