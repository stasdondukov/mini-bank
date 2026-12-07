package bank.adapters.jdbc;

import bank.domain.AccountNumber;
import bank.domain.Money;
import bank.domain.Transaction;
import bank.domain.TransactionStatus;
import bank.domain.TransactionType;
import bank.ports.TransactionHistory;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public final class JdbcTransactionJournal implements TransactionHistory {
    private static final String INSERT = """
        INSERT INTO transactions (source_account_id, destination_account_id, amount, transaction_type, status)
        VALUES ((SELECT id FROM accounts WHERE account_number = ?),
                (SELECT id FROM accounts WHERE account_number = ?), ?, ?, 'SUCCESS')
        RETURNING id, amount, created_at
        """;
    private static final String SELECT = """
        SELECT t.id, t.transaction_type, t.amount, t.status, t.created_at,
               source.account_number AS source_number, destination.account_number AS destination_number
        FROM transactions t
        LEFT JOIN accounts source ON source.id = t.source_account_id
        LEFT JOIN accounts destination ON destination.id = t.destination_account_id
        """;
    private static final String BY_ACCOUNT = """
        WHERE t.source_account_id = (SELECT id FROM accounts WHERE account_number = ?)
           OR t.destination_account_id = (SELECT id FROM accounts WHERE account_number = ?)
        """;
    private static final String ORDER = "ORDER BY t.id";

    private final DataSource dataSource;

    public JdbcTransactionJournal(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    static Transaction addSuccess(Connection connection, TransactionType type, AccountNumber source,
                                  AccountNumber destination, BigDecimal amount) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, source == null ? null : source.value());
            statement.setString(2, destination == null ? null : destination.value());
            statement.setBigDecimal(3, Money.requireCentPrecision(amount));
            statement.setString(4, type.name());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Transaction journal did not return a record");
                }
                return toTransaction(result, type, TransactionStatus.SUCCESS, source, destination);
            }
        }
    }

    @Override
    public List<Transaction> findAll() {
        return find(SELECT + ORDER, null);
    }

    @Override
    public List<Transaction> findByAccount(AccountNumber number) {
        return number == null ? List.of() : find(SELECT + BY_ACCOUNT + ORDER, number);
    }

    private List<Transaction> find(String sql, AccountNumber number) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (number != null) {
                statement.setString(1, number.value());
                statement.setString(2, number.value());
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Transaction> transactions = new ArrayList<>();
                while (rows.next()) {
                    transactions.add(toTransaction(
                        rows,
                        TransactionType.valueOf(rows.getString("transaction_type")),
                        TransactionStatus.valueOf(rows.getString("status")),
                        accountNumber(rows.getString("source_number")),
                        accountNumber(rows.getString("destination_number"))
                    ));
                }
                return transactions;
            }
        } catch (SQLException failure) {
            throw new AccountStorageException("Could not read transaction history", failure);
        }
    }

    private static Transaction toTransaction(ResultSet row, TransactionType type, TransactionStatus status,
                                             AccountNumber source, AccountNumber destination) throws SQLException {
        return new Transaction(
            row.getLong("id"), type, type == TransactionType.DEPOSIT ? destination : source,
            type == TransactionType.TRANSFER ? destination : null, row.getBigDecimal("amount"), status,
            row.getObject("created_at", OffsetDateTime.class).toInstant()
        );
    }

    private static AccountNumber accountNumber(String value) {
        return value == null ? null : new AccountNumber(value);
    }
}
