package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// Step 1: a delivery order (DO No, quantity, date) entered manually against a confirmed sale.
@Getter
@Setter
@Entity
@Table(name = "sale_delivery_order",
        indexes = @Index(name = "idx_sale_delivery_order_sale_id", columnList = "sale_id"),
        uniqueConstraints = @UniqueConstraint(name = "uq_sale_delivery_order_do_no", columnNames = {"sale_id", "do_no"}))
public class SaleDeliveryOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sales sale;

    @Column(name = "do_no", nullable = false, length = 100)
    private String doNo;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "do_date", nullable = false)
    private LocalDate doDate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "updated_by", nullable = false)
    private String updatedBy;
}
