package chemos.chem_os.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

// Field names in the messages are the JSON field names; GlobalExceptionHandler joins them with ", ".
public record SaleLiftingRequest(
        @NotNull(message = "liftingDate: must not be null") LocalDate liftingDate,
        @NotNull(message = "quantity: must not be null")
        @DecimalMin(value = "0", inclusive = false, message = "quantity: must be greater than 0")
        @Digits(integer = 15, fraction = 3, message = "quantity: must have at most 3 decimal places")
        BigDecimal quantity,
        @Size(max = 100, message = "doNo: must be at most 100 characters") String doNo,
        LocalDate payDueDate,
        @DecimalMin(value = "0", message = "amountDueInr: must be greater than or equal to 0")
        @Digits(integer = 16, fraction = 2, message = "amountDueInr: must have at most 2 decimal places")
        BigDecimal amountDueInr,
        LocalDate paymentReceivedDate,
        @DecimalMin(value = "0", inclusive = false, message = "amountReceivedInr: must be greater than 0")
        @Digits(integer = 16, fraction = 2, message = "amountReceivedInr: must have at most 2 decimal places")
        BigDecimal amountReceivedInr
) {
    // doNo is trimmed first; blank is stored as null.
    public SaleLiftingRequest {
        doNo = (doNo == null || doNo.isBlank()) ? null : doNo.trim();
    }

    @JsonIgnore
    @AssertTrue(message = "paymentReceivedDate: must be sent together with amountReceivedInr, "
            + "amountReceivedInr: must be sent together with paymentReceivedDate")
    public boolean isPaymentReceivedPairValid() {
        return (paymentReceivedDate == null) == (amountReceivedInr == null);
    }
}
