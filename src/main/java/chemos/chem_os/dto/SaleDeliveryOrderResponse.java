package chemos.chem_os.dto;

import chemos.chem_os.model.SaleDeliveryOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SaleDeliveryOrderResponse(String id, String saleId, String doNo, BigDecimal quantity, LocalDate doDate,
        LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static SaleDeliveryOrderResponse from(SaleDeliveryOrder d) {
        return new SaleDeliveryOrderResponse(d.getId(), d.getSale().getId(), d.getDoNo(), d.getQuantity(),
                d.getDoDate(), d.getCreatedAt(), d.getUpdatedAt());
    }
}
