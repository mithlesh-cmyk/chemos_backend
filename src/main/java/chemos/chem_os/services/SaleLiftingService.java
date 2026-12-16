package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.SaleDeliveryOrder;
import chemos.chem_os.model.SaleLifting;
import chemos.chem_os.model.Sales;
import chemos.chem_os.repository.SaleDeliveryOrderRepository;
import chemos.chem_os.repository.SaleLiftingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

// Step 2: liftings against a delivery order of the same sale. sales.liftedQty / remainingQty are derived on every write.
@Service
@RequiredArgsConstructor
public class SaleLiftingService {
    private final SalesService salesService;
    private final SaleFlowSupport flow;
    private final SaleLiftingRepository liftingRepository;
    private final SaleDeliveryOrderRepository deliveryOrderRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public SaleLiftingsResponse list(String saleId) {
        Sales sale = salesService.getSaleById(saleId);
        flow.requireConfirmed(sale);
        List<SaleLifting> liftings = liftingRepository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId);
        return new SaleLiftingsResponse(liftings.stream().map(SaleLiftingResponse::from).toList(),
                flow.summarize(sale));
    }

    @Transactional
    public SaleLiftingMutationResponse create(String saleId, SaleLiftingRequest request) {
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SaleLifting lifting = new SaleLifting();
        lifting.setSale(sale);
        lifting.setCreatedBy(currentUserService.getUsername());
        apply(lifting, request, saleId);
        liftingRepository.saveAndFlush(lifting);
        SaleLiftingSummary summary = flow.synchronizeSale(sale);
        SaleLiftingResponse result = SaleLiftingResponse.from(lifting);
        auditLogService.log("CREATE_LIFTING", "SALE", saleId, null, result);
        return new SaleLiftingMutationResponse(result, summary);
    }

    @Transactional
    public SaleLiftingMutationResponse update(String liftingId, SaleLiftingRequest request) {
        String saleId = liftingRepository.findSaleIdById(liftingId).orElseThrow(() -> notFound(liftingId));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SaleLifting lifting = liftingRepository.findById(liftingId).orElseThrow(() -> notFound(liftingId));
        SaleLiftingResponse before = SaleLiftingResponse.from(lifting);
        apply(lifting, request, saleId);
        liftingRepository.saveAndFlush(lifting);
        SaleLiftingSummary summary = flow.synchronizeSale(sale);
        SaleLiftingResponse result = SaleLiftingResponse.from(lifting);
        auditLogService.log("UPDATE_LIFTING", "SALE", saleId, before, result);
        return new SaleLiftingMutationResponse(result, summary);
    }

    @Transactional
    public SaleLiftingSummary delete(String liftingId) {
        String saleId = liftingRepository.findSaleIdById(liftingId).orElseThrow(() -> notFound(liftingId));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SaleLifting lifting = liftingRepository.findById(liftingId).orElseThrow(() -> notFound(liftingId));
        SaleLiftingResponse before = SaleLiftingResponse.from(lifting);
        liftingRepository.delete(lifting);
        liftingRepository.flush();
        SaleLiftingSummary summary = flow.synchronizeSale(sale);
        auditLogService.log("DELETE_LIFTING", "SALE", saleId, before, null);
        return summary;
    }

    private void apply(SaleLifting lifting, SaleLiftingRequest r, String saleId) {
        SaleDeliveryOrder order = null;
        if (r.deliveryOrderId() != null) {
            order = deliveryOrderRepository.findById(r.deliveryOrderId())
                    .filter(d -> d.getSale().getId().equals(saleId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "deliveryOrderId: not a delivery order of this sale"));
        }
        lifting.setDeliveryOrder(order);
        lifting.setLiftingDate(r.liftingDate());
        lifting.setQuantity(r.quantity() == null ? null : r.quantity().setScale(3));
        lifting.setPayDueDate(r.payDueDate());
        lifting.setAmountDueInr(r.amountDueInr() == null ? null : r.amountDueInr().setScale(2));
        lifting.setUpdatedBy(currentUserService.getUsername());
    }

    private ResponseStatusException notFound(String liftingId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale lifting not found with id: " + liftingId);
    }
}
