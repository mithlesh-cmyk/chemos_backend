package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PurchaseReceiptService {
    private final PurchaseService purchaseService;
    private final PurchaseReceiptRepository receiptRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public PurchaseReceiptsResponse list(String purchaseId) {
        Purchase purchase = purchaseService.getPurchaseById(purchaseId);
        requireConfirmed(purchase);
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId);
        return new PurchaseReceiptsResponse(receipts.stream().map(this::response).toList(), summarize(purchase, receipts));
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
        Purchase purchase = lockPurchaseForReceipt(receiptId);
        requireConfirmed(purchase);
        PurchaseReceipt receipt = findReceipt(receiptId);
        String receiptNo = request.receiptNo().trim();
        if (receiptRepository.existsByPurchaseIdAndReceiptNoAndIdNot(purchase.getId(), receiptNo, receiptId)) {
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
        Purchase purchase = lockPurchaseForReceipt(receiptId);
        requireConfirmed(purchase);
        PurchaseReceipt receipt = findReceipt(receiptId);
        PurchaseReceiptResponse before = response(receipt);
        receiptRepository.delete(receipt);
        receiptRepository.flush();
        PurchaseReceiptSummary summary = synchronizePurchase(purchase);
        auditLogService.log("DELETE", "PURCHASE_RECEIPT", receiptId, before, null);
        return summary;
    }

    private Purchase lockPurchaseForReceipt(String receiptId) {
        String purchaseId = receiptRepository.findPurchaseIdById(receiptId)
                .orElseThrow(() -> notFound(receiptId));
        return purchaseService.getLockedPurchaseById(purchaseId);
    }

    private PurchaseReceipt findReceipt(String receiptId) {
        return receiptRepository.findById(receiptId).orElseThrow(() -> notFound(receiptId));
    }

    private void apply(PurchaseReceipt receipt, PurchaseReceiptRequest request, String receiptNo) {
        receipt.setQuantity(request.quantity());
        receipt.setReceiptNo(receiptNo);
        receipt.setPayDueDate(request.payDueDate());
        receipt.setPaymentDate(request.paymentDate());
        receipt.setAmountInr(request.amountInr());
        receipt.setUpdatedBy(currentUserService.getUsername());
    }

    private PurchaseReceiptSummary synchronizePurchase(Purchase purchase) {
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchase.getId());
        PurchaseReceiptSummary summary = summarize(purchase, receipts);
        purchase.setQuantityReceived(summary.totalReceivedQuantity());
        purchase.setPayDueDate(receipts.stream().map(PurchaseReceipt::getPayDueDate).min(LocalDate::compareTo).orElse(null));
        purchase.setUpdatedBy(currentUserService.getUsername());
        return summary;
    }

    private PurchaseReceiptSummary summarize(Purchase purchase, List<PurchaseReceipt> receipts) {
        if (purchase.getQuantity() == null || !Double.isFinite(purchase.getQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase ordered quantity is missing or invalid");
        }
        BigDecimal ordered = BigDecimal.valueOf(purchase.getQuantity());
        BigDecimal received = receipts.stream().map(PurchaseReceipt::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = receipts.stream().map(PurchaseReceipt::getAmountInr).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PurchaseReceiptSummary(ordered, received, ordered.subtract(received), amount, received.compareTo(ordered) > 0);
    }

    private PurchaseReceiptResponse response(PurchaseReceipt receipt) {
        return new PurchaseReceiptResponse(receipt.getId(), receipt.getPurchase().getId(), receipt.getQuantity(),
                receipt.getReceiptNo(), receipt.getPayDueDate(), receipt.getPaymentDate(), receipt.getAmountInr(),
                receipt.getCreatedAt());
    }

    private void requireConfirmed(Purchase purchase) {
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
