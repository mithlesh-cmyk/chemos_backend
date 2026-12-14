package chemos.chem_os.dto;

import java.math.BigDecimal;

// Computed by the backend for the whole sale flow (delivery orders, liftings, payment receipts).
public record SaleLiftingSummary(BigDecimal orderedQuantity, BigDecimal totalDeliveryOrderQuantity,
        BigDecimal totalLiftedQuantity, BigDecimal remainingQuantity, boolean overLifted,
        BigDecimal totalAmountDueInr, BigDecimal totalAmountReceivedInr, BigDecimal outstandingAmountInr) {}
