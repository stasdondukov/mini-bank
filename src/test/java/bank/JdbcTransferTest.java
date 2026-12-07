package bank;

import bank.adapters.jdbc.AccountStorageException;
import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.JdbcTransferUnitOfWork;
import bank.adapters.jdbc.PostgresConnections;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferEventPublisher;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.domain.InsufficientFundsException;
import bank.domain.InvalidTransferException;
import bank.domain.NoCommission;
import bank.domain.PercentCommission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class JdbcTransferTest {
    private static final AccountNumber A = new AccountNumber("0000000001");
    private static final AccountNumber B = new AccountNumber("0000000002");
    private static final AccountNumber UNKNOWN = new AccountNumber("0000000003");

    private String schema;
    private PGSimpleDataSource database;
    private PGSimpleDataSource scoped;
    private TransactionJournal journal;
    private TransferEventPublisher events;
    private AtomicInteger published;

    @BeforeEach
    void setUp() throws Exception {
        database = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        scoped = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        schema = "stage5_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = database.getConnection(); var command = connection.createStatement()) {
            command.execute("CREATE SCHEMA " + schema);
        }
        scoped.setCurrentSchema(schema);
        try (var input = getClass().getResourceAsStream("/db/schema.sql");
             var connection = scoped.getConnection(); var command = connection.createStatement()) {
            command.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        var accounts = new JdbcAccountRepository(scoped);
        accounts.create(new DebitAccount(A, "Ivan", 1000));
        accounts.create(new DebitAccount(B, "Anna", 500));
        journal = new TransactionJournal();
        events = new TransferEventPublisher();
        published = new AtomicInteger();
        events.subscribe(transaction -> published.incrementAndGet());
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (schema != null) {
            try (var connection = database.getConnection(); var command = connection.createStatement()) {
                command.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            }
        }
    }

    @Test
    void commitsBothBalancesBeforePublishing() throws SQLException {
        events.subscribe(transaction -> {
            try {
                assertBalances("900.00", "600.00");
            } catch (SQLException failure) {
                throw new AssertionError(failure);
            }
        });
        service(() -> {}).transfer(A, B, 100);
        assertBalances("900.00", "600.00");
        assertEquals(1, journal.size());
        assertEquals(1, published.get());
    }

    @Test
    void preservesCentsWhenAStoredBalanceIsLarge() throws SQLException {
        var accounts = new JdbcAccountRepository(scoped);
        accounts.save(new DebitAccount(B, "Anna", new BigDecimal("100000000000000.00")));

        var transfers = service(() -> {});
        transfers.transfer(A, B, new BigDecimal("0.01"));

        assertBalances("999.99", "100000000000000.01", "100000000001000.00");
        assertEquals(new BigDecimal("100000000000000.01"), accounts.findById(B).orElseThrow().getBalanceDecimal());
        transfers.transfer(B, A, new BigDecimal("0.01"));
        assertBalances("1000.00", "100000000000000.00", "100000000001000.00");
    }

    @Test
    void roundsCommissionToCentsBeforeDebiting() throws SQLException {
        var transfers = new TransferService(new PercentCommission(1), events, new BlockedAccountRegistry(),
            journal, new JdbcTransferUnitOfWork(scoped));

        transfers.transfer(A, B, new BigDecimal("1.50"));

        assertBalances("998.48", "501.50", "1499.98");
    }

    @Test
    void reportsTransferAsCompletedEvenWhenAnEventListenerFails() throws SQLException {
        events.subscribe(transaction -> { throw new IllegalStateException("Listener failed after commit"); });
        events.subscribe(transaction -> published.incrementAndGet());

        assertDoesNotThrow(() -> service(() -> {}).transfer(A, B, 100));

        assertBalances("900.00", "600.00");
        assertEquals(1, journal.size());
        assertEquals(2, published.get());
    }

    @Test
    void rollsBackOnFailureBetweenDebitAndCredit() throws SQLException {
        var failure = new IllegalStateException("Simulated failure after debit");
        var transfers = service(() -> { throw failure; });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> transfers.transfer(A, B, 100)));
        assertRejected();
    }

    @Test
    void rejectsInsufficientFunds() throws SQLException {
        var transfers = service(() -> fail("Debit must not be written"));
        assertThrows(InsufficientFundsException.class, () -> transfers.transfer(A, B, 1100));
        assertRejected();
    }

    @Test
    void rejectsMissingRecipient() throws SQLException {
        var transfers = service(() -> fail("Debit must not be written"));
        assertThrows(IllegalArgumentException.class, () -> transfers.transfer(A, UNKNOWN, 100));
        assertRejected();
    }

    @Test
    void rejectsSelfTransfer() throws SQLException {
        var transfers = service(() -> fail("Debit must not be written"));
        assertThrows(InvalidTransferException.class, () -> transfers.transfer(A, A, 100));
        assertRejected();
    }

    @Test
    void rollsBackWhenCreditUpdatesNoRows() throws SQLException {
        try (var connection = scoped.getConnection(); var command = connection.createStatement()) {
            command.execute("""
                CREATE FUNCTION skip_credit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.account_number = '0000000002' THEN RETURN NULL; END IF;
                    RETURN NEW;
                END
                $$;
                CREATE TRIGGER skip_credit_update BEFORE UPDATE ON accounts
                FOR EACH ROW EXECUTE FUNCTION skip_credit();
                """);
        }
        assertThrows(AccountStorageException.class, () -> service(() -> {}).transfer(A, B, 100));
        assertRejected();
    }

    private TransferService service(Runnable afterDebit) {
        return new TransferService(new NoCommission(), events, new BlockedAccountRegistry(), journal,
            new JdbcTransferUnitOfWork(scoped, afterDebit));
    }

    private void assertRejected() throws SQLException {
        assertBalances("1000.00", "500.00");
        assertEquals(0, journal.size());
        assertEquals(0, published.get());
    }

    private void assertBalances(String first, String second) throws SQLException {
        assertBalances(first, second, "1500.00");
    }

    private void assertBalances(String first, String second, String total) throws SQLException {
        try (var connection = scoped.getConnection(); var command = connection.prepareStatement(
            "SELECT balance FROM accounts WHERE account_number IN (?, ?) ORDER BY account_number"
        )) {
            command.setString(1, A.value());
            command.setString(2, B.value());
            try (var rows = command.executeQuery()) {
                assertTrue(rows.next());
                BigDecimal balanceA = rows.getBigDecimal(1);
                assertTrue(rows.next());
                BigDecimal balanceB = rows.getBigDecimal(1);
                assertFalse(rows.next());
                assertEquals(new BigDecimal(first), balanceA);
                assertEquals(new BigDecimal(second), balanceB);
                assertEquals(new BigDecimal(total), balanceA.add(balanceB));
            }
        }
    }
}
