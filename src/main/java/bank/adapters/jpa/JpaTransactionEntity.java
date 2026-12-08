package bank.adapters.jpa;

import bank.domain.Money;
import bank.domain.TransactionStatus;
import bank.domain.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "transactions")
class JpaTransactionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private JpaAccountEntity source;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private JpaAccountEntity destination;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 10)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransactionStatus status;

    protected JpaTransactionEntity() {
    }

    JpaTransactionEntity(JpaAccountEntity account, TransactionType type, BigDecimal amount) {
        if (type == TransactionType.DEPOSIT) {
            destination = account;
        } else {
            source = account;
        }
        this.type = type;
        this.amount = Money.requireCentPrecision(amount);
        status = TransactionStatus.SUCCESS;
    }
}
