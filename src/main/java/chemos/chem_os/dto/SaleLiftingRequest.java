package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

import java.math.BigDecimal;
import java.time.LocalDate;

// Every field is optional. deliveryOrderId is the DO picked from the sale's delivery-orders dropdown.
public record SaleLiftingRequest(
        String deliveryOrderId,
        LocalDate liftingDate,
        @DecimalMin(value = "0", inclusive = false, message = "quantity: must be greater than 0")
        @Digits(integer = 15, fraction = 3, message = "quantity: must have at most 3 decimal places")
        BigDecimal quantity,
        LocalDate payDueDate,
        @DecimalMin(value = "0", message = "amountDueInr: must be greater than or equal to 0")
        @Digits(integer = 16, fraction = 2, message = "amountDueInr: must have at most 2 decimal places")
        BigDecimal amountDueInr
) {
    public SaleLiftingRequest {
        deliveryOrderId = (deliveryOrderId == null || deliveryOrderId.isBlank()) ? null : deliveryOrderId.trim();
    }
}
