package bank.application;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;
import bank.domain.Money;
import bank.ports.AccountRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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

    public AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public void open(BankAccount account) {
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
        changeBalance(number, amount, BankAccount::deposit);
    }

    public void withdraw(AccountNumber number, double amount) {
        withdraw(number, decimalAmount(amount));
    }

    public void withdraw(AccountNumber number, BigDecimal amount) {
        changeBalance(number, amount, BankAccount::withdraw);
    }

    private static BigDecimal decimalAmount(double amount) {
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("Amount must be finite");
        }
        return BigDecimal.valueOf(amount);
    }

    private void changeBalance(AccountNumber number, BigDecimal amount, BiConsumer<BankAccount, BigDecimal> operation) {
        Money.requireCentPrecision(amount);
        BankAccount account = find(number)
            .orElseThrow(() -> new IllegalArgumentException("Account not found or closed: " + number));
        operation.accept(account, amount);
        accounts.save(account);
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
