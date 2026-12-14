package bank;

import bank.adapters.AccountRepositoryAdapter;
import bank.adapters.InMemoryAccountRepository;
import bank.adapters.InMemoryRepository;
import bank.adapters.web.PingController;
import bank.application.TransactionJournal;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.ports.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankConfigTest {
    @Test
    void servicesUseConfiguredRepository() {
        try (var context = SpringApplication.run(MiniBankApplication.class, "--spring.profiles.active=memory", "--server.port=0")) {
            assertInstanceOf(InMemoryAccountRepository.class, context.getBean(AccountRepository.class));
            checkTransfer(context);
        }
    }

    @Test
    void servicesUseReplacementRepository() {
        SpringApplication application = new SpringApplication(MiniBankApplication.class);
        application.addInitializers(context ->
            ((GenericApplicationContext) context).registerBean(
                "replacementAccountRepository",
                AccountRepository.class,
                () -> new AccountRepositoryAdapter(new InMemoryRepository<>()),
                definition -> definition.setPrimary(true)
            )
        );

        try (var context = application.run("--spring.profiles.active=memory", "--server.port=0")) {
            assertInstanceOf(AccountRepositoryAdapter.class, context.getBean(AccountRepository.class));
            checkTransfer(context);
            AccountRepository original = context.getBean("accountRepository", AccountRepository.class);
            assertTrue(original.findAll().isEmpty());
        }
    }

    private void checkTransfer(ConfigurableApplicationContext context) {
        BankService bank = context.getBean(BankService.class);
        AccountRepository accounts = context.getBean(AccountRepository.class);
        assertNotNull(context.getBean(TransferService.class));

        AccountNumber from = new AccountNumber("1111111111");
        AccountNumber to = new AccountNumber("2222222222");
        bank.openAccount(new DebitAccount(from, "Ivan", 1000));
        bank.openAccount(new DebitAccount(to, "Anna", 500));
        bank.transfer(from, to, 200);

        assertEquals(800, accounts.findById(from).orElseThrow().getBalance());
        assertEquals(700, accounts.findById(to).orElseThrow().getBalance());
        assertEquals(1500, bank.totalBalance());
        assertEquals(1, context.getBean(TransactionJournal.class).size());
        assertEquals("ok", context.getBean(PingController.class).ping().get("status"));
    }
}
