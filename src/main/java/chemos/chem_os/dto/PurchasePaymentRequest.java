package chemos.chem_os.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record PurchasePaymentRequest(
        @NotNull(message = "paymentDate is required") LocalDate paymentDate,
        LocalDate payDueDate,
        @NotNull(message = "amountInr is required")
        @DecimalMin(value = "0", inclusive = false, message = "amountInr must be greater than zero")
        @Digits(integer = 16, fraction = 2, message = "amountInr must fit decimal(18,2)")
        BigDecimal amountInr,
        @NotEmpty(message = "allocations are required")
        List<@NotNull(message = "allocation must not be null") @Valid Allocation> allocations
) {
    public record Allocation(
            @NotBlank(message = "allocation receiptId is required") String receiptId,
            @NotNull(message = "allocation amountInr is required")
            @DecimalMin(value = "0", inclusive = false, message = "allocation amountInr must be greater than zero")
            @Digits(integer = 16, fraction = 2, message = "allocation amountInr must fit decimal(18,2)")
            BigDecimal amountInr
    ) {}
}
