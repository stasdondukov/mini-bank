package bank.ports;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.TransactionType;

import java.math.BigDecimal;
import java.util.function.BiConsumer;

public interface AccountRepository extends AccountLookup, AccountListing {
    default void create(BankAccount account) {
        save(account);
    }

    default boolean createIfAbsent(BankAccount account) {
        if (findById(account.getId()).isPresent()) {
            return false;
        }
        create(account);
        return true;
    }

    void save(BankAccount account);

    boolean deleteById(AccountNumber number);

    default void changeBalance(AccountNumber number, TransactionType type, BigDecimal amount,
                               BiConsumer<BankAccount, BigDecimal> operation) {
        BankAccount account = findById(number)
            .orElseThrow(() -> new IllegalArgumentException("Account not found or closed: " + number));
        operation.accept(account, amount);
        save(account);
    }
}
