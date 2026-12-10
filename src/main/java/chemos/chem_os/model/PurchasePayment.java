package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// Part 2: an amount paid (received date = payment date) with its due date.
@Getter
@Setter
@Entity
@Table(name = "purchase_payment",
        indexes = @Index(name = "idx_purchase_payment_purchase_id", columnList = "purchase_id"))
public class PurchasePayment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false)
    private Purchase purchase;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(name = "pay_due_date", nullable = false)
    private LocalDate payDueDate;

    @Column(name = "amount_inr", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountInr;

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
