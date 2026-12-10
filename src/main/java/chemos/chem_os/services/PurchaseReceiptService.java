package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchasePayment;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.repository.PurchasePaymentAllocationRepository;
import chemos.chem_os.repository.PurchasePaymentRepository;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class PurchaseReceiptService {
    private final PurchaseService purchaseService;
    private final PurchaseReceiptRepository receiptRepository;
    private final PurchasePaymentRepository paymentRepository;
    private final PurchasePaymentAllocationRepository allocationRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public PurchaseReceiptsResponse list(String purchaseId) {
        Purchase purchase = purchaseService.getPurchaseById(purchaseId);
        requireConfirmed(purchase);
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId);
        Map<String, BigDecimal> allocated = allocatedByReceipt(purchaseId);
        List<PurchasePaymentResponse> payments = paymentRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId)
                .stream().map(PurchasePaymentResponse::from).toList();
        return new PurchaseReceiptsResponse(receipts.stream().map(r -> response(r, allocated)).toList(),
                payments, summarize(purchase, receipts, allocated));
    }

    @Transactional
    public PurchaseReceiptMutationResponse create(String purchaseId, PurchaseReceiptRequest request) {
        Purchase purchase = purchaseService.getLockedPurchaseById(purchaseId);
        requireConfirmed(purchase);
        requirePaymentPair(request);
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
        PurchaseReceiptResponse result = response(receipt, allocatedByReceipt(purchaseId));
        auditLogService.log("CREATE", "PURCHASE_RECEIPT", receipt.getId(), null, result);
        return new PurchaseReceiptMutationResponse(result, summary);
    }

    @Transactional
    public PurchaseReceiptMutationResponse update(String receiptId, PurchaseReceiptRequest request) {
        Purchase purchase = lockPurchaseForReceipt(receiptId);
        requireConfirmed(purchase);
        requirePaymentPair(request);
        PurchaseReceipt receipt = findReceipt(receiptId);
        String receiptNo = request.receiptNo().trim();
        if (receiptRepository.existsByPurchaseIdAndReceiptNoAndIdNot(purchase.getId(), receiptNo, receiptId)) {
            throw duplicate(receiptNo);
        }
        PurchaseReceiptResponse before = response(receipt, allocatedByReceipt(purchase.getId()));
        apply(receipt, request, receiptNo);
        receiptRepository.saveAndFlush(receipt);
        PurchaseReceiptSummary summary = synchronizePurchase(purchase);
        PurchaseReceiptResponse result = response(receipt, allocatedByReceipt(purchase.getId()));
        auditLogService.log("UPDATE", "PURCHASE_RECEIPT", receiptId, before, result);
        return new PurchaseReceiptMutationResponse(result, summary);
    }

    @Transactional
    public PurchaseReceiptSummary delete(String receiptId) {
        Purchase purchase = lockPurchaseForReceipt(receiptId);
        requireConfirmed(purchase);
        PurchaseReceipt receipt = findReceipt(receiptId);
        if (allocationRepository.existsByReceiptId(receiptId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Receipt has payment allocations; remove or edit those payments first");
        }
        PurchaseReceiptResponse before = response(receipt, allocatedByReceipt(purchase.getId()));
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

    private void requirePaymentPair(PurchaseReceiptRequest request) {
        if ((request.paymentDate() == null) != (request.amountInr() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "paymentDate and amountInr must be provided together");
        }
    }

    private void apply(PurchaseReceipt receipt, PurchaseReceiptRequest request, String receiptNo) {
        receipt.setQuantity(request.quantity());
        receipt.setReceiptNo(receiptNo);
        receipt.setPayDueDate(request.payDueDate());
        receipt.setPaymentDate(request.paymentDate());
        receipt.setAmountInr(request.amountInr());
        receipt.setUpdatedBy(currentUserService.getUsername());
    }

    // Recomputes the purchase's derived fields from its receipts and payments and returns the summary.
    public PurchaseReceiptSummary synchronizePurchase(Purchase purchase) {
        List<PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchase.getId());
        PurchaseReceiptSummary summary = summarize(purchase, receipts, allocatedByReceipt(purchase.getId()));
        purchase.setQuantityReceived(summary.totalReceivedQuantity());
        purchase.setPayDueDate(Stream.concat(
                        receipts.stream().map(PurchaseReceipt::getPayDueDate),
                        paymentRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchase.getId()).stream()
                                .map(PurchasePayment::getPayDueDate))
                .filter(java.util.Objects::nonNull).min(LocalDate::compareTo).orElse(null));
        purchase.setUpdatedBy(currentUserService.getUsername());
        return summary;
    }

    private Map<String, BigDecimal> allocatedByReceipt(String purchaseId) {
        Map<String, BigDecimal> allocated = new HashMap<>();
        for (Object[] row : allocationRepository.sumByReceiptForPurchase(purchaseId)) {
            allocated.put((String) row[0], (BigDecimal) row[1]);
        }
        return allocated;
    }

    private BigDecimal paid(PurchaseReceipt receipt, Map<String, BigDecimal> allocated) {
        BigDecimal direct = receipt.getAmountInr() == null ? BigDecimal.ZERO : receipt.getAmountInr();
        return direct.add(allocated.getOrDefault(receipt.getId(), BigDecimal.ZERO));
    }

    private PurchaseReceiptSummary summarize(Purchase purchase, List<PurchaseReceipt> receipts,
            Map<String, BigDecimal> allocated) {
        if (purchase.getQuantity() == null || !Double.isFinite(purchase.getQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase ordered quantity is missing or invalid");
        }
        BigDecimal ordered = BigDecimal.valueOf(purchase.getQuantity());
        BigDecimal received = receipts.stream().map(PurchaseReceipt::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = receipts.stream().map(r -> paid(r, allocated)).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PurchaseReceiptSummary(ordered, received, ordered.subtract(received), amount, received.compareTo(ordered) > 0);
    }

    private PurchaseReceiptResponse response(PurchaseReceipt receipt, Map<String, BigDecimal> allocated) {
        return new PurchaseReceiptResponse(receipt.getId(), receipt.getPurchase().getId(), receipt.getQuantity(),
                receipt.getReceiptNo(), receipt.getPayDueDate(), receipt.getPaymentDate(), receipt.getAmountInr(),
                allocated.getOrDefault(receipt.getId(), BigDecimal.ZERO), paid(receipt, allocated),
                receipt.getCreatedAt());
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
