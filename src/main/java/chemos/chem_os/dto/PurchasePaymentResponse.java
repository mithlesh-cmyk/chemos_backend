package chemos.chem_os.dto;

import chemos.chem_os.model.PurchasePayment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PurchasePaymentResponse(String id, String purchaseId, BigDecimal amountInr, LocalDate paymentDate,
        LocalDate payDueDate, LocalDateTime createdAt) {

    public static PurchasePaymentResponse from(PurchasePayment payment) {
        return new PurchasePaymentResponse(payment.getId(), payment.getPurchase().getId(), payment.getAmountInr(),
                payment.getPaymentDate(), payment.getPayDueDate(), payment.getCreatedAt());
    }
}
