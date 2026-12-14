package chemos.chem_os.dto;

import chemos.chem_os.model.SaleLifting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SaleLiftingResponse(String id, String saleId, String deliveryOrderId, String doNo, LocalDate liftingDate,
        BigDecimal quantity, LocalDate payDueDate, BigDecimal amountDueInr, LocalDateTime createdAt,
        LocalDateTime updatedAt) {
    public static SaleLiftingResponse from(SaleLifting l) {
        return new SaleLiftingResponse(l.getId(), l.getSale().getId(),
                l.getDeliveryOrder() == null ? null : l.getDeliveryOrder().getId(),
                l.getDeliveryOrder() == null ? null : l.getDeliveryOrder().getDoNo(),
                l.getLiftingDate(), l.getQuantity(), l.getPayDueDate(), l.getAmountDueInr(), l.getCreatedAt(),
                l.getUpdatedAt());
    }
}
