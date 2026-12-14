package chemos.chem_os.controller;

import chemos.chem_os.dto.*;
import chemos.chem_os.services.SaleDeliveryOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

// Step 1 of the sale flow; also the source of the lifting form's DO No dropdown.
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sales")
public class SaleDeliveryOrderController {
    private final SaleDeliveryOrderService service;

    @PreAuthorize("hasAuthority('SALE_VIEW')")
    @GetMapping("/{saleId}/delivery-orders")
    public SaleDeliveryOrdersResponse list(@PathVariable String saleId) {
        return service.list(saleId);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PostMapping("/{saleId}/delivery-orders")
    public ResponseEntity<SaleDeliveryOrderMutationResponse> create(@PathVariable String saleId,
            @Valid @RequestBody SaleDeliveryOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(saleId, request));
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PutMapping("/delivery-orders/{id}")
    public SaleDeliveryOrderMutationResponse update(@PathVariable String id,
            @Valid @RequestBody SaleDeliveryOrderRequest request) {
        return service.update(id, request);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @DeleteMapping("/delivery-orders/{id}")
    public SaleLiftingSummary delete(@PathVariable String id) {
        return service.delete(id);
    }
}
