package bank.domain;

import java.math.BigDecimal;

public class SavingsAccount extends BankAccount {
    private final BigDecimal minimumBalance;

    public SavingsAccount(AccountNumber number, String owner, double initialBalance, double minimumBalance) {
        super(number, owner, initialBalance);
        this.minimumBalance = BigDecimal.valueOf(minimumBalance);
    }

    public SavingsAccount(AccountNumber number, String owner, BigDecimal initialBalance, BigDecimal minimumBalance) {
        super(number, owner, initialBalance);
        this.minimumBalance = minimumBalance;
    }

    public SavingsAccount(String number, String owner, double initialBalance, double minimumBalance) {
        this(new AccountNumber(number), owner, initialBalance, minimumBalance);
    }

    public double getMinimumBalance() {
        return minimumBalance.doubleValue();
    }

    public BigDecimal getMinimumBalanceDecimal() {
        return minimumBalance;
    }

    @Override
    protected BigDecimal getAvailableAmount() {
        return getBalanceDecimal().subtract(minimumBalance);
    }
}
