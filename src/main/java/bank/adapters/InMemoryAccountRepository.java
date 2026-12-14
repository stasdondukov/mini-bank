package bank.adapters;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.ports.AccountRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class InMemoryAccountRepository implements AccountRepository {
    private final Map<AccountNumber, BankAccount> data = new HashMap<>();

    @Override
    public synchronized Optional<BankAccount> findById(AccountNumber number) {
        return Optional.ofNullable(data.get(number));
    }

    @Override
    public synchronized boolean createIfAbsent(BankAccount account) {
        if (data.containsKey(account.getId())) {
            return false;
        }
        save(account);
        return true;
    }

    @Override
    public synchronized void save(BankAccount account) {
        if (account == null) {
            throw new IllegalArgumentException("Value must not be null");
        }
        data.put(account.getId(), account);
    }

    @Override
    public synchronized boolean deleteById(AccountNumber number) {
        return data.remove(number) != null;
    }

    @Override
    public synchronized List<BankAccount> findAll() {
        return new ArrayList<>(data.values());
    }
}
