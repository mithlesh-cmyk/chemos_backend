package chemos.chem_os.dto;

import java.util.List;

public record SalePaymentReceiptsResponse(List<SalePaymentReceiptResponse> paymentReceipts,
        SaleLiftingSummary summary) {}
