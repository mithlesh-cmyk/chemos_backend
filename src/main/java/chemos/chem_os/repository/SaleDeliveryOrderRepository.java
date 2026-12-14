package chemos.chem_os.repository;

import chemos.chem_os.model.SaleDeliveryOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SaleDeliveryOrderRepository extends JpaRepository<SaleDeliveryOrder, String> {
    List<SaleDeliveryOrder> findBySaleIdOrderByCreatedAtAscIdAsc(String saleId);
    boolean existsBySaleIdAndDoNo(String saleId, String doNo);
    boolean existsBySaleIdAndDoNoAndIdNot(String saleId, String doNo, String id);
    @Query("select d.sale.id from SaleDeliveryOrder d where d.id = :id")
    Optional<String> findSaleIdById(@Param("id") String id);
}
