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

/** Deleting a store on the migrated schema must remove its catalog rows (V56) instead of failing on the foreign key. */
class BrochureStorePurgeTest {

    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;

    @BeforeEach
    void migrate() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:purge_brochures_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(dataSource);
        // H2 cross-connection CHECK bug: remove only this fixture constraint, not foreign keys.
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT CK_stores_status").update();
        jdbc.sql("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES "
                + "(9200,'Probe','probe@local.test',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)").update();
    }

    @Test
    void theCatalogFilesAndTheCodeAreRemovedWithTheStore() {
        jdbc.sql("INSERT INTO store_brochure_links(store_id,public_code,created_at) VALUES "
                + "(9200,'abcdefghjkmn',CURRENT_TIMESTAMP)").update();
        jdbc.sql("INSERT INTO store_brochure_files(store_id,title,file_key,file_url,content_type,size_bytes,position,"
                + "created_at) VALUES (9200,'Lista','brochure/tienda-9200/a.pdf','https://cdn.test/a.pdf',"
                + "'application/pdf',3,1,CURRENT_TIMESTAMP)").update();

        new TransactionTemplate(new DataSourceTransactionManager(dataSource))
                .executeWithoutResult(status -> new StorePurgeDao(jdbc).purge(9200L));

        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM stores WHERE id=9200").query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM store_brochure_files WHERE store_id=9200")
                .query(Long.class).single());
        assertEquals(0L, jdbc.sql("SELECT COUNT(*) FROM store_brochure_links WHERE store_id=9200")
                .query(Long.class).single());
    }
}
