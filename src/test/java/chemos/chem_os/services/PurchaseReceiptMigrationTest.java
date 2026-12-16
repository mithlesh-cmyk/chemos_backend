package chemos.chem_os.services;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class PurchaseReceiptMigrationTest {
    @Test
    void migrationsArchiveLegacyValuesAndKeepEveryRecordedPaymentAfterTheRevamp() throws Exception {
        try (var connection = DriverManager.getConnection(
                "jdbc:h2:mem:receipt_" + UUID.randomUUID() + ";MODE=PostgreSQL")) {
            try (var sql = connection.createStatement()) {
                sql.execute("CREATE TABLE purchases (id varchar(255) PRIMARY KEY, quantity_received double precision, pay_due_date date)");
                sql.execute("INSERT INTO purchases VALUES ('po', 12.5, DATE '2026-01-01')");
            }
            run(connection, "V1__purchase_receipts.sql");
            run(connection, "V2__purchase_payments.sql");
            try (var sql = connection.createStatement()) {
                try (var result = sql.executeQuery("SELECT quantity_received, pay_due_date FROM purchase_receipt_legacy_archive WHERE purchase_id='po'")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getDouble(1)).isEqualTo(12.5);
                }
                // Data created by the previous design: a receipt with a direct payment, a quantity-only
                // receipt, and a payment (without due date) allocated to that receipt.
                sql.execute("""
                        INSERT INTO purchase_receipt (id, purchase_id, quantity, receipt_no, pay_due_date, payment_date,
                            amount_inr, created_at, created_by, updated_at, updated_by)
                        VALUES ('r1', 'po', 4, 'BL-1', DATE '2026-02-10', DATE '2026-02-01', 100,
                                TIMESTAMP '2026-02-01 10:00:00', 'u', CURRENT_TIMESTAMP, 'u')
                        """);
                sql.execute("""
                        INSERT INTO purchase_receipt (id, purchase_id, quantity, receipt_no, created_at, created_by,
                            updated_at, updated_by)
                        VALUES ('r2', 'po', 3, 'BL-2', TIMESTAMP '2026-03-05 10:00:00', 'u', CURRENT_TIMESTAMP, 'u')
                        """);
                sql.execute("INSERT INTO purchase_payment VALUES ('p1', 'po', DATE '2026-04-01', NULL, 50,"
                        + " CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')");
                sql.execute("INSERT INTO purchase_payment_allocation VALUES ('a1', 'p1', 'r2', 50)");
            }
            run(connection, "V3__receipts_quantity_and_payments_split.sql");
            try (var sql = connection.createStatement()) {
                assertThat(strings(sql, "SELECT id || ':' || received_date FROM purchase_receipt ORDER BY id"))
                        .containsExactly("r1:2026-02-01", "r2:2026-03-05");
                assertThat(strings(sql, "SELECT id || ':' || amount_inr || ':' || payment_date || ':' || pay_due_date"
                        + " FROM purchase_payment ORDER BY id"))
                        .containsExactly("migrated-r1:100.00:2026-02-01:2026-02-10", "p1:50.00:2026-04-01:2026-04-01");
                assertThat(strings(sql, "SELECT CAST(pay_due_date AS varchar) FROM purchases")).containsExactly("2026-02-10");
                assertThatThrownBy(() -> sql.execute("SELECT amount_inr FROM purchase_receipt")).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute("SELECT * FROM purchase_payment_allocation")).isInstanceOf(SQLException.class);

                String receipt = """
                        INSERT INTO purchase_receipt (id, purchase_id, quantity, receipt_no, received_date, created_at,
                            created_by, updated_at, updated_by)
                        VALUES ('%s', '%s', %s, '%s', DATE '2026-05-01', CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')
                        """;
                sql.execute(receipt.formatted("r3", "po", "1", "BL-3"));
                assertThatThrownBy(() -> sql.execute(receipt.formatted("r4", "po", "1", "BL-3"))).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute(receipt.formatted("r5", "missing", "1", "BL-5"))).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute(receipt.formatted("r6", "po", "0", "BL-6"))).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute("INSERT INTO purchase_receipt (id, purchase_id, quantity, receipt_no,"
                        + " created_at, created_by, updated_at, updated_by)"
                        + " VALUES ('r7', 'po', 1, 'BL-7', CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')"))
                        .isInstanceOf(SQLException.class);
                String payment = "INSERT INTO purchase_payment VALUES ('%s', 'po', DATE '2026-05-01', %s, %s,"
                        + " CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')";
                assertThatThrownBy(() -> sql.execute(payment.formatted("p2", "NULL", "1"))).isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute(payment.formatted("p3", "DATE '2026-05-09'", "0"))).isInstanceOf(SQLException.class);
            }
        }
    }

    private void run(Connection connection, String script) {
        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + script));
    }

    private java.util.List<String> strings(java.sql.Statement sql, String query) throws SQLException {
        var values = new java.util.ArrayList<String>();
        try (var result = sql.executeQuery(query)) {
            while (result.next()) {
                values.add(result.getString(1));
            }
        }
        return values;
    }
}
