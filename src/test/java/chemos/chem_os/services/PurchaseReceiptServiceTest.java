package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchasePayment;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.model.Status;
import chemos.chem_os.repository.PurchasePaymentRepository;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PurchaseReceiptServiceTest {
    private final PurchaseService purchases = mock(PurchaseService.class);
    private final PurchaseReceiptRepository receipts = mock(PurchaseReceiptRepository.class);
    private final PurchasePaymentRepository payments = mock(PurchasePaymentRepository.class);
    private final CurrentUserService users = mock(CurrentUserService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final PurchaseReceiptService service = new PurchaseReceiptService(purchases, receipts, payments, users, audit);
    private final PurchasePaymentService paymentService = new PurchasePaymentService(purchases, service, payments, users, audit);
    private Purchase purchase;
    private PurchaseReceiptRequest request;

    @BeforeEach
    void setUp() {
        purchase = Purchase.builder().id("po").quantity(100.0)
                .status(Status.builder().id("CONFIRMED").build()).build();
        request = new PurchaseReceiptRequest(new BigDecimal("25.125"), " BL-1 ", LocalDate.of(2026, 12, 15));
        when(users.getUsername()).thenReturn("operator");
    }

    @Test
    void validationReportsEveryInvalidFieldAndRejectsExcessPrecision() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var invalid = new PurchaseReceiptRequest(BigDecimal.ZERO, " ", null);
            assertThat(validator.validate(invalid)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("quantity", "receiptNo", "receivedDate");
            var precision = new PurchaseReceiptRequest(new BigDecimal("0.0001"), "A", LocalDate.now());
            assertThat(validator.validate(precision)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("quantity");
            var invalidPayment = new PurchasePaymentRequest(new BigDecimal("-1"), null, null);
            assertThat(validator.validate(invalidPayment)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("amountInr", "paymentDate", "payDueDate");
            var paymentPrecision = new PurchasePaymentRequest(new BigDecimal("1.001"), LocalDate.now(), LocalDate.now());
            assertThat(validator.validate(paymentPrecision)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactly("amountInr");
        }
    }

    @Test
    void listCombinesReceiptsPaymentsAndExactSummaryIncludingOverReceipt() {
        when(purchases.getPurchaseById("po")).thenReturn(purchase);
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po"))
                .thenReturn(List.of(receipt("a", "60.125"), receipt("b", "40.250")));
        when(payments.findByPurchaseIdOrderByCreatedAtAscIdAsc("po"))
                .thenReturn(List.of(payment("p1", "15.50", "2026-12-20"), payment("p2", "20.10", "2026-12-10")));

        var result = service.list("po");
        assertThat(result.receipts()).extracting(PurchaseReceiptResponse::id).containsExactly("a", "b");
        assertThat(result.payments()).extracting(PurchasePaymentResponse::id).containsExactly("p1", "p2");
        assertThat(result.summary().totalReceivedQuantity()).isEqualByComparingTo("100.375");
        assertThat(result.summary().remainingQuantity()).isEqualByComparingTo("-0.375");
        assertThat(result.summary().totalAmountInr()).isEqualByComparingTo("35.60");
        assertThat(result.summary().overReceived()).isTrue();
    }

    @Test
    void createReceiptDerivesQuantityReceivedFromAllReceipts() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchaseReceipt earlier = receipt("old", "5.000");
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenAnswer(invocation -> {
            PurchaseReceipt created = mockingDetails(receipts).getInvocations().stream()
                    .filter(i -> i.getMethod().getName().equals("saveAndFlush"))
                    .map(i -> (PurchaseReceipt) i.getArgument(0)).findFirst().orElseThrow();
            return List.of(earlier, created);
        });
        var result = service.create("po", request);
        assertThat(result.receipt().receiptNo()).isEqualTo("BL-1");
        assertThat(result.receipt().receivedDate()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(result.summary().totalReceivedQuantity()).isEqualByComparingTo("30.125");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("30.125");
    }

    @Test
    void paymentsDriveTheEarliestDueDateAndTotalPaid() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchasePayment existing = payment("old", "10.00", "2026-01-01");
        when(payments.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenAnswer(invocation -> {
            PurchasePayment created = mockingDetails(payments).getInvocations().stream()
                    .filter(i -> i.getMethod().getName().equals("saveAndFlush"))
                    .map(i -> (PurchasePayment) i.getArgument(0)).findFirst().orElseThrow();
            return List.of(existing, created);
        });
        var result = paymentService.create("po", new PurchasePaymentRequest(
                new BigDecimal("50.25"), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 20)));
        assertThat(result.payment().payDueDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(result.summary().totalAmountInr()).isEqualByComparingTo("60.25");
        assertThat(purchase.getPayDueDate()).isEqualTo(LocalDate.of(2026, 1, 1));
    }

    @Test
    void updatePaymentChangesAmountAndDatesAndDeleteClearsDueDate() {
        when(payments.findPurchaseIdById("p")).thenReturn(Optional.of("po"));
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchasePayment existing = payment("p", "10.00", "2026-01-01");
        when(payments.findById("p")).thenReturn(Optional.of(existing));
        when(payments.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of(existing));

        var updated = paymentService.update("p", new PurchasePaymentRequest(
                new BigDecimal("75.00"), LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 10)));
        assertThat(updated.summary().totalAmountInr()).isEqualByComparingTo("75.00");
        assertThat(purchase.getPayDueDate()).isEqualTo(LocalDate.of(2026, 3, 10));

        when(payments.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of());
        var summary = paymentService.delete("p");
        assertThat(summary.totalAmountInr()).isEqualByComparingTo("0");
        assertThat(purchase.getPayDueDate()).isNull();
    }

    @Test
    void duplicateIsConflictForCreateAndUpdate() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(receipts.existsByPurchaseIdAndReceiptNo("po", "BL-1")).thenReturn(true);
        assertConflict(() -> service.create("po", request), "Receipt number already exists");
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(receipts.findById("r")).thenReturn(Optional.of(receipt("r", "5")));
        when(receipts.existsByPurchaseIdAndReceiptNoAndIdNot("po", "BL-1", "r")).thenReturn(true);
        assertConflict(() -> service.update("r", request), "Receipt number already exists");
    }

    @Test
    void updateAndDeleteReceiptRecalculateAndClearQuantity() {
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchaseReceipt existing = receipt("r", "5");
        when(receipts.findById("r")).thenReturn(Optional.of(existing));
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of(existing));

        var updated = service.update("r", request);
        assertThat(updated.summary().totalReceivedQuantity()).isEqualByComparingTo("25.125");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("25.125");

        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of());
        PurchaseReceiptSummary result = service.delete("r");
        assertThat(result.totalReceivedQuantity()).isEqualByComparingTo("0");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("0");
    }

    @Test
    void nonConfirmedPurchasesAreRejectedAndMissingRecordsAreNotFound() {
        when(purchases.getPurchaseById("po")).thenReturn(purchase);
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchasePaymentRequest paymentRequest = new PurchasePaymentRequest(
                BigDecimal.ONE, LocalDate.now(), LocalDate.now());
        for (String status : List.of("UNCONFIRMED", "CANCELLED")) {
            purchase.setStatus(Status.builder().id(status).build());
            assertConflict(() -> service.list("po"), "must be confirmed");
            assertConflict(() -> service.create("po", request), "must be confirmed");
            assertConflict(() -> paymentService.create("po", paymentRequest), "must be confirmed");
            when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
            when(payments.findPurchaseIdById("p")).thenReturn(Optional.of("po"));
            assertConflict(() -> service.update("r", request), "must be confirmed");
            assertConflict(() -> service.delete("r"), "must be confirmed");
            assertConflict(() -> paymentService.update("p", paymentRequest), "must be confirmed");
            assertConflict(() -> paymentService.delete("p"), "must be confirmed");
        }
        when(receipts.findPurchaseIdById("missing")).thenReturn(Optional.empty());
        when(payments.findPurchaseIdById("missing")).thenReturn(Optional.empty());
        assertNotFound(() -> service.delete("missing"));
        assertNotFound(() -> paymentService.delete("missing"));
    }

    private PurchaseReceipt receipt(String id, String quantity) {
        PurchaseReceipt receipt = new PurchaseReceipt();
        receipt.setId(id);
        receipt.setPurchase(purchase);
        receipt.setQuantity(new BigDecimal(quantity));
        receipt.setReceiptNo(id);
        receipt.setReceivedDate(LocalDate.of(2026, 12, 1));
        return receipt;
    }

    private PurchasePayment payment(String id, String amount, String dueDate) {
        PurchasePayment payment = new PurchasePayment();
        payment.setId(id);
        payment.setPurchase(purchase);
        payment.setAmountInr(new BigDecimal(amount));
        payment.setPaymentDate(LocalDate.of(2025, 12, 1));
        payment.setPayDueDate(LocalDate.parse(dueDate));
        return payment;
    }

    private void assertConflict(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(ex.getReason()).contains(message);
        });
    }

    private void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
