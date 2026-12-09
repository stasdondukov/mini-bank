package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jpa.JpaAccountRepository;
import bank.adapters.jpa.JpaPersistence;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;
import bank.domain.SavingsAccount;
import bank.ports.AccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class PersistentAccountRepositoryTest extends PostgresIntegrationTest {
    private static final AccountNumber NUMBER = new AccountNumber("0000000001");

    @ParameterizedTest
    @EnumSource(Storage.class)
    void implementsCrudAcrossRepositoryInstances(Storage storage) throws SQLException {
        withRepository(storage, repository -> {
            assertTrue(repository.findById(NUMBER).isEmpty());
            repository.create(new SavingsAccount(NUMBER, "Ivan", 15, 1.25));
            var duplicate = assertThrows(RuntimeException.class,
                () -> repository.create(new DebitAccount(NUMBER, "Duplicate", 1)));
            assertTrue(duplicate.getMessage().contains("Account number already exists"));
        });
        withRepository(storage, repository -> {
            var account = assertInstanceOf(SavingsAccount.class, repository.findById(NUMBER).orElseThrow());
            assertEquals("Ivan", account.getOwner());
            assertEquals(new BigDecimal("15.00"), account.getBalanceDecimal());
            assertEquals(new BigDecimal("1.25"), account.getMinimumBalanceDecimal());
            assertEquals(List.of(NUMBER), repository.findAll().stream().map(BankAccount::getId).toList());
            repository.save(new SavingsAccount(NUMBER, "Olga", 25.50, 1.25));
        });
        withRepository(storage, repository -> {
            var updated = repository.findById(NUMBER).orElseThrow();
            assertEquals("Olga", updated.getOwner());
            assertEquals(new BigDecimal("25.50"), updated.getBalanceDecimal());
            assertTrue(repository.deleteById(NUMBER));
        });
        withRepository(storage, repository -> {
            assertTrue(repository.findById(NUMBER).isEmpty());
            assertTrue(repository.findAll().isEmpty());
            assertFalse(repository.deleteById(NUMBER));
        });
        try (var connection = scoped.getConnection(); var query = connection.prepareStatement(
            "SELECT balance, closed FROM accounts WHERE account_number = ?"
        )) {
            query.setString(1, NUMBER.value());
            try (var row = query.executeQuery()) {
                assertTrue(row.next());
                assertTrue(row.getBoolean("closed"));
                assertEquals(new BigDecimal("25.50"), row.getBigDecimal("balance"));
                assertFalse(row.next());
            }
        }
    }

    @Test
    void postgresEnforcesUniqueNumberBalanceAndHistoryReferences() throws SQLException {
        new JdbcAccountRepository(scoped).create(new DebitAccount(NUMBER, "Ivan", 10));

        assertSqlState("23505", """
            INSERT INTO accounts (account_number, owner, account_type, balance)
            VALUES ('0000000001', 'Duplicate', 'DEBIT', 1)
            """);
        assertSqlState("23514", """
            INSERT INTO accounts (account_number, owner, account_type, balance)
            VALUES ('0000000002', 'Invalid', 'DEBIT', -0.01)
            """);
        assertSqlState("23503", """
            INSERT INTO transactions (destination_account_id, amount, transaction_type, status)
            VALUES (-1, 1, 'DEPOSIT', 'SUCCESS')
            """);
        assertSqlState("23514", """
            INSERT INTO transactions (destination_account_id, amount, transaction_type, status)
            SELECT id, 0, 'DEPOSIT', 'SUCCESS' FROM accounts WHERE account_number = '0000000001'
            """);
    }

    private void withRepository(Storage storage, Consumer<AccountRepository> check) {
        switch (storage) {
            case JDBC -> check.accept(new JdbcAccountRepository(scoped));
            case JPA -> {
                try (var factory = JpaPersistence.open(scoped)) {
                    check.accept(new JpaAccountRepository(factory));
                }
            }
        }
    }

    private void assertSqlState(String expected, String sql) throws SQLException {
        try (var connection = scoped.getConnection(); var statement = connection.createStatement()) {
            var error = assertThrows(SQLException.class, () -> statement.executeUpdate(sql));
            assertEquals(expected, error.getSQLState());
        }
    }

    private enum Storage {
        JDBC,
        JPA
    }
}
