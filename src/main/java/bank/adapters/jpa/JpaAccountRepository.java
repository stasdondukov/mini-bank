package bank.adapters.jpa;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.TransactionType;
import bank.ports.AccountRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class JpaAccountRepository implements AccountRepository {
    private final EntityManagerFactory factory;

    public JpaAccountRepository(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    @Override
    public void create(BankAccount account) {
        AccountNumber number = accountNumber(account);
        try {
            write("Could not create account " + number.value(), manager -> {
                manager.persist(new JpaAccountEntity(account));
                return null;
            });
        } catch (IllegalStateException failure) {
            if (isDuplicate(failure)) {
                throw new IllegalStateException("Account number already exists: " + number.value(), failure);
            }
            throw failure;
        }
    }

    @Override
    public boolean createIfAbsent(BankAccount account) {
        try {
            create(account);
            return true;
        } catch (IllegalStateException failure) {
            if (isDuplicate(failure)) {
                return false;
            }
            throw failure;
        }
    }

    @Override
    public void save(BankAccount account) {
        AccountNumber number = accountNumber(account);
        write("Could not save account " + number.value(), manager -> {
            Optional<JpaAccountEntity> stored = find(manager, number, LockModeType.PESSIMISTIC_WRITE);
            if (stored.isEmpty()) {
                manager.persist(new JpaAccountEntity(account));
            } else if (stored.get().isClosed()) {
                throw new IllegalStateException("Account is closed: " + number.value());
            } else {
                stored.get().updateFrom(account);
            }
            return null;
        });
    }

    @Override
    public Optional<BankAccount> findById(AccountNumber number) {
        if (number == null) {
            return Optional.empty();
        }
        return withManager("Could not find account " + number.value(), manager ->
            find(manager, number, LockModeType.NONE)
                .filter(account -> !account.isClosed())
                .map(JpaAccountEntity::toDomain));
    }

    @Override
    public List<BankAccount> findAll() {
        return withManager("Could not list accounts", manager -> manager.createQuery(
            "select a from JpaAccountEntity a where a.closed = false", JpaAccountEntity.class)
            .getResultList().stream().map(JpaAccountEntity::toDomain)
            .collect(Collectors.toCollection(ArrayList::new)));
    }

    @Override
    public boolean deleteById(AccountNumber number) {
        if (number == null) {
            return false;
        }
        return write("Could not close account " + number.value(), manager -> {
            Optional<JpaAccountEntity> stored = find(manager, number, LockModeType.PESSIMISTIC_WRITE)
                .filter(account -> !account.isClosed());
            stored.ifPresent(JpaAccountEntity::close);
            return stored.isPresent();
        });
    }

    @Override
    public void changeBalance(AccountNumber number, TransactionType type, BigDecimal amount,
                              BiConsumer<BankAccount, BigDecimal> operation) {
        if (type != TransactionType.DEPOSIT && type != TransactionType.WITHDRAWAL) {
            throw new IllegalArgumentException("Expected a deposit or withdrawal");
        }
        if (number == null) {
            throw new IllegalArgumentException("Account not found or closed: null");
        }
        write("Could not change account balance", manager -> {
            JpaAccountEntity stored = find(manager, number, LockModeType.PESSIMISTIC_WRITE)
                .filter(account -> !account.isClosed())
                .orElseThrow(() -> new IllegalArgumentException("Account not found or closed: " + number.value()));
            BankAccount account = stored.toDomain();
            operation.accept(account, amount);
            stored.changeBalance(account.getBalanceDecimal());
            manager.persist(new JpaTransactionEntity(stored, type, amount));
            return null;
        });
    }

    private Optional<JpaAccountEntity> find(EntityManager manager, AccountNumber number, LockModeType lock) {
        return manager.createQuery(
                "select a from JpaAccountEntity a where a.number = :number", JpaAccountEntity.class)
            .setParameter("number", number.value())
            .setLockMode(lock)
            .getResultList().stream().findFirst();
    }

    private <T> T withManager(String message, Function<EntityManager, T> action) {
        try (EntityManager manager = factory.createEntityManager()) {
            return action.apply(manager);
        } catch (PersistenceException failure) {
            throw new IllegalStateException(message, failure);
        }
    }

    private <T> T write(String message, Function<EntityManager, T> action) {
        return withManager(message, manager -> {
            EntityTransaction transaction = manager.getTransaction();
            transaction.begin();
            try {
                T result = action.apply(manager);
                transaction.commit();
                return result;
            } catch (RuntimeException | Error failure) {
                if (transaction.isActive()) {
                    try {
                        transaction.rollback();
                    } catch (RuntimeException rollbackFailure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                }
                throw failure;
            }
        });
    }

    private static AccountNumber accountNumber(BankAccount account) {
        if (account == null) {
            throw new IllegalArgumentException("Value must not be null");
        }
        if (account.getId() == null) {
            throw new IllegalArgumentException("Account number must not be null");
        }
        return account.getId();
    }

    private static boolean isDuplicate(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
