package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.JdbcTransactionJournal;
import bank.adapters.jdbc.PostgresConnections;
import bank.adapters.jpa.JpaAccountRepository;
import bank.adapters.jpa.JpaPersistence;
import bank.application.AccountService;
import bank.domain.AccountNumber;
import bank.domain.CreditAccount;
import bank.domain.DebitAccount;
import bank.domain.InsufficientFundsException;
import bank.domain.SavingsAccount;
import bank.domain.Transaction;
import bank.domain.TransactionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class JpaAccountRepositoryTest {
    private static final AccountNumber A = new AccountNumber("0000000001");
    private static final AccountNumber B = new AccountNumber("0000000002");
    private static final AccountNumber C = new AccountNumber("0000000003");

    private String schema;
    private PGSimpleDataSource database;
    private PGSimpleDataSource scoped;

    @BeforeEach
    void setUp() throws Exception {
        database = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        scoped = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        schema = "stage7_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = database.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        scoped.setCurrentSchema(schema);
        try (var input = getClass().getResourceAsStream("/db/schema.sql");
             var connection = scoped.getConnection(); var statement = connection.createStatement()) {
            statement.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (schema != null) {
            try (var connection = database.getConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            }
        }
    }

    @Test
    void jpaAndJdbcShareAccountsBalancesAndHistory() {
        var jdbc = new JdbcAccountRepository(scoped);
        var journal = new JdbcTransactionJournal(scoped);
        jdbc.create(new CreditAccount(C, "Anna", 5, 10));
        try (var factory = JpaPersistence.open(scoped)) {
            var jpa = new JpaAccountRepository(factory);
            var accounts = new AccountService(jpa);
            accounts.open(new DebitAccount(A, "Ivan", new BigDecimal("100000000000000.01")));
            jpa.save(new SavingsAccount(B, "Petr", 1.20, 1.00));
            assertInstanceOf(DebitAccount.class, jdbc.findById(A).orElseThrow());
            assertInstanceOf(SavingsAccount.class, jdbc.findById(B).orElseThrow());
            assertInstanceOf(CreditAccount.class, accounts.find(C).orElseThrow());

            assertThrows(IllegalStateException.class, () -> jpa.create(new DebitAccount(A, "Duplicate", 0)));
            jpa.save(new SavingsAccount(B, "Olga", 1.20, 1.00));
            assertEquals("Olga", jdbc.findById(B).orElseThrow().getOwner());
            accounts.deposit(A, new BigDecimal("0.01"));
            accounts.withdraw(B, new BigDecimal("0.20"));
            accounts.withdraw(C, new BigDecimal("12.00"));
            assertThrows(InsufficientFundsException.class, () -> accounts.withdraw(C, 4.00));
            assertEquals(new BigDecimal("100000000000000.02"), jdbc.findById(A).orElseThrow().getBalanceDecimal());
            assertEquals(new BigDecimal("1.00"), jdbc.findById(B).orElseThrow().getBalanceDecimal());
            assertEquals(new BigDecimal("-7.00"), jdbc.findById(C).orElseThrow().getBalanceDecimal());

            var operations = journal.findAll();
            assertEquals(List.of(TransactionType.DEPOSIT, TransactionType.WITHDRAWAL, TransactionType.WITHDRAWAL),
                operations.stream().map(Transaction::type).toList());
            assertTrue(operations.stream().allMatch(operation -> operation.createdAt() != null));
            assertEquals(A, operations.getFirst().recipient());
            assertEquals(B, operations.get(1).source());
            assertTrue(jpa.deleteById(B));
            assertFalse(jpa.deleteById(B));
            assertTrue(jpa.findById(B).isEmpty());
            assertTrue(jdbc.findById(B).isEmpty());
            assertEquals(List.of(operations.get(1)), journal.findByAccount(B));
            assertThrows(IllegalStateException.class, () -> jpa.save(new SavingsAccount(B, "Petr", 20, 1)));
        }

        new AccountService(jdbc).deposit(C, new BigDecimal("0.01"));
        try (var factory = JpaPersistence.open(scoped)) {
            var restarted = new JpaAccountRepository(factory);
            assertEquals(new BigDecimal("100000000000000.02"),
                restarted.findById(A).orElseThrow().getBalanceDecimal());
            assertEquals(new BigDecimal("-6.99"), restarted.findById(C).orElseThrow().getBalanceDecimal());
            assertEquals(2, restarted.findAll().size());
        }
    }

    @Test
    void rollsBackTheJpaBalanceWhenJournalWritingFails() throws SQLException {
        var jdbc = new JdbcAccountRepository(scoped);
        jdbc.create(new DebitAccount(A, "Ivan", 100));
        try (var connection = scoped.getConnection(); var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE transactions ADD CONSTRAINT reject_jpa_journal CHECK (FALSE)");
        }
        try (var factory = JpaPersistence.open(scoped)) {
            var accounts = new AccountService(new JpaAccountRepository(factory));
            var failure = assertThrows(IllegalStateException.class, () -> accounts.deposit(A, 5));
            assertEquals("Could not change account balance", failure.getMessage());
            assertEquals(new BigDecimal("100.00"), jdbc.findById(A).orElseThrow().getBalanceDecimal());
            assertTrue(new JdbcTransactionJournal(scoped).findAll().isEmpty());
        }
    }
}
