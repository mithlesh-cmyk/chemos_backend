package chemos.chem_os.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PurchaseReceiptResponse(String id, String purchaseId, BigDecimal quantity, String receiptNo,
        LocalDate payDueDate, LocalDate paymentDate, BigDecimal amountInr, LocalDateTime createdAt) {}
