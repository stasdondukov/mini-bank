package bank.domain;

import java.math.BigDecimal;

public class DebitAccount extends BankAccount {

    public DebitAccount(AccountNumber number, String owner, double initialBalance) {
        super(number, owner, initialBalance);
    }

    public DebitAccount(String number, String owner, double initialBalance) {
        super(number, owner, initialBalance);
    }

    public DebitAccount(AccountNumber number, String owner, BigDecimal initialBalance) {
        super(number, owner, initialBalance);
    }

    @Override
    protected BigDecimal getAvailableAmount() {
        return getBalanceDecimal();
    }
}
