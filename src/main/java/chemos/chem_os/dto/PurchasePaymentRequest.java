package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PurchasePaymentRequest(
        @NotNull(message = "amountInr is required")
        @DecimalMin(value = "0", inclusive = false, message = "amountInr must be greater than zero")
        @Digits(integer = 16, fraction = 2, message = "amountInr must fit decimal(18,2)")
        BigDecimal amountInr,
        @NotNull(message = "paymentDate is required") LocalDate paymentDate,
        @NotNull(message = "payDueDate is required") LocalDate payDueDate
) {}
