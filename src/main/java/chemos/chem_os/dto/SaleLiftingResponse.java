package chemos.chem_os.dto;

import chemos.chem_os.model.SaleLifting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SaleLiftingResponse(String id, String saleId, LocalDate liftingDate, BigDecimal quantity, String doNo,
        LocalDate payDueDate, BigDecimal amountDueInr, LocalDate paymentReceivedDate, BigDecimal amountReceivedInr,
        LocalDateTime createdAt, LocalDateTime updatedAt) {

    public static SaleLiftingResponse from(SaleLifting l) {
        return new SaleLiftingResponse(l.getId(), l.getSale().getId(), l.getLiftingDate(), l.getQuantity(), l.getDoNo(),
                l.getPayDueDate(), l.getAmountDueInr(), l.getPaymentReceivedDate(), l.getAmountReceivedInr(),
                l.getCreatedAt(), l.getUpdatedAt());
    }
}
