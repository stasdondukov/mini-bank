package bank.application;

import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;
import bank.domain.DefaultAccountFactory;
import bank.domain.Money;
import bank.domain.TransactionType;
import bank.ports.AccountRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public class AccountService {
    private static final Comparator<BankAccount> BY_NUMBER = Comparator.comparing(
        BankAccount::getId,
        Comparator.nullsLast(Comparator.comparing(AccountNumber::value))
    );

    private final AccountRepository accounts;
    private final DefaultAccountFactory factory;
    private long nextAccountNumber = 1;

    public AccountService(AccountRepository accounts) {
        this(accounts, new DefaultAccountFactory());
    }

    public AccountService(AccountRepository accounts, DefaultAccountFactory factory) {
        this.accounts = accounts;
        this.factory = factory;
    }

    public synchronized BankAccount createAccount(AccountType type, String owner, BigDecimal initialBalance) {
        AccountNumber number;
        do {
            if (nextAccountNumber > 9_999_999_999L) {
                throw new IllegalStateException("No account numbers available");
            }
            number = new AccountNumber(String.format(Locale.ROOT, "%010d", nextAccountNumber++));
        } while (accounts.findById(number).isPresent());

        BankAccount account = factory.create(type, number, owner, initialBalance);
        open(account);
        return account;
    }

    public synchronized void open(BankAccount account) {
        if (account == null) {
            throw new IllegalArgumentException("Account must not be null");
        }
        accounts.create(account);
    }

    public Optional<BankAccount> find(AccountNumber number) {
        return accounts.findById(number);
    }

    public void deposit(AccountNumber number, double amount) {
        deposit(number, decimalAmount(amount));
    }

    public void deposit(AccountNumber number, BigDecimal amount) {
        changeBalance(number, TransactionType.DEPOSIT, amount, BankAccount::deposit);
    }

    public void withdraw(AccountNumber number, double amount) {
        withdraw(number, decimalAmount(amount));
    }

    public void withdraw(AccountNumber number, BigDecimal amount) {
        changeBalance(number, TransactionType.WITHDRAWAL, amount, BankAccount::withdraw);
    }

    private static BigDecimal decimalAmount(double amount) {
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("Amount must be finite");
        }
        return BigDecimal.valueOf(amount);
    }

    private void changeBalance(AccountNumber number, TransactionType type, BigDecimal amount,
                               BiConsumer<BankAccount, BigDecimal> operation) {
        Money.requireCentPrecision(amount);
        accounts.changeBalance(number, type, amount, operation);
    }

    public boolean close(AccountNumber number) {
        return accounts.deleteById(number);
    }

    public List<BankAccount> findAccounts(Predicate<? super BankAccount> condition) {
        return CollectionFunctions.filter(accounts.findAll(), condition);
    }

    public List<BankAccount> findRichAccounts(double minBalance) {
        return accounts.findAll().stream()
            .filter(account -> account.getBalance() >= minBalance)
            .toList();
    }

    public Optional<BankAccount> findFirstRichAccount(double minBalance) {
        return accounts.findAll().stream()
            .filter(account -> account.getBalance() >= minBalance)
            .findFirst();
    }

    public List<BankAccount> findDebitAccounts() {
        return accounts.findAll().stream()
            .filter(DebitAccount.class::isInstance)
            .toList();
    }

    public List<BankAccount> findAccountsByOwner(String owner) {
        return accounts.findAll().stream()
            .filter(account -> Objects.equals(account.getOwner(), owner))
            .toList();
    }

    public List<BankAccount> sortedAccounts(Comparator<? super BankAccount> comparator) {
        List<BankAccount> result = new ArrayList<>(accounts.findAll());
        result.sort(comparator);
        return result;
    }

    public List<BankAccount> richestFirst() {
        return accounts.findAll().stream()
            .sorted(Comparator.comparingDouble(BankAccount::getBalance).reversed())
            .toList();
    }

    public List<BankAccount> sortedByNumber() {
        return accounts.findAll().stream()
            .sorted(BY_NUMBER)
            .toList();
    }

    public List<BankAccount> sortedByTypeThenBalance() {
        Comparator<BankAccount> byTypeThenBalance = Comparator
            .comparing((BankAccount account) -> account.getClass().getSimpleName())
            .thenComparingDouble(BankAccount::getBalance);
        return accounts.findAll().stream()
            .sorted(byTypeThenBalance)
            .toList();
    }

    public List<BankAccount> sortedByOwnerThenNumber() {
        Comparator<BankAccount> byOwnerThenNumber = Comparator
            .comparing(BankAccount::getOwner, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(BY_NUMBER);
        return accounts.findAll().stream()
            .sorted(byOwnerThenNumber)
            .toList();
    }
}
