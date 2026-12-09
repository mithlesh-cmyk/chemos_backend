package chemos.chem_os.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PurchaseReceiptRequest(
        @NotNull(message = "quantity is required")
        @DecimalMin(value = "0", inclusive = false, message = "quantity must be greater than zero")
        @Digits(integer = 15, fraction = 3, message = "quantity must fit decimal(18,3)")
        BigDecimal quantity,
        @NotBlank(message = "receiptNo is required")
        @Size(max = 100, message = "receiptNo must be at most 100 characters")
        String receiptNo,
        @NotNull(message = "payDueDate is required") LocalDate payDueDate,
        @NotNull(message = "paymentDate is required") LocalDate paymentDate,
        @NotNull(message = "amountInr is required")
        @DecimalMin(value = "0", inclusive = false, message = "amountInr must be greater than zero")
        @Digits(integer = 16, fraction = 2, message = "amountInr must fit decimal(18,2)")
        BigDecimal amountInr
) {}
