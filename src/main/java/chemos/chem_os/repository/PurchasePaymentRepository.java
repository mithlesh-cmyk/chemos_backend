package chemos.chem_os.repository;

import chemos.chem_os.model.PurchasePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchasePaymentRepository extends JpaRepository<PurchasePayment, String> {
    List<PurchasePayment> findByPurchaseIdOrderByCreatedAtAscIdAsc(String purchaseId);

    @Query("select p.purchase.id from PurchasePayment p where p.id = :id")
    Optional<String> findPurchaseIdById(@Param("id") String id);
}
