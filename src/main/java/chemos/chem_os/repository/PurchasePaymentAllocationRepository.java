package chemos.chem_os.repository;

import chemos.chem_os.model.PurchasePaymentAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PurchasePaymentAllocationRepository extends JpaRepository<PurchasePaymentAllocation, String> {
    boolean existsByReceiptId(String receiptId);

    // Each row is [receiptId, total allocated amount].
    @Query("select a.receipt.id, sum(a.amountInr) from PurchasePaymentAllocation a "
            + "where a.payment.purchase.id = :purchaseId group by a.receipt.id")
    List<Object[]> sumByReceiptForPurchase(@Param("purchaseId") String purchaseId);
}
