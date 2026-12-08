package bank.adapters.jpa;

import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.CreditAccount;
import bank.domain.DebitAccount;
import bank.domain.Money;
import bank.domain.SavingsAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "accounts")
class JpaAccountEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, unique = true, length = 10)
    private String number;

    @Column(nullable = false, length = 200)
    private String owner;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 10)
    private AccountType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "minimum_balance", precision = 19, scale = 2)
    private BigDecimal minimumBalance;

    @Column(name = "credit_limit", precision = 19, scale = 2)
    private BigDecimal creditLimit;

    @Column(nullable = false)
    private boolean closed;

    protected JpaAccountEntity() {
    }

    JpaAccountEntity(BankAccount account) {
        number = account.getId().value();
        updateFrom(account);
    }

    void updateFrom(BankAccount account) {
        owner = account.getOwner();
        changeBalance(account.getBalanceDecimal());
        minimumBalance = null;
        creditLimit = null;
        switch (account) {
            case DebitAccount debit -> type = AccountType.DEBIT;
            case SavingsAccount savings -> {
                type = AccountType.SAVINGS;
                minimumBalance = Money.requireCentPrecision(savings.getMinimumBalanceDecimal());
            }
            case CreditAccount credit -> {
                type = AccountType.CREDIT;
                creditLimit = Money.requireCentPrecision(credit.getCreditLimitDecimal());
            }
            default -> throw new IllegalArgumentException("Unsupported account type");
        }
    }

    BankAccount toDomain() {
        AccountNumber accountNumber = new AccountNumber(number);
        return switch (type) {
            case DEBIT -> new DebitAccount(accountNumber, owner, balance);
            case SAVINGS -> new SavingsAccount(accountNumber, owner, balance, minimumBalance);
            case CREDIT -> CreditAccount.restore(accountNumber, owner, balance, creditLimit);
        };
    }

    void changeBalance(BigDecimal newBalance) {
        balance = Money.requireCentPrecision(newBalance);
    }

    boolean isClosed() {
        return closed;
    }

    void close() {
        closed = true;
    }
}
