package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.SalePaymentReceipt;
import chemos.chem_os.model.Sales;
import chemos.chem_os.repository.SalePaymentReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Step 3: payments received against the sale (amount received, date received), both optional.
@Service
@RequiredArgsConstructor
public class SalePaymentReceiptService {
    private final SalesService salesService;
    private final SaleFlowSupport flow;
    private final SalePaymentReceiptRepository repository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public SalePaymentReceiptsResponse list(String saleId) {
        Sales sale = salesService.getSaleById(saleId);
        flow.requireConfirmed(sale);
        return new SalePaymentReceiptsResponse(repository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId).stream()
                .map(SalePaymentReceiptResponse::from).toList(), flow.summarize(sale));
    }

    @Transactional
    public SalePaymentReceiptMutationResponse create(String saleId, SalePaymentReceiptRequest request) {
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SalePaymentReceipt receipt = new SalePaymentReceipt();
        receipt.setSale(sale);
        receipt.setCreatedBy(currentUserService.getUsername());
        apply(receipt, request);
        repository.saveAndFlush(receipt);
        SalePaymentReceiptResponse result = SalePaymentReceiptResponse.from(receipt);
        auditLogService.log("CREATE_PAYMENT_RECEIPT", "SALE", saleId, null, result);
        return new SalePaymentReceiptMutationResponse(result, flow.summarize(sale));
    }

    @Transactional
    public SalePaymentReceiptMutationResponse update(String id, SalePaymentReceiptRequest request) {
        String saleId = repository.findSaleIdById(id).orElseThrow(() -> notFound(id));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SalePaymentReceipt receipt = repository.findById(id).orElseThrow(() -> notFound(id));
        SalePaymentReceiptResponse before = SalePaymentReceiptResponse.from(receipt);
        apply(receipt, request);
        repository.saveAndFlush(receipt);
        SalePaymentReceiptResponse result = SalePaymentReceiptResponse.from(receipt);
        auditLogService.log("UPDATE_PAYMENT_RECEIPT", "SALE", saleId, before, result);
        return new SalePaymentReceiptMutationResponse(result, flow.summarize(sale));
    }

    @Transactional
    public SaleLiftingSummary delete(String id) {
        String saleId = repository.findSaleIdById(id).orElseThrow(() -> notFound(id));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SalePaymentReceipt receipt = repository.findById(id).orElseThrow(() -> notFound(id));
        SalePaymentReceiptResponse before = SalePaymentReceiptResponse.from(receipt);
        repository.delete(receipt);
        repository.flush();
        auditLogService.log("DELETE_PAYMENT_RECEIPT", "SALE", saleId, before, null);
        return flow.summarize(sale);
    }

    private void apply(SalePaymentReceipt receipt, SalePaymentReceiptRequest r) {
        receipt.setAmountReceivedInr(r.amountReceivedInr() == null ? null : r.amountReceivedInr().setScale(2));
        receipt.setReceivedDate(r.receivedDate());
        receipt.setUpdatedBy(currentUserService.getUsername());
    }

    private ResponseStatusException notFound(String id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale payment receipt not found with id: " + id);
    }
}
