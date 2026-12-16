package chemos.chem_os.controller;

import chemos.chem_os.dto.*;
import chemos.chem_os.services.PurchasePaymentService;
import chemos.chem_os.services.PurchaseReceiptService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/purchase")
public class PurchaseReceiptController {
    private final PurchaseReceiptService service;
    private final PurchasePaymentService paymentService;

    @PreAuthorize("hasAuthority('PURCHASE_VIEW')")
    @GetMapping("/{purchaseId}/receipts")
    public PurchaseReceiptsResponse list(@PathVariable String purchaseId) {
        return service.list(purchaseId);
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @PostMapping("/{purchaseId}/receipts")
    public ResponseEntity<PurchaseReceiptMutationResponse> create(@PathVariable String purchaseId,
            @Valid @RequestBody PurchaseReceiptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(purchaseId, request));
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @PutMapping("/receipts/{receiptId}")
    public PurchaseReceiptMutationResponse update(@PathVariable String receiptId,
            @Valid @RequestBody PurchaseReceiptRequest request) {
        return service.update(receiptId, request);
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @DeleteMapping("/receipts/{receiptId}")
    public PurchaseReceiptSummary delete(@PathVariable String receiptId) {
        return service.delete(receiptId);
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @PostMapping("/{purchaseId}/payments")
    public ResponseEntity<PurchasePaymentMutationResponse> createPayment(@PathVariable String purchaseId,
            @Valid @RequestBody PurchasePaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.create(purchaseId, request));
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @PutMapping("/payments/{paymentId}")
    public PurchasePaymentMutationResponse updatePayment(@PathVariable String paymentId,
            @Valid @RequestBody PurchasePaymentRequest request) {
        return paymentService.update(paymentId, request);
    }

    @PreAuthorize("hasAuthority('PURCHASE_EDIT')")
    @DeleteMapping("/payments/{paymentId}")
    public PurchaseReceiptSummary deletePayment(@PathVariable String paymentId) {
        return paymentService.delete(paymentId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleStatus(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(new ApiErrorResponse(
                HttpStatus.valueOf(exception.getStatusCode().value()).getReasonPhrase(),
                exception.getReason(), LocalDateTime.now()));
    }
}
