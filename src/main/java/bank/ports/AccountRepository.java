package bank.ports;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;

public interface AccountRepository extends AccountLookup, AccountListing {
    default void create(BankAccount account) {
        save(account);
    }

    void save(BankAccount account);

    boolean deleteById(AccountNumber number);
}
