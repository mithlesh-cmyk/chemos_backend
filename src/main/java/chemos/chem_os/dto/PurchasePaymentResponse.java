package chemos.chem_os.dto;

import chemos.chem_os.model.PurchasePayment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public record PurchasePaymentResponse(String id, String purchaseId, LocalDate paymentDate, LocalDate payDueDate,
        BigDecimal amountInr, List<Allocation> allocations, LocalDateTime createdAt) {

    public record Allocation(String receiptId, String receiptNo, BigDecimal amountInr) {}

    public static PurchasePaymentResponse from(PurchasePayment payment) {
        List<Allocation> allocations = payment.getAllocations().stream()
                .map(a -> new Allocation(a.getReceipt().getId(), a.getReceipt().getReceiptNo(), a.getAmountInr()))
                .sorted(Comparator.comparing(Allocation::receiptNo).thenComparing(Allocation::receiptId))
                .toList();
        return new PurchasePaymentResponse(payment.getId(), payment.getPurchase().getId(), payment.getPaymentDate(),
                payment.getPayDueDate(), payment.getAmountInr(), allocations, payment.getCreatedAt());
    }
}
