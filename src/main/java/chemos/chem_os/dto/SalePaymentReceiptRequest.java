package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

import java.math.BigDecimal;
import java.time.LocalDate;

// Both fields are optional.
public record SalePaymentReceiptRequest(
        @DecimalMin(value = "0", inclusive = false, message = "amountReceivedInr: must be greater than 0")
        @Digits(integer = 16, fraction = 2, message = "amountReceivedInr: must have at most 2 decimal places")
        BigDecimal amountReceivedInr,
        LocalDate receivedDate
) {}
