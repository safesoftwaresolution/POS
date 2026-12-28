package com.sciencebot.pos.sales;

import com.sciencebot.pos.sales.internal.entities.Sale;
import com.sciencebot.pos.sales.internal.repositories.SaleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The sales list shows the most recent sale first. */
@SpringBootTest
@Transactional
class SaleSearchOrderTest {

    private static final long STORE = 9201L;

    @Autowired
    private SaleRepository sales;

    @Autowired
    private JdbcTemplate jdbc;

    private long saleAt(String number, LocalDateTime createdAt) {
        Sale sale = new Sale();
        sale.setStoreId(STORE);
        sale.setUserId(1L);
        sale.setCustomerId(1L);
        sale.setInvoiceNumber(number);
        sale.setTotalAmount(BigDecimal.TEN);
        sale.setCashReceived(BigDecimal.TEN);
        sale.setCashChange(BigDecimal.ZERO);
        sale.setPaymentMethod("CASH");
        long id = sales.saveAndFlush(sale).getId();
        // created_at is set on persist and is not updatable through the entity.
        jdbc.update("UPDATE sales SET created_at = ? WHERE id = ?", createdAt, id);
        return id;
    }

    @Test
    void searchListsTheMostRecentSaleFirst() {
        long oldest = saleAt("T-9201-1", LocalDateTime.of(2026, 12, 17, 10, 0));
        long newest = saleAt("T-9201-3", LocalDateTime.of(2026, 12, 19, 10, 0));
        long middle = saleAt("T-9201-2", LocalDateTime.of(2026, 12, 18, 10, 0));

        var page = sales.searchSales(STORE, null, null, null, null, PageRequest.of(0, 20));

        List<Long> ids = page.getContent().stream().map(Sale::getId).toList();
        assertEquals(List.of(newest, middle, oldest), ids);
    }
}
