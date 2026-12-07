package bank.adapters.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

final class JdbcTransactions {
    private JdbcTransactions() {
    }

    static <T> T execute(DataSource dataSource, String failureMessage, Work<T> work) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new AccountStorageException(failureMessage, failure);
        }
    }

    @FunctionalInterface
    interface Work<T> {
        T execute(Connection connection) throws SQLException;
    }
}
