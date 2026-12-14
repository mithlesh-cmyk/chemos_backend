package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// Step 2: a lifting against one of the sale's delivery orders. All business fields are optional.
@Getter
@Setter
@Entity
@Table(name = "sale_lifting",
        indexes = {
                @Index(name = "idx_sale_lifting_sale_id", columnList = "sale_id"),
                @Index(name = "idx_sale_lifting_delivery_order_id", columnList = "delivery_order_id")})
public class SaleLifting {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sales sale;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "delivery_order_id")
    private SaleDeliveryOrder deliveryOrder;

    @Column(name = "lifting_date")
    private LocalDate liftingDate;

    @Column(precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "pay_due_date")
    private LocalDate payDueDate;

    @Column(name = "amount_due_inr", precision = 18, scale = 2)
    private BigDecimal amountDueInr;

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
