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

/** Resetting a store's sales on the migrated schema (every foreign key enforced) leaves catalog and other stores alone. */
class StoreSalesResetTest {

    private static final long STORE = 9400L;
    private static final long OTHER = 9500L;

    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void migrate() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:sales_reset_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
        // H2 cross-connection CHECK bug: remove only these fixture constraints, not foreign keys.
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT CK_stores_status").update();
        seedOperation(STORE);
        seedOperation(OTHER);
    }

    @Test
    void salesAndEverythingHangingFromThemAreRemoved_keepingCatalogStockAndOtherStores() {
        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new StorePurgeDao(jdbc).resetSales(STORE));

        for (String table : new String[]{"sales", "sale_returns", "sale_correction_requests", "electronic_invoices",
                "cash_sessions", "cash_movements", "credit_movements"}) {
            assertEquals(0L, countByStore(table, STORE), table);
            assertEquals(1L, countByStore(table, OTHER), table + " of the other store");
        }
        for (String table : new String[]{"sale_items", "sale_payments", "sale_return_items", "sale_item_components",
                "cash_session_totals"}) {
            assertEquals(1L, one("SELECT COUNT(*) FROM " + table), table + " keeps only the other store's row");
        }
        assertEquals(0L, one("SELECT CAST(SUM(balance) AS BIGINT) FROM credit_accounts WHERE store_id = " + STORE));
        assertEquals(500L, one("SELECT CAST(SUM(credit_limit) AS BIGINT) FROM credit_accounts WHERE store_id = " + STORE));
        assertEquals(10L, one("SELECT quantity_available FROM products WHERE store_id = " + STORE));
        assertEquals(1L, countByStore("customers", STORE));
    }

    @Test
    void onlyDocumentsThatCanExistAtDianInProductionBlockTheReset() {
        assertEquals(0L, new StorePurgeDao(jdbc).countProductionDocuments(STORE));

        jdbc.sql("UPDATE electronic_invoices SET environment = 'PRODUCTION', status = 'REJECTED' WHERE store_id = " + STORE).update();
        assertEquals(0L, new StorePurgeDao(jdbc).countProductionDocuments(STORE));

        jdbc.sql("UPDATE electronic_invoices SET status = 'ERROR' WHERE store_id = " + STORE).update();
        assertEquals(1L, new StorePurgeDao(jdbc).countProductionDocuments(STORE));

        jdbc.sql("UPDATE electronic_invoices SET environment = NULL, status = 'VALIDATED' WHERE store_id = " + STORE).update();
        assertEquals(1L, new StorePurgeDao(jdbc).countProductionDocuments(STORE));
    }

    private long countByStore(String table, long storeId) {
        return one("SELECT COUNT(*) FROM " + table + " WHERE store_id = " + storeId);
    }

    private long one(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    /** One row of every kind the store's operation produces; ids are derived from the store id. */
    private void seedOperation(long store) {
        jdbc.sql("SET REFERENTIAL_INTEGRITY FALSE").update();
        String s = String.valueOf(store);
        String id = String.valueOf(store + 1);
        run("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES (" + s + ",'S" + s + "','s" + s + "@local.test',NOW(),NOW())");
        run("INSERT INTO products (id, store_id, internal_code, name, category_id, purchase_price, sale_price, "
                + "quantity_available, min_stock, active, tax_rate, created_at, updated_at) VALUES (" + id + "," + s
                + ",'P','Café',1,1,2,10,0,TRUE,0,NOW(),NOW())");
        run("INSERT INTO customers (id, store_id, identification, full_name, created_at, updated_at) VALUES ("
                + id + "," + s + ",'" + s + "','C',NOW(),NOW())");
        run("INSERT INTO cash_sessions (id, store_id, user_id, status, opening_float, opened_at, last_activity_at) VALUES ("
                + id + "," + s + ",1,'OPEN',0,NOW(),NOW())");
        run("INSERT INTO cash_session_totals VALUES (" + id + ",'CASH',2)");
        run("INSERT INTO cash_movements (store_id, session_id, user_id, type, amount, reason, created_at) VALUES ("
                + s + "," + id + ",1,'IN',1,'x',NOW())");
        run("INSERT INTO sales (id, store_id, invoice_number, customer_id, total_amount, cash_received, cash_change, "
                + "user_id, created_at, cash_session_id) VALUES (" + id + "," + s + ",'F" + s + "'," + id + ",2,2,0,1,NOW()," + id + ")");
        run("INSERT INTO sale_items (id, sale_id, product_id, quantity, unit_price, subtotal, units) VALUES ("
                + id + "," + id + "," + id + ",1,2,2,1)");
        run("INSERT INTO sale_item_components (sale_item_id, product_id, units) VALUES (" + id + "," + id + ",1)");
        run("INSERT INTO sale_payments (sale_id, payment_method, amount) VALUES (" + id + ",'CASH',2)");
        run("INSERT INTO sale_returns (id, sale_id, store_id, user_id, total_refund, created_at, cash_session_id) VALUES ("
                + id + "," + id + "," + s + ",1,2,NOW()," + id + ")");
        run("INSERT INTO sale_return_items (sale_return_id, sale_item_id, product_id, quantity, unit_price, subtotal, units) "
                + "VALUES (" + id + "," + id + "," + id + ",1,2,2,1)");
        run("INSERT INTO sale_correction_requests (store_id, sale_id, type, reason, status, requested_by, requested_at) VALUES ("
                + s + "," + id + ",'VOID','x','PENDING',1,NOW())");
        run("INSERT INTO electronic_invoices (store_id, sale_id, status, environment, created_at, updated_at) VALUES ("
                + s + "," + id + ",'VALIDATED','SANDBOX',NOW(),NOW())");
        run("INSERT INTO credit_accounts (id, store_id, customer_id, balance, credit_limit, created_at, updated_at) VALUES ("
                + id + "," + s + "," + id + ",7,500,NOW(),NOW())");
        run("INSERT INTO credit_movements (store_id, account_id, customer_id, type, amount, balance_after, sale_id, "
                + "created_at, cash_session_id) VALUES (" + s + "," + id + "," + id + ",'CHARGE',7,7," + id + ",NOW()," + id + ")");
        jdbc.sql("SET REFERENTIAL_INTEGRITY TRUE").update();
    }

    private void run(String sql) {
        jdbc.sql(sql).update();
    }
}
