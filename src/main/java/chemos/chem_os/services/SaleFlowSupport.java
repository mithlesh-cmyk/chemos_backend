package chemos.chem_os.services;

import chemos.chem_os.dto.SaleLiftingSummary;
import chemos.chem_os.model.SaleDeliveryOrder;
import chemos.chem_os.model.SaleLifting;
import chemos.chem_os.model.SalePaymentReceipt;
import chemos.chem_os.model.Sales;
import chemos.chem_os.repository.SaleDeliveryOrderRepository;
import chemos.chem_os.repository.SaleLiftingRepository;
import chemos.chem_os.repository.SalePaymentReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

// Rules shared by the three sale-flow steps: delivery orders -> liftings -> payment receipts.
@Service
@RequiredArgsConstructor
public class SaleFlowSupport {
    private final SaleDeliveryOrderRepository deliveryOrderRepository;
    private final SaleLiftingRepository liftingRepository;
    private final SalePaymentReceiptRepository receiptRepository;
    private final CurrentUserService currentUserService;

    public void requireConfirmed(Sales sale) {
        if (sale.getStatus() == null || !"CONFIRMED".equals(sale.getStatus().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale must be confirmed");
        }
    }

    public void requireOrderedQuantity(Sales sale) {
        if (sale.getQuantity() == null || !Double.isFinite(sale.getQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale ordered quantity is missing");
        }
    }

    public SaleLiftingSummary summarize(Sales sale) {
        requireOrderedQuantity(sale);
        String saleId = sale.getId();
        List<SaleDeliveryOrder> dos = deliveryOrderRepository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId);
        List<SaleLifting> liftings = liftingRepository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId);
        List<SalePaymentReceipt> receipts = receiptRepository.findBySaleIdOrderByCreatedAtAscIdAsc(saleId);
        BigDecimal ordered = BigDecimal.valueOf(sale.getQuantity());
        BigDecimal doQty = sum(dos, SaleDeliveryOrder::getQuantity, 3);
        BigDecimal lifted = sum(liftings, SaleLifting::getQuantity, 3);
        BigDecimal due = sum(liftings, SaleLifting::getAmountDueInr, 2);
        BigDecimal received = sum(receipts, SalePaymentReceipt::getAmountReceivedInr, 2);
        return new SaleLiftingSummary(ordered, doQty, lifted, ordered.subtract(lifted), lifted.compareTo(ordered) > 0,
                due, received, due.subtract(received));
    }

    // Recomputes sales.liftedQty / remainingQty from the liftings; call inside the writing transaction.
    public SaleLiftingSummary synchronizeSale(Sales sale) {
        SaleLiftingSummary summary = summarize(sale);
        sale.setLiftedQty(summary.totalLiftedQuantity().doubleValue());
        sale.setRemainingQty(summary.remainingQuantity().doubleValue());
        sale.setUpdatedBy(currentUserService.getUsername());
        return summary;
    }

    private static <T> BigDecimal sum(List<T> rows, Function<T, BigDecimal> field, int scale) {
        return rows.stream().map(field).filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(scale);
    }
}
