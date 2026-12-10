package chemos.chem_os.controller;

import chemos.chem_os.dto.*;
import chemos.chem_os.services.SaleLiftingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sales")
public class SaleLiftingController {
    private final SaleLiftingService service;

    @PreAuthorize("hasAuthority('SALE_VIEW')")
    @GetMapping("/{saleId}/liftings")
    public SaleLiftingsResponse list(@PathVariable String saleId) {
        return service.list(saleId);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PostMapping("/{saleId}/liftings")
    public ResponseEntity<SaleLiftingMutationResponse> create(@PathVariable String saleId,
            @Valid @RequestBody SaleLiftingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(saleId, request));
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @PutMapping("/liftings/{liftingId}")
    public SaleLiftingMutationResponse update(@PathVariable String liftingId,
            @Valid @RequestBody SaleLiftingRequest request) {
        return service.update(liftingId, request);
    }

    @PreAuthorize("hasAuthority('SALE_EDIT')")
    @DeleteMapping("/liftings/{liftingId}")
    public SaleLiftingSummary delete(@PathVariable String liftingId) {
        return service.delete(liftingId);
    }
}
