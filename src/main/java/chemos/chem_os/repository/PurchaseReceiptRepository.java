package chemos.chem_os.repository;

import chemos.chem_os.model.PurchaseReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchaseReceiptRepository extends JpaRepository<PurchaseReceipt, String> {
    List<PurchaseReceipt> findByPurchaseIdOrderByCreatedAtAscIdAsc(String purchaseId);
    boolean existsByPurchaseIdAndReceiptNoAndIdNot(String purchaseId, String receiptNo, String id);
    boolean existsByPurchaseIdAndReceiptNo(String purchaseId, String receiptNo);
    @Query("select r.purchase.id from PurchaseReceipt r where r.id = :id")
    Optional<String> findPurchaseIdById(@Param("id") String id);
}
