package chemos.chem_os.services;

import chemos.chem_os.dto.PurchasePaymentMutationResponse;
import chemos.chem_os.dto.PurchasePaymentRequest;
import chemos.chem_os.dto.PurchasePaymentResponse;
import chemos.chem_os.dto.PurchaseReceiptSummary;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.model.PurchasePayment;
import chemos.chem_os.repository.PurchasePaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Part 2 (payments): amount, received (payment) date and due date, recorded per purchase.
@Service
@RequiredArgsConstructor
public class PurchasePaymentService {
    private final PurchaseService purchaseService;
    private final PurchaseReceiptService receiptService;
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
        apply(payment, request);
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
        apply(payment, request);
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

    private void apply(PurchasePayment payment, PurchasePaymentRequest request) {
        payment.setAmountInr(request.amountInr());
        payment.setPaymentDate(request.paymentDate());
        payment.setPayDueDate(request.payDueDate());
        payment.setUpdatedBy(currentUserService.getUsername());
    }

    private Purchase lockPurchaseForPayment(String paymentId) {
        String purchaseId = paymentRepository.findPurchaseIdById(paymentId).orElseThrow(() -> notFound(paymentId));
        return purchaseService.getLockedPurchaseById(purchaseId);
    }

    private PurchasePayment findPayment(String paymentId) {
        return paymentRepository.findById(paymentId).orElseThrow(() -> notFound(paymentId));
    }

    private ResponseStatusException notFound(String paymentId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase payment not found with id: " + paymentId);
    }
}
