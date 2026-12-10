package chemos.chem_os.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// amountInr is a payment recorded directly on the receipt; allocatedAmountInr comes from payments
// split across B/Ls; paidAmountInr is the sum of both.
public record PurchaseReceiptResponse(String id, String purchaseId, BigDecimal quantity, String receiptNo,
        LocalDate payDueDate, LocalDate paymentDate, BigDecimal amountInr, BigDecimal allocatedAmountInr,
        BigDecimal paidAmountInr, LocalDateTime createdAt) {}
