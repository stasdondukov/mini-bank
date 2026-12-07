package bank.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record Transaction(
    Long id,
    TransactionType type,
    AccountNumber account,
    AccountNumber destination,
    BigDecimal amountDecimal,
    TransactionStatus status,
    Instant createdAt) implements Identifiable<Long> {

    public Transaction(Long id, TransactionType type, AccountNumber account, double amount, TransactionStatus status) {
        this(id, type, account, null, amount, status);
    }

    public Transaction(Long id, TransactionType type, AccountNumber account, AccountNumber destination,
                       double amount, TransactionStatus status) {
        this(id, type, account, destination, BigDecimal.valueOf(amount), status, null);
    }

    public double amount() {
        return amountDecimal.doubleValue();
    }

    public AccountNumber source() {
        return type == TransactionType.DEPOSIT ? null : account;
    }

    public AccountNumber recipient() {
        return switch (type) {
            case DEPOSIT -> account;
            case TRANSFER -> destination;
            case WITHDRAWAL -> null;
        };
    }

    @Override
    public Long getId() {
        return id;
    }
}
