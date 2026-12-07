package bank.adapters.jdbc;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.Money;
import bank.ports.TransferUnitOfWork;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.BiConsumer;

public final class JdbcTransferUnitOfWork implements TransferUnitOfWork {
    private static final String LOCK_ACCOUNT = JdbcAccountRepository.SELECT_OPEN + "AND account_number = ? FOR UPDATE";
    private static final String UPDATE_BALANCE = "UPDATE accounts SET balance = ? WHERE account_number = ? AND NOT closed";

    private final DataSource dataSource;
    private final Runnable afterDebit;

    public JdbcTransferUnitOfWork(DataSource dataSource) {
        this(dataSource, () -> {});
    }

    public JdbcTransferUnitOfWork(DataSource dataSource, Runnable afterDebit) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.afterDebit = Objects.requireNonNull(afterDebit);
    }

    @Override
    public void execute(AccountNumber from, AccountNumber to, BiConsumer<BankAccount, BankAccount> changeBalances) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                updateBalances(connection, from, to, changeBalances);
                connection.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new AccountStorageException("Could not complete transfer", failure);
        }
    }

    private void updateBalances(Connection connection, AccountNumber from, AccountNumber to,
                                BiConsumer<BankAccount, BankAccount> changeBalances) throws SQLException {
        boolean sourceFirst = from.value().compareTo(to.value()) < 0;
        BankAccount first;
        BankAccount second;
        try (PreparedStatement query = connection.prepareStatement(LOCK_ACCOUNT)) {
            first = lockAccount(query, sourceFirst ? from : to);
            second = lockAccount(query, sourceFirst ? to : from);
        }
        BankAccount source = sourceFirst ? first : second;
        BankAccount destination = sourceFirst ? second : first;
        changeBalances.accept(source, destination);
        try (PreparedStatement update = connection.prepareStatement(UPDATE_BALANCE)) {
            saveBalance(update, source);
            afterDebit.run();
            saveBalance(update, destination);
        }
    }

    private BankAccount lockAccount(PreparedStatement query, AccountNumber number) throws SQLException {
        query.setString(1, number.value());
        try (var result = query.executeQuery()) {
            if (!result.next()) {
                throw new IllegalArgumentException("Account not found or closed: " + number.value());
            }
            return JdbcAccountRepository.readAccount(result);
        }
    }

    private void saveBalance(PreparedStatement update, BankAccount account) throws SQLException {
        update.setBigDecimal(1, Money.requireCentPrecision(account.getBalanceDecimal()));
        update.setString(2, account.getNumber().value());
        if (update.executeUpdate() != 1) {
            throw new AccountStorageException("Could not update account " + account.getNumber().value());
        }
    }
}
