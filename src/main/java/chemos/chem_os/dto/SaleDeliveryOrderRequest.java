package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

// Field names in the messages are the JSON field names; GlobalExceptionHandler-style joining with ", ".
public record SaleDeliveryOrderRequest(
        @NotBlank(message = "doNo: must not be blank") @Size(max = 100, message = "doNo: must be at most 100 characters")
        String doNo,
        @NotNull(message = "quantity: must not be null")
        @DecimalMin(value = "0", inclusive = false, message = "quantity: must be greater than 0")
        @Digits(integer = 15, fraction = 3, message = "quantity: must have at most 3 decimal places")
        BigDecimal quantity,
        @NotNull(message = "doDate: must not be null") LocalDate doDate
) {
    public SaleDeliveryOrderRequest {
        doNo = doNo == null ? null : doNo.trim();
    }
}
