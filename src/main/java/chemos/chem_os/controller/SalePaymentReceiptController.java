package chemos.chem_os.controller;

import chemos.chem_os.dto.*;
import chemos.chem_os.services.SalePaymentReceiptService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

// Step 3 of the sale flow.
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sales")
public class SalePaymentReceiptController {
    private final SalePaymentReceiptService service;

    @PreAuthorize("hasAuthority('SALE_VIEW')")
    @GetMapping("/{saleId}/payment-receipts")
    public SalePaymentReceiptsResponse list(@PathVariable String saleId) {
        return service.list(saleId);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PostMapping("/{saleId}/payment-receipts")
    public ResponseEntity<SalePaymentReceiptMutationResponse> create(@PathVariable String saleId,
            @Valid @RequestBody SalePaymentReceiptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(saleId, request));
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PutMapping("/payment-receipts/{id}")
    public SalePaymentReceiptMutationResponse update(@PathVariable String id,
            @Valid @RequestBody SalePaymentReceiptRequest request) {
        return service.update(id, request);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @DeleteMapping("/payment-receipts/{id}")
    public SaleLiftingSummary delete(@PathVariable String id) {
        return service.delete(id);
    }
}
