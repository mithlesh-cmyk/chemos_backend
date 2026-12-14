package chemos.chem_os.repository;

import chemos.chem_os.model.SalePaymentReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SalePaymentReceiptRepository extends JpaRepository<SalePaymentReceipt, String> {
    List<SalePaymentReceipt> findBySaleIdOrderByCreatedAtAscIdAsc(String saleId);
    @Query("select r.sale.id from SalePaymentReceipt r where r.id = :id")
    Optional<String> findSaleIdById(@Param("id") String id);
}
