package bank.domain;

import java.math.BigDecimal;

public class CreditAccount extends BankAccount {
    private final BigDecimal creditLimit;

    public CreditAccount(AccountNumber number, String owner, double initialBalance, double creditLimit) {
        super(number, owner, initialBalance);
        this.creditLimit = BigDecimal.valueOf(creditLimit);
    }

    public CreditAccount(AccountNumber number, String owner, BigDecimal initialBalance, BigDecimal creditLimit) {
        super(number, owner, initialBalance);
        this.creditLimit = creditLimit;
    }

    public CreditAccount(String number, String owner, double initialBalance, double creditLimit) {
        this(new AccountNumber(number), owner, initialBalance, creditLimit);
    }

    public static CreditAccount restore(AccountNumber number, String owner, double balance, double creditLimit) {
        return restore(number, owner, BigDecimal.valueOf(balance), BigDecimal.valueOf(creditLimit));
    }

    public static CreditAccount restore(AccountNumber number, String owner, BigDecimal balance, BigDecimal creditLimit) {
        if (creditLimit.signum() < 0 || balance.compareTo(creditLimit.negate()) < 0) {
            throw new IllegalArgumentException("Invalid credit account balance or limit");
        }
        CreditAccount account = new CreditAccount(number, owner, BigDecimal.ZERO, creditLimit);
        account.setBalance(balance);
        return account;
    }

    public double getCreditLimit() {
        return creditLimit.doubleValue();
    }

    public BigDecimal getCreditLimitDecimal() {
        return creditLimit;
    }

    @Override
    protected BigDecimal getAvailableAmount() {
        return getBalanceDecimal().add(creditLimit);
    }
}
