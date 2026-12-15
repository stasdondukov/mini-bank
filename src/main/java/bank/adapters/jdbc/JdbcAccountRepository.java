package bank.adapters.jdbc;

import bank.domain.AccountNotFoundException;
import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.CreditAccount;
import bank.domain.DebitAccount;
import bank.domain.Money;
import bank.domain.SavingsAccount;
import bank.domain.TransactionType;
import bank.ports.AccountRepository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

public final class JdbcAccountRepository implements AccountRepository {
    private static final String SELECT_OPEN = """
        SELECT account_number, owner, account_type, balance, minimum_balance, credit_limit
        FROM accounts WHERE NOT closed
        """;
    static final String LOCK_ACCOUNT = SELECT_OPEN + "AND account_number = ? FOR UPDATE";
    static final String UPDATE_BALANCE = "UPDATE accounts SET balance = ? WHERE account_number = ? AND NOT closed";
    private static final String INSERT = """
        INSERT INTO accounts (account_number, owner, account_type, balance, minimum_balance, credit_limit)
        VALUES (?, ?, ?, ?, ?, ?)
        """;
    private static final String INSERT_IF_ABSENT = INSERT + "ON CONFLICT (account_number) DO NOTHING";
    private static final String UPSERT = INSERT + """
        ON CONFLICT (account_number) DO UPDATE SET
            owner = EXCLUDED.owner, account_type = EXCLUDED.account_type, balance = EXCLUDED.balance,
            minimum_balance = EXCLUDED.minimum_balance, credit_limit = EXCLUDED.credit_limit
        WHERE NOT accounts.closed
        """;
    private static final String CLOSE = "UPDATE accounts SET closed = TRUE WHERE account_number = ? AND NOT closed";

    private final DataSource dataSource;

    public JdbcAccountRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void create(BankAccount account) {
        requireWrite(account, INSERT);
    }

    @Override
    public boolean createIfAbsent(BankAccount account) {
        return write(account, INSERT_IF_ABSENT);
    }

    @Override
    public void save(BankAccount account) {
        requireWrite(account, UPSERT);
    }

    @Override
    public Optional<BankAccount> findById(AccountNumber number) {
        if (number == null) {
            return Optional.empty();
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(SELECT_OPEN + "AND account_number = ?")) {
            query.setString(1, number.value());
            try (ResultSet result = query.executeQuery()) {
                return result.next() ? Optional.of(readAccount(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new AccountStorageException("Could not find account " + number.value(), e);
        }
    }

    @Override
    public List<BankAccount> findAll() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(SELECT_OPEN);
             ResultSet result = query.executeQuery()) {
            List<BankAccount> accounts = new ArrayList<>();
            while (result.next()) {
                accounts.add(readAccount(result));
            }
            return accounts;
        } catch (SQLException e) {
            throw new AccountStorageException("Could not list accounts", e);
        }
    }

    @Override
    public boolean deleteById(AccountNumber number) {
        if (number == null) {
            return false;
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(CLOSE)) {
            query.setString(1, number.value());
            return query.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new AccountStorageException("Could not close account " + number.value(), e);
        }
    }

    @Override
    public void changeBalance(AccountNumber number, TransactionType type, BigDecimal amount,
                              BiConsumer<BankAccount, BigDecimal> operation) {
        if (type != TransactionType.DEPOSIT && type != TransactionType.WITHDRAWAL) {
            throw new IllegalArgumentException("Expected a deposit or withdrawal");
        }
        JdbcTransactions.execute(dataSource, "Could not change account balance", connection -> {
            BankAccount account;
            try (PreparedStatement query = connection.prepareStatement(LOCK_ACCOUNT)) {
                account = lockAccount(query, number);
            }
            operation.accept(account, amount);
            try (PreparedStatement update = connection.prepareStatement(UPDATE_BALANCE)) {
                saveBalance(update, account);
            }
            AccountNumber source = type == TransactionType.WITHDRAWAL ? number : null;
            AccountNumber destination = type == TransactionType.DEPOSIT ? number : null;
            JdbcTransactionJournal.addSuccess(connection, type, source, destination, amount);
            return null;
        });
    }

    static BankAccount lockAccount(PreparedStatement query, AccountNumber number) throws SQLException {
        if (number == null) {
            throw new AccountNotFoundException("Account not found or closed: null");
        }
        query.setString(1, number.value());
        try (ResultSet result = query.executeQuery()) {
            if (!result.next()) {
                throw new AccountNotFoundException("Account not found or closed: " + number.value());
            }
            return readAccount(result);
        }
    }

    static void saveBalance(PreparedStatement update, BankAccount account) throws SQLException {
        update.setBigDecimal(1, Money.requireCentPrecision(account.getBalanceDecimal()));
        update.setString(2, account.getNumber().value());
        if (update.executeUpdate() != 1) {
            throw new AccountStorageException("Could not update account " + account.getNumber().value());
        }
    }

    private void requireWrite(BankAccount account, String sql) {
        if (!write(account, sql)) {
            throw new AccountStorageException("Account is closed: " + account.getId().value());
        }
    }

    private boolean write(BankAccount account, String sql) {
        if (account == null) {
            throw new IllegalArgumentException("Value must not be null");
        }
        AccountNumber accountNumber = account.getId();
        if (accountNumber == null) {
            throw new IllegalArgumentException("Account number must not be null");
        }
        String number = accountNumber.value();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement query = connection.prepareStatement(sql)) {
            query.setString(1, number);
            query.setString(2, account.getOwner());
            query.setBigDecimal(4, Money.requireCentPrecision(account.getBalanceDecimal()));
            query.setNull(5, Types.NUMERIC);
            query.setNull(6, Types.NUMERIC);
            switch (account) {
                case DebitAccount debit -> query.setString(3, AccountType.DEBIT.name());
                case SavingsAccount savings -> {
                    query.setString(3, AccountType.SAVINGS.name());
                    query.setBigDecimal(5, Money.requireCentPrecision(savings.getMinimumBalanceDecimal()));
                }
                case CreditAccount credit -> {
                    query.setString(3, AccountType.CREDIT.name());
                    query.setBigDecimal(6, Money.requireCentPrecision(credit.getCreditLimitDecimal()));
                }
                default -> throw new IllegalArgumentException("Unsupported account type");
            }
            return query.executeUpdate() == 1;
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new AccountStorageException("Account number already exists: " + number, e);
            }
            throw new AccountStorageException("Could not save account " + number, e);
        }
    }

    private static BankAccount readAccount(ResultSet result) throws SQLException {
        AccountNumber number = new AccountNumber(result.getString("account_number"));
        String owner = result.getString("owner");
        BigDecimal balance = result.getBigDecimal("balance");
        return switch (AccountType.valueOf(result.getString("account_type"))) {
            case DEBIT -> new DebitAccount(number, owner, balance);
            case SAVINGS -> new SavingsAccount(number, owner, balance, result.getBigDecimal("minimum_balance"));
            case CREDIT -> CreditAccount.restore(number, owner, balance, result.getBigDecimal("credit_limit"));
        };
    }
}
