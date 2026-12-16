package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchasePayment;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.repository.PurchasePaymentRepository;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Part 1 (quantity receipts). The purchase's derived fields are recalculated from receipts and payments.
@Service
@RequiredArgsConstructor
public class PurchaseReceiptService {
    private final PurchaseService purchaseService;
    private final PurchaseReceiptRepository receiptRepository;
    private final PurchasePaymentRepository paymentRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public PurchaseReceiptsResponse list(String purchaseId) {
        Purchase purchase = purchaseService.getPurchaseById(purchaseId);
        requireConfirmed(purchase);
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId);
        List<PurchasePayment> payments = paymentRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId);
        return new PurchaseReceiptsResponse(receipts.stream().map(this::response).toList(),
                payments.stream().map(PurchasePaymentResponse::from).toList(), summarize(purchase, receipts, payments));
    }

    @Transactional
    public PurchaseReceiptMutationResponse create(String purchaseId, PurchaseReceiptRequest request) {
        Purchase purchase = purchaseService.getLockedPurchaseById(purchaseId);
        requireConfirmed(purchase);
        String receiptNo = request.receiptNo().trim();
        if (receiptRepository.existsByPurchaseIdAndReceiptNo(purchaseId, receiptNo)) {
            throw duplicate(receiptNo);
        }
        PurchaseReceipt receipt = new PurchaseReceipt();
        receipt.setPurchase(purchase);
        receipt.setCreatedBy(currentUserService.getUsername());
        apply(receipt, request, receiptNo);
        receiptRepository.saveAndFlush(receipt);
        PurchaseReceiptSummary summary = synchronizePurchase(purchase);
        PurchaseReceiptResponse result = response(receipt);
        auditLogService.log("CREATE", "PURCHASE_RECEIPT", receipt.getId(), null, result);
        return new PurchaseReceiptMutationResponse(result, summary);
    }

    @Transactional
    public PurchaseReceiptMutationResponse update(String receiptId, PurchaseReceiptRequest request) {
        String purchaseId = receiptRepository.findPurchaseIdById(receiptId).orElseThrow(() -> notFound(receiptId));
        Purchase purchase = purchaseService.getLockedPurchaseById(purchaseId);
        requireConfirmed(purchase);
        PurchaseReceipt receipt = findReceipt(receiptId);
        String receiptNo = request.receiptNo().trim();
        if (receiptRepository.existsByPurchaseIdAndReceiptNoAndIdNot(purchaseId, receiptNo, receiptId)) {
            throw duplicate(receiptNo);
        }
        PurchaseReceiptResponse before = response(receipt);
        apply(receipt, request, receiptNo);
        receiptRepository.saveAndFlush(receipt);
        PurchaseReceiptSummary summary = synchronizePurchase(purchase);
        PurchaseReceiptResponse result = response(receipt);
        auditLogService.log("UPDATE", "PURCHASE_RECEIPT", receiptId, before, result);
        return new PurchaseReceiptMutationResponse(result, summary);
    }

    @Transactional
    public PurchaseReceiptSummary delete(String receiptId) {
        String purchaseId = receiptRepository.findPurchaseIdById(receiptId).orElseThrow(() -> notFound(receiptId));
        Purchase purchase = purchaseService.getLockedPurchaseById(purchaseId);
        requireConfirmed(purchase);
        PurchaseReceipt receipt = findReceipt(receiptId);
        PurchaseReceiptResponse before = response(receipt);
        receiptRepository.delete(receipt);
        receiptRepository.flush();
        PurchaseReceiptSummary summary = synchronizePurchase(purchase);
        auditLogService.log("DELETE", "PURCHASE_RECEIPT", receiptId, before, null);
        return summary;
    }

    // Recomputes the purchase's derived fields (quantityReceived, payDueDate) and returns the summary.
    public PurchaseReceiptSummary synchronizePurchase(Purchase purchase) {
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchase.getId());
        List<PurchasePayment> payments = paymentRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchase.getId());
        PurchaseReceiptSummary summary = summarize(purchase, receipts, payments);
        purchase.setQuantityReceived(summary.totalReceivedQuantity());
        purchase.setPayDueDate(payments.stream().map(PurchasePayment::getPayDueDate).min(LocalDate::compareTo).orElse(null));
        purchase.setUpdatedBy(currentUserService.getUsername());
        return summary;
    }

    private PurchaseReceipt findReceipt(String receiptId) {
        return receiptRepository.findById(receiptId).orElseThrow(() -> notFound(receiptId));
    }

    private void apply(PurchaseReceipt receipt, PurchaseReceiptRequest request, String receiptNo) {
        receipt.setQuantity(request.quantity());
        receipt.setReceiptNo(receiptNo);
        receipt.setReceivedDate(request.receivedDate());
        receipt.setUpdatedBy(currentUserService.getUsername());
    }

    private PurchaseReceiptSummary summarize(Purchase purchase, List<PurchaseReceipt> receipts,
            List<PurchasePayment> payments) {
        if (purchase.getQuantity() == null || !Double.isFinite(purchase.getQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase ordered quantity is missing or invalid");
        }
        BigDecimal ordered = BigDecimal.valueOf(purchase.getQuantity());
        BigDecimal received = receipts.stream().map(PurchaseReceipt::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = payments.stream().map(PurchasePayment::getAmountInr).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PurchaseReceiptSummary(ordered, received, ordered.subtract(received), amount, received.compareTo(ordered) > 0);
    }

    private PurchaseReceiptResponse response(PurchaseReceipt receipt) {
        return new PurchaseReceiptResponse(receipt.getId(), receipt.getPurchase().getId(), receipt.getQuantity(),
                receipt.getReceiptNo(), receipt.getReceivedDate(), receipt.getCreatedAt());
    }

    void requireConfirmed(Purchase purchase) {
        if (purchase.getStatus() == null || !"CONFIRMED".equals(purchase.getStatus().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase must be confirmed");
        }
    }

    private ResponseStatusException duplicate(String receiptNo) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Receipt number already exists for this purchase: " + receiptNo);
    }

    private ResponseStatusException notFound(String receiptId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase receipt not found with id: " + receiptId);
    }
}
