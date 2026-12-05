package bank.domain;

public class CreditAccount extends BankAccount {
    private final double creditLimit;

    public CreditAccount(AccountNumber number, String owner, double initialBalance, double creditLimit) {
        super(number, owner, initialBalance);
        this.creditLimit = creditLimit;
    }

    public CreditAccount(String number, String owner, double initialBalance, double creditLimit) {
        super(number, owner, initialBalance);
        this.creditLimit = creditLimit;
    }

    public static CreditAccount restore(AccountNumber number, String owner, double balance, double creditLimit) {
        if (!Double.isFinite(balance) || !Double.isFinite(creditLimit) || creditLimit < 0 || balance < -creditLimit) {
            throw new IllegalArgumentException("Invalid credit account balance or limit");
        }
        CreditAccount account = new CreditAccount(number, owner, 0, creditLimit);
        account.setBalance(balance);
        return account;
    }

    public double getCreditLimit() {
        return creditLimit;
    }

    @Override
    protected double getAvailableAmount() {
        return getBalance() + creditLimit;
    }
}
