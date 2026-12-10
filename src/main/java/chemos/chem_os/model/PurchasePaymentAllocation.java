package chemos.chem_os.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Entity
@Table(name = "purchase_payment_allocation",
        indexes = @Index(name = "idx_purchase_payment_allocation_receipt_id", columnList = "receipt_id"),
        uniqueConstraints = @UniqueConstraint(name = "uq_purchase_payment_allocation", columnNames = {"payment_id", "receipt_id"}))
public class PurchasePaymentAllocation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private PurchasePayment payment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receipt_id", nullable = false)
    private PurchaseReceipt receipt;

    @Column(name = "amount_inr", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountInr;
}
