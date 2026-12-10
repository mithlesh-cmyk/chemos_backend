package chemos.chem_os.dto;

import java.util.List;

public record PurchaseReceiptsResponse(List<PurchaseReceiptResponse> receipts,
        List<PurchasePaymentResponse> payments, PurchaseReceiptSummary summary) {}
