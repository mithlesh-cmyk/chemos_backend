package chemos.chem_os.services;

import chemos.chem_os.dto.PurchaseReceiptRequest;
import chemos.chem_os.model.*;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import chemos.chem_os.repository.PurchaseRepository;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PurchaseReceiptPersistenceTest {
    @Test
    void realRepositoriesPersistAndRecalculateAcrossTransactions() throws Exception {
        String url = "jdbc:h2:mem:receipt_jpa_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        try (var connection = DriverManager.getConnection(url); var sql = connection.createStatement()) {
            sql.execute("CREATE TABLE statuses (id varchar(255) PRIMARY KEY, name varchar(255))");
            sql.execute("CREATE TABLE products (id varchar(255) PRIMARY KEY, name varchar(255), hs_code varchar(255), cas_no varchar(255))");
            sql.execute("CREATE TABLE ports (id varchar(255) PRIMARY KEY, display_name varchar(255), search_key varchar(255), locode varchar(255), is_indian boolean, created_at timestamp, updated_at timestamp)");
            sql.execute("CREATE TABLE countries (id varchar(255) PRIMARY KEY, display_name varchar(255), search_key varchar(255), created_at date, updated_at date)");
            sql.execute("CREATE TABLE payment_term_master (id integer PRIMARY KEY, payment_term text, payment_code text, credit_days integer, description text, is_active boolean, created_at timestamp, updated_at timestamp)");
            sql.execute("""
                    CREATE TABLE purchases (
                        id varchar(255) PRIMARY KEY, purchase_type varchar(255), company_to varchar(255),
                        company_from varchar(255), product varchar(255), ship_id bigint, ship_name varchar(255),
                        shipment varchar(255), file_no varchar(255), quantity double precision, price_fc numeric,
                        currency varchar(255), offer_usd numeric, exchange_rate numeric, price_inr numeric,
                        delivery_term varchar(255), payment_days integer, port varchar(255), market_price numeric,
                        market_status varchar(255), replacement_cost numeric, make varchar(255), packaging varchar(255),
                        origin varchar(255), expense numeric, custom_duty numeric, sws numeric, additional_charge numeric,
                        other_expense numeric, discharge_ports varchar(255), price_type varchar(255), payment_term integer,
                        etd date, eta date, status varchar(255), created_at timestamp, updated_at timestamp,
                        created_by varchar(255), updated_by varchar(255), confirmed_at timestamp,
                        quantity_received double precision, pay_due_date date, sumairo_link_field varchar(255))
                    """);
            sql.execute("INSERT INTO statuses VALUES ('CONFIRMED', 'Confirmed')");
            sql.execute("INSERT INTO purchases (id, status, quantity, created_by) VALUES ('po', 'CONFIRMED', 10, 'user')");
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1__purchase_receipts.sql"));
        }

        try (var factory = new Configuration()
                .addAnnotatedClass(Purchase.class).addAnnotatedClass(PurchaseReceipt.class)
                .addAnnotatedClass(Status.class).addAnnotatedClass(Products.class).addAnnotatedClass(Ports.class)
                .addAnnotatedClass(Countries.class).addAnnotatedClass(PaymentTerms.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.hbm2ddl.auto", "none")
                .buildSessionFactory()) {
            String[] receiptId = new String[1];
            factory.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var purchases = repositories.getRepository(PurchaseRepository.class);
                var receipts = repositories.getRepository(PurchaseReceiptRepository.class);
                PurchaseService purchaseService = mock(PurchaseService.class);
                when(purchaseService.getLockedPurchaseById(anyString()))
                        .thenAnswer(i -> {
                            String id = i.getArgument(0);
                            purchases.lockById(id).orElseThrow();
                            return purchases.findById(id).orElseThrow();
                        });
                CurrentUserService users = mock(CurrentUserService.class);
                when(users.getUsername()).thenReturn("user");
                var service = new PurchaseReceiptService(purchaseService, receipts, users, mock(AuditLogService.class));
                var response = service.create("po", request("BL-1", "10.125", "15.25"));
                receiptId[0] = response.receipt().id();
                assertThat(response.receipt().createdAt()).isNotNull();
                assertThat(response.summary().overReceived()).isTrue();
            });
            factory.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var purchases = repositories.getRepository(PurchaseRepository.class);
                var receipts = repositories.getRepository(PurchaseReceiptRepository.class);
                PurchaseService purchaseService = mock(PurchaseService.class);
                when(purchaseService.getLockedPurchaseById(anyString()))
                        .thenAnswer(i -> {
                            String id = i.getArgument(0);
                            purchases.lockById(id).orElseThrow();
                            return purchases.findById(id).orElseThrow();
                        });
                CurrentUserService users = mock(CurrentUserService.class);
                when(users.getUsername()).thenReturn("user");
                var service = new PurchaseReceiptService(purchaseService, receipts, users, mock(AuditLogService.class));
                assertThat(purchases.findById("po").orElseThrow().getQuantityReceived()).isEqualByComparingTo("10.125");
                var response = service.update(receiptId[0], request("BL-2", "4.250", "30.50"));
                assertThat(response.summary().remainingQuantity()).isEqualByComparingTo("5.750");
            });
            factory.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var purchases = repositories.getRepository(PurchaseRepository.class);
                var receipts = repositories.getRepository(PurchaseReceiptRepository.class);
                PurchaseService purchaseService = mock(PurchaseService.class);
                when(purchaseService.getLockedPurchaseById(anyString()))
                        .thenAnswer(i -> {
                            String id = i.getArgument(0);
                            purchases.lockById(id).orElseThrow();
                            return purchases.findById(id).orElseThrow();
                        });
                CurrentUserService users = mock(CurrentUserService.class);
                when(users.getUsername()).thenReturn("user");
                var service = new PurchaseReceiptService(purchaseService, receipts, users, mock(AuditLogService.class));
                assertThat(purchases.findById("po").orElseThrow().getQuantityReceived()).isEqualByComparingTo("4.250");
                service.delete(receiptId[0]);
            });
            factory.inTransaction(session -> {
                Purchase purchase = session.find(Purchase.class, "po");
                assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("0");
                assertThat(purchase.getPayDueDate()).isNull();
            });
        }
    }

    private PurchaseReceiptRequest request(String number, String quantity, String amount) {
        return new PurchaseReceiptRequest(new BigDecimal(quantity), number, LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 15), new BigDecimal(amount));
    }
}
