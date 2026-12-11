package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * V3 declared {@code stores.email} {@code UNIQUE} inline, so the branches of a business could not use the owner's
 * email. The constraint has a different name in PostgreSQL and H2, so it is looked up. Uniqueness across businesses
 * is now enforced by the stores service. A plain index replaces the one the constraint provided.
 */
public class V67__Share_Store_Email_Inside_Business extends BaseJavaMigration {

    private static final String EMAIL_UNIQUES = """
            SELECT tc.constraint_name
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage k
              ON k.constraint_schema = tc.constraint_schema AND k.constraint_name = tc.constraint_name
             AND k.table_name = tc.table_name
            WHERE tc.constraint_type = 'UNIQUE' AND LOWER(tc.table_schema) = LOWER(?) AND LOWER(tc.table_name) = 'stores'
            GROUP BY tc.constraint_name
            HAVING COUNT(*) = 1 AND MIN(LOWER(k.column_name)) = 'email'
            """;

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        List<String> constraints = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(EMAIL_UNIQUES)) {
            query.setString(1, connection.getSchema());
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    constraints.add(rows.getString(1));
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            for (String constraint : constraints) {
                statement.execute("ALTER TABLE stores DROP CONSTRAINT " + constraint);
            }
            statement.execute("CREATE INDEX IF NOT EXISTS IDX_stores_email ON stores(email)");
        }
    }
}
