package bank;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

abstract class PostgresIntegrationTest {
    protected DataSource scoped;
    private PGSimpleDataSource database;
    private String schema;

    @BeforeEach
    void createTestSchema() throws IOException, SQLException {
        database = testDataSource();
        String name = "bank_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = database.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + name);
            schema = name;
        }
        PGSimpleDataSource testSchema = testDataSource();
        testSchema.setCurrentSchema(schema);
        scoped = testSchema;
        try (var script = Objects.requireNonNull(getClass().getResourceAsStream("/db/schema.sql"));
             var connection = scoped.getConnection(); var statement = connection.createStatement()) {
            statement.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @AfterEach
    void dropTestSchema() throws SQLException {
        if (schema != null) {
            try (var connection = database.getConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static PGSimpleDataSource testDataSource() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(required("BANK_TEST_DB_URL"));
        dataSource.setUser(required("BANK_TEST_DB_USER"));
        dataSource.setPassword(required("BANK_TEST_DB_PASSWORD"));
        dataSource.setConnectTimeout(3);
        return dataSource;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be set for PostgreSQL integration tests");
        }
        return value;
    }
}
