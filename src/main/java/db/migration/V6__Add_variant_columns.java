package db.migration;

import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Adds the variant columns Hibernate already created on existing databases.
 * Every step is skipped when the object already exists. No table, row, or payment is deleted.
 * MySQL 8 and TiDB do not share one conditional ALTER syntax, so this check is done in JDBC.
 */
public class V6__Add_variant_columns extends BaseJavaMigration {

    @Override
    public boolean canExecuteInTransaction() {
        return false;
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        createProductVariantsIfMissing(connection);
        addColumnIfMissing(connection, "products", "reserved_stock", "INT NOT NULL DEFAULT 0");
        addColumnIfMissing(connection, "product_variants", "reserved_stock", "INT NOT NULL DEFAULT 0");
        addColumnIfMissing(connection, "cart_items", "variant_id", "BIGINT NULL");
        addColumnIfMissing(connection, "order_items", "variant_id", "BIGINT NULL");
        addColumnIfMissing(connection, "order_items", "color_name", "VARCHAR(50) NULL");
        addColumnIfMissing(connection, "pending_checkout_items", "variant_id", "BIGINT NULL");
        addColumnIfMissing(connection, "pending_checkout_items", "color_name", "VARCHAR(50) NULL");
        addColumnIfMissing(connection, "product_images", "variant_id", "BIGINT NULL");

        addIndexIfMissing(connection, "product_variants", "uk_variant_sku", true, "sku");
        addIndexIfMissing(connection, "product_variants", "uk_product_color", true, "product_id", "color_name");
        addIndexIfMissing(connection, "product_variants", "idx_variant_product", false, "product_id");
        addIndexIfMissing(connection, "cart_items", "uk_cart_variant", true, "cart_id", "variant_id");

        addForeignKeyIfMissing(connection, "product_variants", "product_id", "products", "id", "fk_product_variants_product");
        addForeignKeyIfMissing(connection, "cart_items", "variant_id", "product_variants", "id", "fk_cart_items_variant");
        addForeignKeyIfMissing(connection, "order_items", "variant_id", "product_variants", "id", "fk_order_items_variant");
        addForeignKeyIfMissing(connection, "pending_checkout_items", "variant_id", "product_variants", "id", "fk_pending_checkout_items_variant");
        addForeignKeyIfMissing(connection, "product_images", "variant_id", "product_variants", "id", "fk_product_images_variant");

        dropIndexIfExists(connection, "cart_items", "uk_cart_product");
        addUniqueRazorpayOrderIdIfSafe(connection);
    }

    private void createProductVariantsIfMissing(Connection connection) throws SQLException {
        if (tableExists(connection, "product_variants")) {
            return;
        }
        execute(connection, """
                CREATE TABLE product_variants (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  created_at DATETIME(6) NOT NULL,
                  updated_at DATETIME(6) NOT NULL,
                  active BIT(1) NOT NULL,
                  color_name VARCHAR(50) NOT NULL,
                  price DECIMAL(12,2) NULL,
                  reserved_stock INT NOT NULL DEFAULT 0,
                  sku VARCHAR(80) NOT NULL,
                  stock_quantity INT NOT NULL DEFAULT 0,
                  product_id BIGINT NOT NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_variant_sku (sku),
                  UNIQUE KEY uk_product_color (product_id, color_name),
                  KEY idx_variant_product (product_id),
                  CONSTRAINT fk_product_variants_product FOREIGN KEY (product_id) REFERENCES products (id)
                ) DEFAULT CHARSET=utf8mb4
                """);
    }

    private void addUniqueRazorpayOrderIdIfSafe(Connection connection) throws SQLException {
        if (indexExists(connection, "payments", "uk_payments_razorpay_order_id")) {
            return;
        }
        int duplicates = count(connection, """
                SELECT COUNT(*) FROM (
                    SELECT razorpay_order_id
                    FROM payments
                    WHERE razorpay_order_id IS NOT NULL
                    GROUP BY razorpay_order_id
                    HAVING COUNT(*) > 1
                ) duplicate_orders
                """);
        if (duplicates > 0) {
            throw new FlywayException(
                    "Refusing to add uk_payments_razorpay_order_id because duplicate razorpay_order_id values exist. "
                            + "No payment rows were changed. Resolve the duplicates, then restart.");
        }
        execute(connection, "ALTER TABLE payments ADD UNIQUE KEY uk_payments_razorpay_order_id (razorpay_order_id)");
    }

    private void addColumnIfMissing(Connection connection, String table, String column, String definition) throws SQLException {
        requireIdentifier(table);
        requireIdentifier(column);
        if (columnExists(connection, table, column)) {
            return;
        }
        execute(connection, "ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    private void addIndexIfMissing(Connection connection, String table, String index, boolean unique, String... columns)
            throws SQLException {
        requireIdentifier(table);
        requireIdentifier(index);
        if (indexExists(connection, table, index)) {
            return;
        }
        StringBuilder sql = new StringBuilder(unique ? "CREATE UNIQUE INDEX " : "CREATE INDEX ");
        sql.append(index).append(" ON ").append(table).append(" (");
        for (int i = 0; i < columns.length; i++) {
            requireIdentifier(columns[i]);
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(columns[i]);
        }
        sql.append(')');
        execute(connection, sql.toString());
    }

    private void addForeignKeyIfMissing(Connection connection, String table, String column, String referencedTable,
                                        String referencedColumn, String constraint) throws SQLException {
        requireIdentifier(table);
        requireIdentifier(column);
        requireIdentifier(referencedTable);
        requireIdentifier(referencedColumn);
        requireIdentifier(constraint);
        if (foreignKeyExists(connection, table, column, referencedTable)) {
            return;
        }
        execute(connection, "ALTER TABLE " + table
                + " ADD CONSTRAINT " + constraint
                + " FOREIGN KEY (" + column + ") REFERENCES " + referencedTable + " (" + referencedColumn + ")");
    }

    private void dropIndexIfExists(Connection connection, String table, String index) throws SQLException {
        requireIdentifier(table);
        requireIdentifier(index);
        if (!indexExists(connection, table, index)) {
            return;
        }
        execute(connection, "ALTER TABLE " + table + " DROP INDEX " + index);
    }

    private boolean tableExists(Connection connection, String table) throws SQLException {
        return count(connection, """
                SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                """, table) > 0;
    }

    private boolean columnExists(Connection connection, String table, String column) throws SQLException {
        return count(connection, """
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?
                """, table, column) > 0;
    }

    private boolean indexExists(Connection connection, String table, String index) throws SQLException {
        return count(connection, """
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?
                """, table, index) > 0;
    }

    private boolean foreignKeyExists(Connection connection, String table, String column, String referencedTable)
            throws SQLException {
        return count(connection, """
                SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = ?
                  AND COLUMN_NAME = ?
                  AND REFERENCED_TABLE_NAME = ?
                """, table, column, referencedTable) > 0;
    }

    private int count(Connection connection, String sql, String... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setString(i + 1, params[i]);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private void requireIdentifier(String name) {
        if (name == null || !name.matches("[a-z_]+")) {
            throw new FlywayException("Refusing to run schema SQL for an unexpected identifier");
        }
    }
}
