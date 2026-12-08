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

/** Deleting a store on the migrated schema must cope with the tables of purchases from invoice photos. */
class PurchaseImportStorePurgeTest {

    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void migrate() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:purge_imports_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
        // H2 cross-connection CHECK bug: remove only this fixture constraint, not foreign keys.
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT CK_stores_status").update();
        jdbc.sql("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES "
                + "(9100,'Probe','probe@local.test',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)").update();
    }

    @Test
    void theCostRuleIsRemovedWithTheStore() {
        jdbc.sql("INSERT INTO purchase_import_settings(store_id,cost_includes_tax) VALUES (9100,FALSE)").update();

        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new StorePurgeDao(jdbc).purge(9100L));

        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM stores WHERE id=9100").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM purchase_import_settings WHERE store_id=9100")
                .query(Long.class).single());
    }

    @Test
    void evidenceIsCountedSoTheStoreCanBeProtected() {
        var dao = new StorePurgeDao(jdbc);
        assertEquals(0L, dao.countPurchaseInvoiceEvidence(9100L));
        jdbc.sql("SET REFERENTIAL_INTEGRITY FALSE").update();
        jdbc.sql("INSERT INTO purchase_invoice_audits(store_id,purchase_id,confirmed_by,confirmed_at,"
                + "cost_includes_tax,reading_json,confirmed_json) VALUES "
                + "(9100,1,'a',CURRENT_TIMESTAMP,TRUE,'{}','{}')").update();

        assertEquals(1L, dao.countPurchaseInvoiceEvidence(9100L));
    }
}
