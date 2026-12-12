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

/** Deleting a store on the migrated schema must remove its combos (V70) before the products they point at. */
class ComboStorePurgeTest {

    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void migrate() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:purge_combos_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
        // H2 cross-connection CHECK bug: remove only this fixture constraint, not foreign keys.
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT CK_stores_status").update();
        jdbc.sql("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES "
                + "(9300,'Probe','probe@local.test',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)").update();
    }

    @Test
    void combosAndTheirComponentsAreRemovedWithTheStore() {
        // The product's category is irrelevant here; every foreign key the purge crosses stays enforced.
        jdbc.sql("SET REFERENTIAL_INTEGRITY FALSE").update();
        jdbc.sql("INSERT INTO products (id, store_id, internal_code, name, category_id, purchase_price, sale_price, "
                + "quantity_available, min_stock, active, tax_rate, created_at, updated_at) "
                + "VALUES (93001, 9300, 'CF-1', 'Café', 1, 1, 2, 10, 0, TRUE, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)").update();
        jdbc.sql("SET REFERENTIAL_INTEGRITY TRUE").update();
        jdbc.sql("INSERT INTO product_presentations(id, store_id, product_id, name, units_per_presentation, sale_price, "
                + "created_at, updated_at) VALUES (93002, 9300, 93001, 'Paquete x6', 6, 10, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)").update();
        jdbc.sql("INSERT INTO combos(id, store_id, name, sale_price, tax_rate, active, created_at, updated_at) "
                + "VALUES (93003, 9300, 'Combo', 15, 19, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)").update();
        jdbc.sql("INSERT INTO combo_items(combo_id, product_id, presentation_id, quantity) VALUES "
                + "(93003, 93001, NULL, 2), (93003, 93001, 93002, 1)").update();

        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new StorePurgeDao(jdbc).purge(9300L));

        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM stores WHERE id=9300").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM combos WHERE store_id=9300").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM combo_items WHERE combo_id=93003").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM products WHERE store_id=9300").query(Long.class).single());
    }
}
