package chemos.chem_os.dto;

import java.math.BigDecimal;

public record SaleLiftingSummary(BigDecimal orderedQuantity, BigDecimal totalLiftedQuantity,
        BigDecimal remainingQuantity, boolean overLifted, BigDecimal totalAmountDueInr,
        BigDecimal totalAmountReceivedInr, BigDecimal outstandingAmountInr) {}
