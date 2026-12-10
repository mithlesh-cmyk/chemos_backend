package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.SaleLifting;
import chemos.chem_os.model.Sales;
import chemos.chem_os.repository.SaleLiftingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

// Liftings against a confirmed sale. sales.liftedQty / remainingQty are derived from them on every write.
@Service
@RequiredArgsConstructor
public class SaleLiftingService {
    private final SalesService salesService;
    private final SaleLiftingRepository liftingRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public SaleLiftingsResponse list(String saleId) {
        Sales sale = salesService.getSaleById(saleId);
        requireConfirmed(sale);
        List<SaleLifting> liftings = liftingRepository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId);
        return new SaleLiftingsResponse(liftings.stream().map(SaleLiftingResponse::from).toList(),
                summarize(sale, liftings));
    }

    @Transactional
    public SaleLiftingMutationResponse create(String saleId, SaleLiftingRequest request) {
        Sales sale = salesService.getLockedSaleById(saleId);
        requireConfirmed(sale);
        requireOrderedQuantity(sale);
        if (request.doNo() != null && liftingRepository.existsBySaleIdAndDoNo(saleId, request.doNo())) {
            throw duplicate(request.doNo());
        }
        SaleLifting lifting = new SaleLifting();
        lifting.setSale(sale);
        lifting.setCreatedBy(currentUserService.getUsername());
        apply(lifting, request);
        save(lifting, request.doNo());
        SaleLiftingSummary summary = synchronizeSale(sale);
        SaleLiftingResponse result = SaleLiftingResponse.from(lifting);
        auditLogService.log("CREATE", "SALE", saleId, null, result);
        return new SaleLiftingMutationResponse(result, summary);
    }

    @Transactional
    public SaleLiftingMutationResponse update(String liftingId, SaleLiftingRequest request) {
        String saleId = liftingRepository.findSaleIdById(liftingId).orElseThrow(() -> notFound(liftingId));
        Sales sale = salesService.getLockedSaleById(saleId);
        requireConfirmed(sale);
        requireOrderedQuantity(sale);
        SaleLifting lifting = liftingRepository.findById(liftingId).orElseThrow(() -> notFound(liftingId));
        if (request.doNo() != null
                && liftingRepository.existsBySaleIdAndDoNoAndIdNot(saleId, request.doNo(), liftingId)) {
            throw duplicate(request.doNo());
        }
        SaleLiftingResponse before = SaleLiftingResponse.from(lifting);
        apply(lifting, request);
        save(lifting, request.doNo());
        SaleLiftingSummary summary = synchronizeSale(sale);
        SaleLiftingResponse result = SaleLiftingResponse.from(lifting);
        auditLogService.log("UPDATE", "SALE", saleId, before, result);
        return new SaleLiftingMutationResponse(result, summary);
    }

    @Transactional
    public SaleLiftingSummary delete(String liftingId) {
        String saleId = liftingRepository.findSaleIdById(liftingId).orElseThrow(() -> notFound(liftingId));
        Sales sale = salesService.getLockedSaleById(saleId);
        requireConfirmed(sale);
        requireOrderedQuantity(sale);
        SaleLifting lifting = liftingRepository.findById(liftingId).orElseThrow(() -> notFound(liftingId));
        SaleLiftingResponse before = SaleLiftingResponse.from(lifting);
        liftingRepository.delete(lifting);
        liftingRepository.flush();
        SaleLiftingSummary summary = synchronizeSale(sale);
        auditLogService.log("DELETE", "SALE", saleId, before, null);
        return summary;
    }

    // Recomputes sales.liftedQty / remainingQty from the liftings and returns the summary.
    private SaleLiftingSummary synchronizeSale(Sales sale) {
        List<SaleLifting> liftings = liftingRepository.findBySaleIdOrderByCreatedAtAscIdAsc(sale.getId());
        SaleLiftingSummary summary = summarize(sale, liftings);
        sale.setLiftedQty(summary.totalLiftedQuantity().doubleValue());
        sale.setRemainingQty(summary.remainingQuantity().doubleValue());
        sale.setUpdatedBy(currentUserService.getUsername());
        return summary;
    }

    private void save(SaleLifting lifting, String doNo) {
        try {
            liftingRepository.saveAndFlush(lifting);
        } catch (DataIntegrityViolationException e) {
            // Concurrent insert hit the partial unique index on (sale_id, do_no).
            throw doNo != null ? duplicate(doNo) : e;
        }
    }

    private void apply(SaleLifting lifting, SaleLiftingRequest r) {
        lifting.setLiftingDate(r.liftingDate());
        lifting.setQuantity(r.quantity().setScale(3));
        lifting.setDoNo(r.doNo());
        lifting.setPayDueDate(r.payDueDate());
        lifting.setAmountDueInr(r.amountDueInr() == null ? null : r.amountDueInr().setScale(2));
        lifting.setPaymentReceivedDate(r.paymentReceivedDate());
        lifting.setAmountReceivedInr(r.amountReceivedInr() == null ? null : r.amountReceivedInr().setScale(2));
        lifting.setUpdatedBy(currentUserService.getUsername());
    }

    private SaleLiftingSummary summarize(Sales sale, List<SaleLifting> liftings) {
        requireOrderedQuantity(sale);
        BigDecimal ordered = BigDecimal.valueOf(sale.getQuantity());
        BigDecimal lifted = liftings.stream().map(SaleLifting::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(3);
        BigDecimal due = liftings.stream().map(l -> orZero(l.getAmountDueInr())).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
        BigDecimal received = liftings.stream().map(l -> orZero(l.getAmountReceivedInr()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
        return new SaleLiftingSummary(ordered, lifted, ordered.subtract(lifted), lifted.compareTo(ordered) > 0,
                due, received, due.subtract(received));
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private void requireConfirmed(Sales sale) {
        if (sale.getStatus() == null || !"CONFIRMED".equals(sale.getStatus().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale must be confirmed");
        }
    }

    private void requireOrderedQuantity(Sales sale) {
        if (sale.getQuantity() == null || !Double.isFinite(sale.getQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale ordered quantity is missing");
        }
    }

    private ResponseStatusException duplicate(String doNo) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "DO number already exists for this sale: " + doNo);
    }

    private ResponseStatusException notFound(String liftingId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale lifting not found with id: " + liftingId);
    }
}
