package bank.domain;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.Objects;

public abstract class BankAccount implements Identifiable<AccountNumber> {
    private static final Comparator<BankAccount> LOCK_ORDER = Comparator
        .comparing((BankAccount account) -> account.number,
            Comparator.nullsLast(Comparator.comparing(AccountNumber::value)))
        .thenComparingInt(System::identityHashCode);
    private static final Object EQUAL_ORDER_LOCK = new Object();
    private final AccountNumber number;
    private final String owner;
    private Number balance;

    protected BankAccount(AccountNumber number, String owner, double initialBalance) {
        this(number, owner, initialBalanceValue(initialBalance));
    }

    protected BankAccount(AccountNumber number, String owner, BigDecimal initialBalance) {
        this(number, owner, (Number) initialBalance);
    }

    private BankAccount(AccountNumber number, String owner, Number initialBalance) {
        if (initialBalance instanceof BigDecimal decimal ? decimal.signum() < 0 : initialBalance.doubleValue() < 0) {
            throw new IllegalArgumentException("Начальный баланс не может быть отрицательным");
        }
        this.number = number;
        this.owner = owner;
        this.balance = initialBalance;
    }

    protected BankAccount(String number, String owner, double initialBalance) {
        this(new AccountNumber(number), owner, initialBalance);
    }

    private static Number initialBalanceValue(double amount) {
        if (!Double.isFinite(amount) || Double.compare(amount, -0.0) == 0) {
            return amount;
        }
        return BigDecimal.valueOf(amount);
    }

    public synchronized void deposit(double amount) {
        deposit(BigDecimal.valueOf(amount));
    }

    public synchronized void deposit(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new InvalidAmountException("Amount must be positive");
        }
        balance = getBalanceDecimal().add(amount);
    }

    public synchronized void withdraw(double amount) {
        withdraw(BigDecimal.valueOf(amount));
    }

    public synchronized void withdraw(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        if (amount.compareTo(getAvailableAmount()) > 0) {
            throw new InsufficientFundsException("Insufficient funds");
        }
        balance = getBalanceDecimal().subtract(amount);
    }

    public void transferTo(BankAccount destination, double amount, double commission) {
        transferWithLocks(destination, () -> {
            withdraw(amount + commission);
            destination.deposit(amount);
        });
    }

    public void transferTo(BankAccount destination, BigDecimal amount, BigDecimal commission) {
        transferWithLocks(destination, () -> {
            withdraw(amount.add(commission));
            destination.deposit(amount);
        });
    }

    private void transferWithLocks(BankAccount destination, Runnable operation) {
        Objects.requireNonNull(destination);
        int order = LOCK_ORDER.compare(this, destination);

        if (order == 0 && this != destination) {
            synchronized (EQUAL_ORDER_LOCK) {
                transferWithLocks(destination, operation, true);
            }
        } else {
            transferWithLocks(destination, operation, order <= 0);
        }
    }

    private void transferWithLocks(BankAccount destination, Runnable operation, boolean sourceFirst) {
        BankAccount first = sourceFirst ? this : destination;
        BankAccount second = sourceFirst ? destination : this;
        synchronized (first) {
            synchronized (second) {
                transferLocked(destination, operation);
            }
        }
    }

    private void transferLocked(BankAccount destination, Runnable operation) {
        Number sourceBalance = balance;
        Number destinationBalance = destination.balance;
        try {
            operation.run();
        } catch (RuntimeException exception) {
            balance = sourceBalance;
            destination.balance = destinationBalance;
            throw exception;
        }
    }

    protected abstract BigDecimal getAvailableAmount();

    public synchronized double getBalance() {
        return balance.doubleValue();
    }

    public synchronized BigDecimal getBalanceDecimal() {
        return balance instanceof BigDecimal decimal ? decimal : BigDecimal.valueOf(balance.doubleValue());
    }

    protected synchronized void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public AccountNumber getNumber() {
        return number;
    }

    public String getOwner() {
        return owner;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BankAccount other)) return false;
        return number.equals(other.number);
    }

    @Override
    public int hashCode() {
        return number.hashCode();
    }

    @Override
    public synchronized String toString() {
        String balanceText = balance instanceof BigDecimal decimal ? decimal.toPlainString() : balance.toString();
        return getClass().getSimpleName() + "{" +
                "number='" + number.value() + '\'' +
                ", owner='" + owner + '\'' +
                ", balance=" + balanceText +
                '}';
    }

    @Override
    public AccountNumber getId() {
        return number;
    }
}
