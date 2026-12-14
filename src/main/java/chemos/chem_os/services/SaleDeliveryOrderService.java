package chemos.chem_os.services;

import chemos.chem_os.dto.*;
import chemos.chem_os.model.SaleDeliveryOrder;
import chemos.chem_os.model.Sales;
import chemos.chem_os.repository.SaleDeliveryOrderRepository;
import chemos.chem_os.repository.SaleLiftingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Step 1: delivery orders (DO No, quantity, date), all entered manually. They feed the lifting form's dropdown.
@Service
@RequiredArgsConstructor
public class SaleDeliveryOrderService {
    private final SalesService salesService;
    private final SaleFlowSupport flow;
    private final SaleDeliveryOrderRepository repository;
    private final SaleLiftingRepository liftingRepository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public SaleDeliveryOrdersResponse list(String saleId) {
        Sales sale = salesService.getSaleById(saleId);
        flow.requireConfirmed(sale);
        return new SaleDeliveryOrdersResponse(repository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId).stream()
                .map(SaleDeliveryOrderResponse::from).toList(), flow.summarize(sale));
    }

    @Transactional
    public SaleDeliveryOrderMutationResponse create(String saleId, SaleDeliveryOrderRequest request) {
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        if (repository.existsBySaleIdAndDoNo(saleId, request.doNo())) {
            throw duplicate(request.doNo());
        }
        SaleDeliveryOrder order = new SaleDeliveryOrder();
        order.setSale(sale);
        order.setCreatedBy(currentUserService.getUsername());
        apply(order, request);
        save(order);
        SaleDeliveryOrderResponse result = SaleDeliveryOrderResponse.from(order);
        auditLogService.log("CREATE_DELIVERY_ORDER", "SALE", saleId, null, result);
        return new SaleDeliveryOrderMutationResponse(result, flow.summarize(sale));
    }

    @Transactional
    public SaleDeliveryOrderMutationResponse update(String id, SaleDeliveryOrderRequest request) {
        String saleId = repository.findSaleIdById(id).orElseThrow(() -> notFound(id));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SaleDeliveryOrder order = repository.findById(id).orElseThrow(() -> notFound(id));
        if (repository.existsBySaleIdAndDoNoAndIdNot(saleId, request.doNo(), id)) {
            throw duplicate(request.doNo());
        }
        SaleDeliveryOrderResponse before = SaleDeliveryOrderResponse.from(order);
        apply(order, request);
        save(order);
        SaleDeliveryOrderResponse result = SaleDeliveryOrderResponse.from(order);
        auditLogService.log("UPDATE_DELIVERY_ORDER", "SALE", saleId, before, result);
        return new SaleDeliveryOrderMutationResponse(result, flow.summarize(sale));
    }

    @Transactional
    public SaleLiftingSummary delete(String id) {
        String saleId = repository.findSaleIdById(id).orElseThrow(() -> notFound(id));
        Sales sale = salesService.getLockedSaleById(saleId);
        flow.requireConfirmed(sale);
        flow.requireOrderedQuantity(sale);
        SaleDeliveryOrder order = repository.findById(id).orElseThrow(() -> notFound(id));
        if (liftingRepository.existsByDeliveryOrderId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Delivery order is used by liftings: remove or change them first");
        }
        SaleDeliveryOrderResponse before = SaleDeliveryOrderResponse.from(order);
        repository.delete(order);
        repository.flush();
        auditLogService.log("DELETE_DELIVERY_ORDER", "SALE", saleId, before, null);
        return flow.summarize(sale);
    }

    private void apply(SaleDeliveryOrder order, SaleDeliveryOrderRequest r) {
        order.setDoNo(r.doNo());
        order.setQuantity(r.quantity().setScale(3));
        order.setDoDate(r.doDate());
        order.setUpdatedBy(currentUserService.getUsername());
    }

    private void save(SaleDeliveryOrder order) {
        try {
            repository.saveAndFlush(order);
        } catch (DataIntegrityViolationException e) {
            throw duplicate(order.getDoNo()); // concurrent insert hit uq (sale_id, do_no)
        }
    }

    private ResponseStatusException duplicate(String doNo) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "DO number already exists for this sale: " + doNo);
    }

    private ResponseStatusException notFound(String id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery order not found with id: " + id);
    }
}
