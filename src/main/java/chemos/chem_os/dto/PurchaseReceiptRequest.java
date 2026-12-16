package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PurchaseReceiptRequest(
        @NotNull(message = "quantity is required")
        @DecimalMin(value = "0", inclusive = false, message = "quantity must be greater than zero")
        @Digits(integer = 15, fraction = 3, message = "quantity must fit decimal(18,3)")
        BigDecimal quantity,
        @jakarta.validation.constraints.NotBlank(message = "receiptNo is required")
        @jakarta.validation.constraints.Size(max = 100, message = "receiptNo must be at most 100 characters")
        String receiptNo,
        @NotNull(message = "receivedDate is required") LocalDate receivedDate
) {}
