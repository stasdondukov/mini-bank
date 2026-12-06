package bank.domain;

import java.math.BigDecimal;

public final class DefaultAccountFactory implements AccountFactory {
    private static final long DEFAULT_MINIMUM_BALANCE = 1000;
    private static final long DEFAULT_CREDIT_LIMIT = 50_000;

    @Override
    public BankAccount create(AccountType type, AccountNumber number, String owner, double initialBalance) {
        return switch (type) {
            case DEBIT -> new DebitAccount(number, owner, initialBalance);
            case SAVINGS -> new SavingsAccount(number, owner, initialBalance, DEFAULT_MINIMUM_BALANCE);
            case CREDIT -> new CreditAccount(number, owner, initialBalance, DEFAULT_CREDIT_LIMIT);
        };
    }

    public BankAccount create(AccountType type, AccountNumber number, String owner, BigDecimal initialBalance) {
        return switch (type) {
            case DEBIT -> new DebitAccount(number, owner, initialBalance);
            case SAVINGS -> new SavingsAccount(number, owner, initialBalance, BigDecimal.valueOf(DEFAULT_MINIMUM_BALANCE));
            case CREDIT -> new CreditAccount(number, owner, initialBalance, BigDecimal.valueOf(DEFAULT_CREDIT_LIMIT));
        };
    }
}
