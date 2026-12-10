package chemos.chem_os.services;

import chemos.chem_os.dto.PurchasePaymentRequest;
import chemos.chem_os.dto.PurchaseReceiptRequest;
import chemos.chem_os.model.*;
import chemos.chem_os.repository.*;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PurchaseReceiptPersistenceTest {
    private SessionFactory factory;

    @BeforeEach
    void setUp() throws Exception {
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
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V2__purchase_payments.sql"));
        }
        factory = new Configuration()
                .addAnnotatedClass(Purchase.class).addAnnotatedClass(PurchaseReceipt.class)
                .addAnnotatedClass(PurchasePayment.class).addAnnotatedClass(PurchasePaymentAllocation.class)
                .addAnnotatedClass(Status.class).addAnnotatedClass(Products.class).addAnnotatedClass(Ports.class)
                .addAnnotatedClass(Countries.class).addAnnotatedClass(PaymentTerms.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.hbm2ddl.auto", "none")
                .buildSessionFactory();
    }

    @AfterEach
    void tearDown() {
        factory.close();
    }

    @Test
    void realRepositoriesPersistAndRecalculateAcrossTransactions() {
        String[] receiptId = new String[1];
        factory.inTransaction(session -> {
            var response = receipts(session).create("po", request("BL-1", "10.125", "15.25"));
            receiptId[0] = response.receipt().id();
            assertThat(response.receipt().createdAt()).isNotNull();
            assertThat(response.summary().overReceived()).isTrue();
        });
        factory.inTransaction(session -> {
            assertThat(session.find(Purchase.class, "po").getQuantityReceived()).isEqualByComparingTo("10.125");
            var response = receipts(session).update(receiptId[0], request("BL-2", "4.250", "30.50"));
            assertThat(response.summary().remainingQuantity()).isEqualByComparingTo("5.750");
        });
        factory.inTransaction(session -> {
            assertThat(session.find(Purchase.class, "po").getQuantityReceived()).isEqualByComparingTo("4.250");
            receipts(session).delete(receiptId[0]);
        });
        factory.inTransaction(session -> {
            Purchase purchase = session.find(Purchase.class, "po");
            assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("0");
            assertThat(purchase.getPayDueDate()).isNull();
        });
    }

    @Test
    void paymentSplitAcrossReceiptsFlowsIntoListSummaryAndGuardsReceiptDeletion() {
        String[] ids = new String[3];
        String[] paymentId = new String[1];
        factory.inTransaction(session -> {
            ids[0] = receipts(session).create("po", quantityOnly("BL-A", "4")).receipt().id();
            ids[1] = receipts(session).create("po", quantityOnly("BL-B", "3")).receipt().id();
            ids[2] = receipts(session).create("po", quantityOnly("BL-C", "2")).receipt().id();
        });
        factory.inTransaction(session -> {
            var created = payments(session).create("po", payment("100.00", LocalDate.of(2026, 12, 25),
                    allocation(ids[0], "60.00"), allocation(ids[1], "40.00")));
            paymentId[0] = created.payment().id();
            assertThat(created.payment().allocations()).extracting(a -> a.receiptNo()).containsExactly("BL-A", "BL-B");
            assertThat(created.summary().totalAmountInr()).isEqualByComparingTo("100.00");
        });
        factory.inTransaction(session -> {
            var listed = receipts(session).list("po");
            assertThat(listed.payments()).hasSize(1);
            assertThat(listed.receipts()).extracting(r -> r.paidAmountInr().toPlainString())
                    .containsExactly("60.00", "40.00", "0");
            assertThat(listed.summary().totalAmountInr()).isEqualByComparingTo("100.00");
            assertThat(session.find(Purchase.class, "po").getPayDueDate()).isEqualTo(LocalDate.of(2026, 12, 25));
            assertThatThrownBy(() -> receipts(session).delete(ids[0])).isInstanceOfSatisfying(
                    ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        });
        factory.inTransaction(session -> {
            var updated = payments(session).update(paymentId[0], payment("70.00", null,
                    allocation(ids[1], "50.00"), allocation(ids[2], "20.00")));
            assertThat(updated.payment().allocations()).extracting(a -> a.receiptNo()).containsExactly("BL-B", "BL-C");
            assertThat(updated.summary().totalAmountInr()).isEqualByComparingTo("70.00");
        });
        factory.inTransaction(session -> {
            var listed = receipts(session).list("po");
            assertThat(listed.receipts()).extracting(r -> r.allocatedAmountInr().toPlainString())
                    .containsExactly("0", "50.00", "20.00");
            assertThat(session.find(Purchase.class, "po").getPayDueDate()).isNull();
            var summary = payments(session).delete(paymentId[0]);
            assertThat(summary.totalAmountInr()).isEqualByComparingTo("0");
        });
        factory.inTransaction(session -> assertThat(receipts(session).list("po").payments()).isEmpty());
    }

    @Test
    void paymentValidationRejectsBadAllocationsAndForeignReceipts() {
        String[] receiptId = new String[1];
        factory.inTransaction(session -> receiptId[0] = receipts(session)
                .create("po", quantityOnly("BL-A", "4")).receipt().id());
        factory.inTransaction(session -> {
            assertBadRequest(() -> payments(session).create("po", payment("10.00", null,
                    allocation(receiptId[0], "6.00"))), "must equal");
            assertBadRequest(() -> payments(session).create("po", payment("10.00", null,
                    allocation(receiptId[0], "5.00"), allocation(receiptId[0], "5.00"))), "more than once");
            assertBadRequest(() -> payments(session).create("po", payment("10.00", null,
                    allocation("missing", "10.00"))), "does not belong");
        });
    }

    private void assertBadRequest(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(ex.getReason()).contains(message);
        });
    }

    private PurchaseService purchaseService(Session session) {
        var purchases = new JpaRepositoryFactory(session).getRepository(PurchaseRepository.class);
        PurchaseService purchaseService = mock(PurchaseService.class);
        when(purchaseService.getLockedPurchaseById(anyString())).thenAnswer(i -> {
            String id = i.getArgument(0);
            purchases.lockById(id).orElseThrow();
            return purchases.findById(id).orElseThrow();
        });
        when(purchaseService.getPurchaseById(anyString()))
                .thenAnswer(i -> purchases.findById((String) i.getArgument(0)).orElseThrow());
        return purchaseService;
    }

    private CurrentUserService users() {
        CurrentUserService users = mock(CurrentUserService.class);
        when(users.getUsername()).thenReturn("user");
        return users;
    }

    private PurchaseReceiptService receipts(Session session) {
        var repositories = new JpaRepositoryFactory(session);
        return new PurchaseReceiptService(purchaseService(session),
                repositories.getRepository(PurchaseReceiptRepository.class),
                repositories.getRepository(PurchasePaymentRepository.class),
                repositories.getRepository(PurchasePaymentAllocationRepository.class),
                users(), mock(AuditLogService.class));
    }

    private PurchasePaymentService payments(Session session) {
        var repositories = new JpaRepositoryFactory(session);
        return new PurchasePaymentService(purchaseService(session), receipts(session),
                repositories.getRepository(PurchaseReceiptRepository.class),
                repositories.getRepository(PurchasePaymentRepository.class),
                users(), mock(AuditLogService.class));
    }

    private PurchaseReceiptRequest request(String number, String quantity, String amount) {
        return new PurchaseReceiptRequest(new BigDecimal(quantity), number, LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 15), new BigDecimal(amount));
    }

    private PurchaseReceiptRequest quantityOnly(String number, String quantity) {
        return new PurchaseReceiptRequest(new BigDecimal(quantity), number, null, null, null);
    }

    private PurchasePaymentRequest.Allocation allocation(String receiptId, String amount) {
        return new PurchasePaymentRequest.Allocation(receiptId, new BigDecimal(amount));
    }

    private PurchasePaymentRequest payment(String total, LocalDate dueDate, PurchasePaymentRequest.Allocation... allocations) {
        return new PurchasePaymentRequest(LocalDate.of(2026, 12, 15), dueDate, new BigDecimal(total), List.of(allocations));
    }
}
