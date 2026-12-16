package chemos.chem_os.dto;

import java.math.BigDecimal;

public record PurchaseReceiptSummary(BigDecimal orderedQuantity, BigDecimal totalReceivedQuantity,
        BigDecimal remainingQuantity, BigDecimal totalAmountInr, boolean overReceived) {}
