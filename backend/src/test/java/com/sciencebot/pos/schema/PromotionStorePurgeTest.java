package com.sciencebot.pos.schema;

import com.sciencebot.pos.stores.internal.repositories.StorePurgeDao;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** V74 on the migrated schema: the switch starts off and deleting a store removes its promotions. */
class PromotionStorePurgeTest {

    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void migrate() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:purge_promotions_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
        // H2 cross-connection CHECK bug: remove only this fixture constraint, not foreign keys.
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT CK_stores_status").update();
        jdbc.sql("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES "
                + "(9310,'Probe','probe@local.test',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)").update();
    }

    @Test
    void theSwitchStartsOffForAStoresSettings() {
        jdbc.sql("INSERT INTO settings(id, business_name, address, phone, updated_at) "
                + "VALUES (9310, 'Probe', 'Calle 1', '300', CURRENT_TIMESTAMP)").update();

        assertFalse(jdbc.sql("SELECT promotions_enabled FROM settings WHERE id=9310").query(Boolean.class).single());
    }

    @Test
    void promotionsAreRemovedWithTheStore() {
        jdbc.sql("INSERT INTO promotions(id, store_id, name, amount, created_at, updated_at) "
                + "VALUES (93101, 9310, 'Vecino', 1000, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)").update();

        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new StorePurgeDao(jdbc).purge(9310L));

        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM stores WHERE id=9310").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM promotions WHERE store_id=9310").query(Long.class).single());
    }
}
