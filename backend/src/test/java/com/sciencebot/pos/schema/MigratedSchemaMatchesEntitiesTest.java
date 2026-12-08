package com.sciencebot.pos.schema;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the application as dev and prod do: Flyway builds the schema and Hibernate only validates it, so a
 * mapping that drifted from the migrations fails here and not at deploy time.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:migrated_schema_validation;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class MigratedSchemaMatchesEntitiesTest {

    @Test
    void theApplicationStartsOnTheMigratedSchema() {
        // Starting the context is the assertion.
    }
}
