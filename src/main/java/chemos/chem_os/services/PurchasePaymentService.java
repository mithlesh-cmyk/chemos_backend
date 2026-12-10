package chemos.chem_os.services;

import chemos.chem_os.dto.PurchasePaymentMutationResponse;
import chemos.chem_os.dto.PurchasePaymentRequest;
import chemos.chem_os.dto.PurchasePaymentResponse;
import chemos.chem_os.dto.PurchaseReceiptSummary;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchasePayment;
import chemos.chem_os.model.PurchasePaymentAllocation;
import chemos.chem_os.model.PurchaseReceipt;
import chemos.chem_os.repository.PurchasePaymentRepository;
import chemos.chem_os.repository.PurchaseReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// One payment is split into amounts against several of the purchase's B/L / receipt tracking numbers.
@Service
@RequiredArgsConstructor
public class PurchasePaymentService {
    private final PurchaseService purchaseService;
    private final PurchaseReceiptService receiptService;
    private final PurchaseReceiptRepository receiptRepository;
    private final PurchasePaymentRepository paymentRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional
    public PurchasePaymentMutationResponse create(String purchaseId, PurchasePaymentRequest request) {
        Purchase purchase = purchaseService.getLockedPurchaseById(purchaseId);
        receiptService.requireConfirmed(purchase);
        PurchasePayment payment = new PurchasePayment();
        payment.setPurchase(purchase);
        payment.setCreatedBy(currentUserService.getUsername());
        apply(payment, purchaseId, request);
        paymentRepository.saveAndFlush(payment);
        PurchaseReceiptSummary summary = receiptService.synchronizePurchase(purchase);
        PurchasePaymentResponse result = PurchasePaymentResponse.from(payment);
        auditLogService.log("CREATE", "PURCHASE_PAYMENT", payment.getId(), null, result);
        return new PurchasePaymentMutationResponse(result, summary);
    }

    @Transactional
    public PurchasePaymentMutationResponse update(String paymentId, PurchasePaymentRequest request) {
        Purchase purchase = lockPurchaseForPayment(paymentId);
        receiptService.requireConfirmed(purchase);
        PurchasePayment payment = findPayment(paymentId);
        PurchasePaymentResponse before = PurchasePaymentResponse.from(payment);
        apply(payment, purchase.getId(), request);
        paymentRepository.saveAndFlush(payment);
        PurchaseReceiptSummary summary = receiptService.synchronizePurchase(purchase);
        PurchasePaymentResponse result = PurchasePaymentResponse.from(payment);
        auditLogService.log("UPDATE", "PURCHASE_PAYMENT", paymentId, before, result);
        return new PurchasePaymentMutationResponse(result, summary);
    }

    @Transactional
    public PurchaseReceiptSummary delete(String paymentId) {
        Purchase purchase = lockPurchaseForPayment(paymentId);
        receiptService.requireConfirmed(purchase);
        PurchasePayment payment = findPayment(paymentId);
        PurchasePaymentResponse before = PurchasePaymentResponse.from(payment);
        paymentRepository.delete(payment);
        paymentRepository.flush();
        PurchaseReceiptSummary summary = receiptService.synchronizePurchase(purchase);
        auditLogService.log("DELETE", "PURCHASE_PAYMENT", paymentId, before, null);
        return summary;
    }

    private void apply(PurchasePayment payment, String purchaseId, PurchasePaymentRequest request) {
        Map<String, PurchaseReceipt> receipts = receiptRepository.findByPurchaseIdOrderByCreatedAtAscIdAsc(purchaseId)
                .stream().collect(Collectors.toMap(PurchaseReceipt::getId, Function.identity()));
        Map<String, BigDecimal> requested = new LinkedHashMap<>();
        for (PurchasePaymentRequest.Allocation allocation : request.allocations()) {
            String receiptId = allocation.receiptId().trim();
            if (!receipts.containsKey(receiptId)) {
                throw badRequest("Receipt does not belong to this purchase: " + receiptId);
            }
            if (requested.put(receiptId, allocation.amountInr()) != null) {
                throw badRequest("Receipt selected more than once: " + receiptId);
            }
        }
        BigDecimal allocated = requested.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (allocated.compareTo(request.amountInr()) != 0) {
            throw badRequest("Allocated amounts (" + allocated.toPlainString()
                    + ") must equal the payment amount (" + request.amountInr().toPlainString() + ")");
        }

        payment.setPaymentDate(request.paymentDate());
        payment.setPayDueDate(request.payDueDate());
        payment.setAmountInr(request.amountInr());
        payment.setUpdatedBy(currentUserService.getUsername());

        // Reconcile in place so a re-selected receipt keeps its row (unique per payment and receipt).
        payment.getAllocations().removeIf(a -> !requested.containsKey(a.getReceipt().getId()));
        Map<String, PurchasePaymentAllocation> existing = payment.getAllocations().stream()
                .collect(Collectors.toMap(a -> a.getReceipt().getId(), Function.identity()));
        requested.forEach((receiptId, amount) -> {
            PurchasePaymentAllocation allocation = existing.get(receiptId);
            if (allocation == null) {
                allocation = new PurchasePaymentAllocation();
                allocation.setPayment(payment);
                allocation.setReceipt(receipts.get(receiptId));
                payment.getAllocations().add(allocation);
            }
            allocation.setAmountInr(amount);
        });
    }

    private Purchase lockPurchaseForPayment(String paymentId) {
        String purchaseId = paymentRepository.findPurchaseIdById(paymentId).orElseThrow(() -> notFound(paymentId));
        return purchaseService.getLockedPurchaseById(purchaseId);
    }

    private PurchasePayment findPayment(String paymentId) {
        return paymentRepository.findById(paymentId).orElseThrow(() -> notFound(paymentId));
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException notFound(String paymentId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase payment not found with id: " + paymentId);
    }
}
