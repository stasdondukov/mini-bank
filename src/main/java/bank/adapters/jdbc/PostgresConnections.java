package bank.adapters.jdbc;

import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;

public final class PostgresConnections {
    private PostgresConnections() {
    }

    public static DataSource fromEnvironment() {
        String password = System.getenv("BANK_DB_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("BANK_DB_PASSWORD must be set");
        }

        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(System.getenv().getOrDefault("BANK_DB_URL", "jdbc:postgresql://127.0.0.1:55432/bank"));
        dataSource.setUser(System.getenv().getOrDefault("BANK_DB_USER", "bank"));
        dataSource.setPassword(password);
        dataSource.setConnectTimeout(3);
        return dataSource;
    }
}
