package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// Step 3: a payment received against a confirmed sale. All business fields are optional.
@Getter
@Setter
@Entity
@Table(name = "sale_payment_receipt",
        indexes = @Index(name = "idx_sale_payment_receipt_sale_id", columnList = "sale_id"))
public class SalePaymentReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sales sale;

    @Column(name = "amount_received_inr", precision = 18, scale = 2)
    private BigDecimal amountReceivedInr;

    @Column(name = "received_date")
    private LocalDate receivedDate;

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
