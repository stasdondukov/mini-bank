package bank;

import bank.adapters.jdbc.PostgresConnections;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class PostgresCheck {
    public static void main(String[] args) {
        try (Connection connection = PostgresConnections.fromEnvironment().getConnection();
             PreparedStatement query = connection.prepareStatement("SELECT 1")) {
            query.setQueryTimeout(3);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next() || result.getInt(1) != 1) {
                    throw new IllegalStateException("Unexpected result from SELECT 1");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("PostgreSQL check failed", e);
        }
        System.out.println("PostgreSQL OK (SELECT 1 = 1)");
    }
}
