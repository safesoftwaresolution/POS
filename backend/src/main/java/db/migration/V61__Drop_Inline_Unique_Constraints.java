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
 * V1 declared these columns {@code UNIQUE} inline, without a constraint name. V25 dropped them by the name PostgreSQL
 * gives them, which H2 does not use, so on H2 they stayed unique across the platform: a second store could not create
 * its "Cliente General" or repeat a product code. The name is looked up here instead. Uniqueness per store
 * ({@code UK_*_store_*}, V9) spans two columns and is kept. Does nothing where V25 already dropped them.
 */
public class V61__Drop_Inline_Unique_Constraints extends BaseJavaMigration {

    private static final String[][] COLUMNS = {
            {"products", "internal_code"},
            {"products", "barcode"},
            {"customers", "identification"},
            {"suppliers", "tax_id"},
    };

    /** Unique constraints whose only column is the given one. */
    private static final String SINGLE_COLUMN_UNIQUES = """
            SELECT tc.constraint_name
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage k
              ON k.constraint_schema = tc.constraint_schema AND k.constraint_name = tc.constraint_name
             AND k.table_name = tc.table_name
            WHERE tc.constraint_type = 'UNIQUE' AND LOWER(tc.table_schema) = LOWER(?) AND LOWER(tc.table_name) = ?
            GROUP BY tc.constraint_name
            HAVING COUNT(*) = 1 AND MIN(LOWER(k.column_name)) = ?
            """;

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        for (String[] column : COLUMNS) {
            for (String constraint : singleColumnUniques(connection, column[0], column[1])) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("ALTER TABLE " + column[0] + " DROP CONSTRAINT " + constraint);
                }
            }
        }
    }

    private static List<String> singleColumnUniques(Connection connection, String table, String column)
            throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(SINGLE_COLUMN_UNIQUES)) {
            query.setString(1, connection.getSchema());
            query.setString(2, table);
            query.setString(3, column);
            try (ResultSet rows = query.executeQuery()) {
                List<String> names = new ArrayList<>();
                while (rows.next()) {
                    names.add(rows.getString(1));
                }
                return names;
            }
        }
    }
}
