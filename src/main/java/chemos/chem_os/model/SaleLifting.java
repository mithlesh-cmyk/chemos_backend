package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// One lifting against a confirmed sale order, with its payment due / received details.
@Getter
@Setter
@Entity
@Table(name = "sale_lifting",
        indexes = @Index(name = "idx_sale_lifting_sale_id", columnList = "sale_id"))
public class SaleLifting {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sales sale;

    @Column(name = "lifting_date", nullable = false)
    private LocalDate liftingDate;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "do_no", length = 100)
    private String doNo;

    @Column(name = "pay_due_date")
    private LocalDate payDueDate;

    @Column(name = "amount_due_inr", precision = 18, scale = 2)
    private BigDecimal amountDueInr;

    @Column(name = "payment_received_date")
    private LocalDate paymentReceivedDate;

    @Column(name = "amount_received_inr", precision = 18, scale = 2)
    private BigDecimal amountReceivedInr;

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
