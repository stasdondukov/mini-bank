package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.InsufficientFundsException;
import bank.ports.AccountRepository;
import bank.ports.TransactionHistory;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "BANK_JDBC_TESTS", matches = "true")
class PersistentBankConfigTest extends PostgresIntegrationTest {
    @Test
    void accountsAndTransactionsSurviveContextRestart() {
        AccountNumber first;
        AccountNumber second;
        AccountNumber closed;

        try (var context = startBank()) {
            assertInstanceOf(JdbcAccountRepository.class, context.getBean(AccountRepository.class));
            assertEquals(2, context.getBean(EntityManagerFactory.class).getMetamodel().getEntities().size());

            BankService bank = context.getBean(BankService.class);
            first = bank.createAccount(AccountType.DEBIT, "Ivan", new BigDecimal("1000.25")).getId();
            second = bank.createAccount(AccountType.SAVINGS, "Anna", new BigDecimal("2000.00")).getId();
            closed = bank.createAccount(AccountType.DEBIT, "Petr", BigDecimal.ZERO).getId();

            assertTrue(bank.closeAccount(closed));
            bank.transfer(first, second, 200.25);
            assertThrows(InsufficientFundsException.class, () -> bank.transfer(first, second, 1000));
            assertEquals(1, context.getBean(TransactionHistory.class).findAll().size());
        }

        try (var context = startBank()) {
            BankService bank = context.getBean(BankService.class);
            assertEquals(List.of(first, second), bank.sortedByNumber().stream().map(BankAccount::getId).toList());
            assertEquals("Ivan", bank.findAccount(first).getOwner());
            assertEquals(new BigDecimal("800.00"), bank.findAccount(first).getBalanceDecimal());
            assertEquals(new BigDecimal("2200.25"), bank.findAccount(second).getBalanceDecimal());
            assertNull(bank.findAccount(closed));

            BankAccount next = bank.createAccount(AccountType.CREDIT, "Olga", new BigDecimal("50.00"));
            assertNotEquals(first, next.getId());
            assertNotEquals(second, next.getId());
            assertNotEquals(closed, next.getId());
            assertEquals(3, bank.sortedByNumber().size());
            assertEquals(1, context.getBean(TransactionHistory.class).findAll().size());
        }
    }

    private ConfigurableApplicationContext startBank() {
        PGSimpleDataSource database = (PGSimpleDataSource) scoped;
        return SpringApplication.run(MiniBankApplication.class,
            "--spring.profiles.active=postgres",
            "--server.port=0",
            "--spring.datasource.url=" + database.getURL(),
            "--spring.datasource.username=" + database.getUser(),
            "--spring.datasource.password=" + database.getPassword());
    }
}
