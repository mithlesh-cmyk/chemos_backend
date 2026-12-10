package chemos.chem_os.services;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class PurchaseReceiptMigrationTest {
    @Test
    void migrationArchivesLegacyValuesAndEnforcesReceiptConstraints() throws Exception {
        try (var connection = DriverManager.getConnection(
                "jdbc:h2:mem:receipt_" + UUID.randomUUID() + ";MODE=PostgreSQL")) {
            try (var sql = connection.createStatement()) {
                sql.execute("CREATE TABLE purchases (id varchar(255) PRIMARY KEY, quantity_received double precision, pay_due_date date)");
                sql.execute("INSERT INTO purchases VALUES ('po', 12.5, DATE '2026-01-01')");
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1__purchase_receipts.sql"));
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V2__purchase_payments.sql"));
            try (var sql = connection.createStatement()) {
                try (var result = sql.executeQuery("SELECT quantity_received, pay_due_date FROM purchase_receipt_legacy_archive WHERE purchase_id='po'")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getDouble(1)).isEqualTo(12.5);
                    assertThat(result.getDate(2).toLocalDate().toString()).isEqualTo("2026-01-01");
                }
                try (var result = sql.executeQuery("SELECT quantity_received, pay_due_date FROM purchases WHERE id='po'")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getBigDecimal(1)).isEqualByComparingTo("0");
                    assertThat(result.getDate(2)).isNull();
                }
                String insert = """
                        INSERT INTO purchase_receipt
                        (id, purchase_id, quantity, receipt_no, pay_due_date, payment_date, amount_inr,
                         created_at, created_by, updated_at, updated_by)
                        VALUES ('%s', '%s', %s, 'BL-1', DATE '2026-01-01', DATE '2026-01-01',
                                1, CURRENT_TIMESTAMP, 'user', CURRENT_TIMESTAMP, 'user')
                        """;
                sql.execute(insert.formatted("r1", "po", "1"));
                assertThatThrownBy(() -> sql.execute(insert.formatted("r2", "po", "1")))
                        .isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute(insert.formatted("r3", "missing", "1")))
                        .isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute(insert.formatted("r4", "po", "0")))
                        .isInstanceOf(SQLException.class);
                sql.execute("INSERT INTO purchase_receipt (id, purchase_id, quantity, receipt_no, created_at, created_by,"
                        + " updated_at, updated_by) VALUES ('r5', 'po', 1, 'BL-5', CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')");
                assertThatThrownBy(() -> sql.execute("UPDATE purchase_receipt SET amount_inr = 5 WHERE id = 'r5'"))
                        .isInstanceOf(SQLException.class);
                sql.execute("INSERT INTO purchase_payment VALUES ('p1', 'po', DATE '2026-01-01', NULL, 10,"
                        + " CURRENT_TIMESTAMP, 'u', CURRENT_TIMESTAMP, 'u')");
                sql.execute("INSERT INTO purchase_payment_allocation VALUES ('a1', 'p1', 'r1', 10)");
                assertThatThrownBy(() -> sql.execute("INSERT INTO purchase_payment_allocation VALUES ('a2', 'p1', 'r1', 1)"))
                        .isInstanceOf(SQLException.class);
                assertThatThrownBy(() -> sql.execute("INSERT INTO purchase_payment_allocation VALUES ('a3', 'p1', 'r5', 0)"))
                        .isInstanceOf(SQLException.class);
            }
        }
    }
}
