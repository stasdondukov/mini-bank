package bank.adapters.jdbc;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.Transaction;
import bank.domain.TransactionType;
import bank.ports.TransferUnitOfWork;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.BiConsumer;

public final class JdbcTransferUnitOfWork implements TransferUnitOfWork {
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
    public Transaction execute(AccountNumber from, AccountNumber to, BigDecimal amount,
                               BiConsumer<BankAccount, BankAccount> changeBalances) {
        return JdbcTransactions.execute(dataSource, "Could not complete transfer", connection -> {
            updateBalances(connection, from, to, changeBalances);
            return JdbcTransactionJournal.addSuccess(connection, TransactionType.TRANSFER, from, to, amount);
        });
    }

    private void updateBalances(Connection connection, AccountNumber from, AccountNumber to,
                                BiConsumer<BankAccount, BankAccount> changeBalances) throws SQLException {
        boolean sourceFirst = from.value().compareTo(to.value()) < 0;
        BankAccount first;
        BankAccount second;
        try (PreparedStatement query = connection.prepareStatement(JdbcAccountRepository.LOCK_ACCOUNT)) {
            first = JdbcAccountRepository.lockAccount(query, sourceFirst ? from : to);
            second = JdbcAccountRepository.lockAccount(query, sourceFirst ? to : from);
        }
        BankAccount source = sourceFirst ? first : second;
        BankAccount destination = sourceFirst ? second : first;
        changeBalances.accept(source, destination);
        try (PreparedStatement update = connection.prepareStatement(JdbcAccountRepository.UPDATE_BALANCE)) {
            JdbcAccountRepository.saveBalance(update, source);
            afterDebit.run();
            JdbcAccountRepository.saveBalance(update, destination);
        }
    }
}
