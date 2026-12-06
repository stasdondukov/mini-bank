package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.PostgresConnections;
import bank.application.AccountService;
import bank.domain.AccountNumber;
import bank.domain.CreditAccount;
import bank.domain.DebitAccount;
import bank.domain.InsufficientFundsException;
import bank.domain.InvalidAmountException;
import bank.domain.SavingsAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class JdbcAccountOperationsTest {
    @Test
    void persistsOperationsAndKeepsBalancesOnRejection() throws Exception {
        PGSimpleDataSource database = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        String schema = "stage4_" + UUID.randomUUID().toString().replace("-", "");
        PGSimpleDataSource scoped = (PGSimpleDataSource) PostgresConnections.fromEnvironment();
        scoped.setCurrentSchema(schema);
        try (var connection = database.getConnection(); var command = connection.createStatement()) {
            command.execute("CREATE SCHEMA " + schema);
        }
        try {
            try (var input = getClass().getResourceAsStream("/db/schema.sql");
                 var connection = scoped.getConnection(); var command = connection.createStatement()) {
                command.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
            AccountService service = new AccountService(new JdbcAccountRepository(scoped));
            AccountNumber debit = new AccountNumber("0000000001");
            service.open(new DebitAccount(debit, "Ivan", 1000));
            service.deposit(debit, 200);
            service.withdraw(debit, 300);
            AccountService reopened = new AccountService(new JdbcAccountRepository(scoped));
            assertEquals(900.0, balance(reopened, debit));
            assertThrows(InsufficientFundsException.class, () -> reopened.withdraw(debit, 1000));
            assertThrows(InvalidAmountException.class, () -> reopened.deposit(debit, -1));
            assertThrows(InvalidAmountException.class, () -> reopened.deposit(debit, 0.001));
            assertThrows(InvalidAmountException.class, () -> reopened.withdraw(debit, 0.005));
            assertThrows(IllegalArgumentException.class, () -> reopened.deposit(debit, Double.NaN));
            assertEquals(900.0, balance(service, debit));

            AccountNumber savings = new AccountNumber("0000000002");
            service.open(new SavingsAccount(savings, "Anna", 1500, 1000));
            assertThrows(InsufficientFundsException.class, () -> reopened.withdraw(savings, 501));
            reopened.withdraw(savings, 500);
            assertEquals(1000.0, balance(service, savings));

            AccountNumber decimalSavings = new AccountNumber("0000000004");
            service.open(new SavingsAccount(decimalSavings, "Olga", 1.20, 1.00));
            reopened.withdraw(decimalSavings, 0.20);
            assertEquals(1.0, balance(service, decimalSavings));

            AccountNumber credit = new AccountNumber("0000000003");
            service.open(new CreditAccount(credit, "Petr", 100, 500));
            reopened.withdraw(credit, 600);
            assertThrows(InsufficientFundsException.class, () -> reopened.withdraw(credit, 1));
            assertEquals(-500.0, balance(service, credit));

            assertTrue(reopened.close(debit));
            assertTrue(service.find(debit).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> service.deposit(debit, 1));
            assertThrows(IllegalArgumentException.class, () -> service.withdraw(debit, 1));
            try (var connection = scoped.getConnection(); var command = connection.prepareStatement(
                "SELECT balance, closed FROM accounts WHERE account_number = ?"
            )) {
                command.setString(1, debit.value());
                try (var row = command.executeQuery()) {
                    assertTrue(row.next());
                    assertTrue(row.getBoolean("closed"));
                    assertEquals(900.0, row.getDouble("balance"));
                }
            }
        } finally {
            try (var connection = database.getConnection(); var command = connection.createStatement()) {
                command.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private double balance(AccountService service, AccountNumber number) {
        return service.find(number).orElseThrow().getBalance();
    }
}
