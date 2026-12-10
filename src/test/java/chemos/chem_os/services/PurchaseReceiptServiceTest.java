package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.model.Status;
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
    private final CurrentUserService users = mock(CurrentUserService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final PurchaseReceiptService service = new PurchaseReceiptService(purchases, receipts,
            mock(chemos.chem_os.repository.PurchasePaymentRepository.class),
            mock(chemos.chem_os.repository.PurchasePaymentAllocationRepository.class), users, audit);
    private Purchase purchase;
    private PurchaseReceiptRequest request;

    @BeforeEach
    void setUp() {
        purchase = Purchase.builder().id("po").quantity(100.0)
                .status(Status.builder().id("CONFIRMED").build()).build();
        request = new PurchaseReceiptRequest(new BigDecimal("25.125"), " BL-1 ",
                LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 15), new BigDecimal("50.25"));
    }

    @Test
    void validationReportsEveryInvalidFieldAndRejectsExcessPrecision() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var invalid = new PurchaseReceiptRequest(BigDecimal.ZERO, " ", null, null, new BigDecimal("-1"));
            assertThat(validator.validate(invalid)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("quantity", "receiptNo", "amountInr");
            var precision = new PurchaseReceiptRequest(new BigDecimal("0.0001"), "A",
                    LocalDate.now(), LocalDate.now(), new BigDecimal("1.001"));
            assertThat(validator.validate(precision)).extracting(v -> v.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("quantity", "amountInr");
        }
    }

    @Test
    void listCalculatesOverReceiptWithExactDecimalTotals() {
        when(purchases.getPurchaseById("po")).thenReturn(purchase);
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po"))
                .thenReturn(List.of(receipt("a", "60.125", "15.50"), receipt("b", "40.250", "20.10")));

        var result = service.list("po");
        assertThat(result.receipts()).extracting(PurchaseReceiptResponse::id).containsExactly("a", "b");
        assertThat(result.summary().totalReceivedQuantity()).isEqualByComparingTo("100.375");
        assertThat(result.summary().remainingQuantity()).isEqualByComparingTo("-0.375");
        assertThat(result.summary().totalAmountInr()).isEqualByComparingTo("35.60");
        assertThat(result.summary().overReceived()).isTrue();
    }

    @Test
    void createUpdatesPurchaseFromAllLotsAndUsesEarliestDueDate() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(users.getUsername()).thenReturn("operator");
        PurchaseReceipt earlier = receipt("old", "5.000", "10.00");
        earlier.setPayDueDate(LocalDate.of(2026, 1, 1));
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenAnswer(invocation -> {
            PurchaseReceipt created = mockingDetails(receipts).getInvocations().stream()
                    .filter(i -> i.getMethod().getName().equals("saveAndFlush"))
                    .map(i -> (PurchaseReceipt) i.getArgument(0)).findFirst().orElseThrow();
            return List.of(earlier, created);
        });
        var result = service.create("po", request);
        assertThat(result.receipt().receiptNo()).isEqualTo("BL-1");
        assertThat(result.summary().totalReceivedQuantity()).isEqualByComparingTo("30.125");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("30.125");
        assertThat(purchase.getPayDueDate()).isEqualTo(LocalDate.of(2026, 1, 1));
    }

    @Test
    void quantityOnlyReceiptIsAllowedButPaymentDateAndAmountMustComeTogether() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(users.getUsername()).thenReturn("operator");
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of());
        var quantityOnly = new PurchaseReceiptRequest(new BigDecimal("5"), "BL-9", null, null, null);
        assertThat(service.create("po", quantityOnly).receipt().paidAmountInr()).isEqualByComparingTo("0");

        var halfPayment = new PurchaseReceiptRequest(new BigDecimal("5"), "BL-10", null, null, BigDecimal.TEN);
        assertThatThrownBy(() -> service.create("po", halfPayment)).isInstanceOfSatisfying(
                ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void receiptWithPaymentAllocationsCannotBeDeleted() {
        var allocations = mock(chemos.chem_os.repository.PurchasePaymentAllocationRepository.class);
        var guarded = new PurchaseReceiptService(purchases, receipts,
                mock(chemos.chem_os.repository.PurchasePaymentRepository.class), allocations, users, audit);
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(receipts.findById("r")).thenReturn(Optional.of(receipt("r", "5", "10")));
        when(allocations.existsByReceiptId("r")).thenReturn(true);
        assertThatThrownBy(() -> guarded.delete("r")).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(ex.getReason()).contains("payment allocations");
        });
        verify(receipts, never()).delete(any());
    }

    @Test
    void duplicateIsConflictForCreateAndUpdate() {
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(receipts.existsByPurchaseIdAndReceiptNo("po", "BL-1")).thenReturn(true);
        assertConflict(() -> service.create("po", request), "Receipt number already exists");
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(receipts.findById("r")).thenReturn(Optional.of(receipt("r", "5", "10")));
        when(receipts.existsByPurchaseIdAndReceiptNoAndIdNot("po", "BL-1", "r")).thenReturn(true);
        assertConflict(() -> service.update("r", request), "Receipt number already exists");
    }

    @Test
    void deleteRecalculatesAndClearsDueDateForLastReceipt() {
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        when(receipts.findById("r")).thenReturn(Optional.of(receipt("r", "5", "10")));
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of());
        purchase.setPayDueDate(LocalDate.now());
        PurchaseReceiptSummary result = service.delete("r");
        assertThat(result.totalReceivedQuantity()).isEqualByComparingTo("0");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("0");
        assertThat(purchase.getPayDueDate()).isNull();
    }

    @Test
    void updateRecalculatesQuantityAndAmount() {
        when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        PurchaseReceipt existing = receipt("r", "5", "10");
        when(receipts.findById("r")).thenReturn(Optional.of(existing));
        when(receipts.findByPurchaseIdOrderByCreatedAtAscIdAsc("po")).thenReturn(List.of(existing));

        var result = service.update("r", request);
        assertThat(result.summary().totalReceivedQuantity()).isEqualByComparingTo("25.125");
        assertThat(result.summary().totalAmountInr()).isEqualByComparingTo("50.25");
        assertThat(purchase.getQuantityReceived()).isEqualByComparingTo("25.125");
        assertThat(purchase.getPayDueDate()).isEqualTo(request.payDueDate());
    }

    @Test
    void nonConfirmedPurchasesAreRejectedAndMissingReceiptsAreNotFound() {
        when(purchases.getPurchaseById("po")).thenReturn(purchase);
        when(purchases.getLockedPurchaseById("po")).thenReturn(purchase);
        for (String status : List.of("UNCONFIRMED", "CANCELLED")) {
            purchase.setStatus(Status.builder().id(status).build());
            assertConflict(() -> service.list("po"), "must be confirmed");
            assertConflict(() -> service.create("po", request), "must be confirmed");
            when(receipts.findPurchaseIdById("r")).thenReturn(Optional.of("po"));
            assertConflict(() -> service.update("r", request), "must be confirmed");
            assertConflict(() -> service.delete("r"), "must be confirmed");
        }
        when(receipts.findPurchaseIdById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete("missing")).isInstanceOfSatisfying(
                ResponseStatusException.class, ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private PurchaseReceipt receipt(String id, String quantity, String amount) {
        PurchaseReceipt receipt = new PurchaseReceipt();
        receipt.setId(id);
        receipt.setPurchase(purchase);
        receipt.setQuantity(new BigDecimal(quantity));
        receipt.setAmountInr(new BigDecimal(amount));
        receipt.setReceiptNo(id);
        receipt.setPayDueDate(LocalDate.of(2026, 12, 20));
        return receipt;
    }

    private void assertConflict(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(ex.getReason()).contains(message);
        });
    }
}
