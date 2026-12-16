package chemos.chem_os.repository;

import chemos.chem_os.model.SaleLifting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SaleLiftingRepository extends JpaRepository<SaleLifting, String> {
    List<SaleLifting> findBySaleIdOrderByCreatedAtAscIdAsc(String saleId);
    boolean existsByDeliveryOrderId(String deliveryOrderId);
    @Query("select l.sale.id from SaleLifting l where l.id = :id")
    Optional<String> findSaleIdById(@Param("id") String id);
}
