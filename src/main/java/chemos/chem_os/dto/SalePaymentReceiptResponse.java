package chemos.chem_os.dto;

import chemos.chem_os.model.SalePaymentReceipt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SalePaymentReceiptResponse(String id, String saleId, BigDecimal amountReceivedInr,
        LocalDate receivedDate, LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static SalePaymentReceiptResponse from(SalePaymentReceipt r) {
        return new SalePaymentReceiptResponse(r.getId(), r.getSale().getId(), r.getAmountReceivedInr(),
                r.getReceivedDate(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
