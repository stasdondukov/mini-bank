package bank.config;

import bank.BankService;
import bank.adapters.ConsoleNotificationAdapter;
import bank.adapters.InMemoryAccountRepository;
import bank.application.AccountService;
import bank.application.BankReportService;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferApplicationService;
import bank.application.TransferService;
import bank.domain.CommissionPolicy;
import bank.domain.DefaultAccountFactory;
import bank.domain.NoCommission;
import bank.ports.AccountRepository;
import bank.ports.NotificationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
public class BankConfig {
    @Bean
    @Profile("memory")
    public AccountRepository accountRepository() {
        return new InMemoryAccountRepository();
    }

    @Bean
    public CommissionPolicy commissionPolicy() {
        return new NoCommission();
    }

    @Bean
    public NotificationService notificationService() {
        return new ConsoleNotificationAdapter();
    }

    @Bean
    public BlockedAccountRegistry blockedAccountRegistry() {
        return new BlockedAccountRegistry();
    }

    @Bean
    @Profile("memory")
    public TransactionJournal transactionJournal() {
        return new TransactionJournal();
    }

    @Bean
    @Profile("memory")
    public TransferService transferService(CommissionPolicy commissionPolicy,
                                           NotificationService notificationService,
                                           BlockedAccountRegistry blockedAccounts,
                                           TransactionJournal journal) {
        return new TransferService(commissionPolicy, notificationService, blockedAccounts, journal);
    }

    @Bean
    public DefaultAccountFactory accountFactory() {
        return new DefaultAccountFactory();
    }

    @Bean
    public AccountService accountService(AccountRepository accounts, DefaultAccountFactory factory) {
        return new AccountService(accounts, factory);
    }

    @Bean
    public TransferApplicationService transferApplicationService(AccountRepository accounts,
                                                                 TransferService transferService) {
        return new TransferApplicationService(accounts, transferService);
    }

    @Bean
    public BankReportService bankReportService(AccountRepository accounts, BlockedAccountRegistry blockedAccounts) {
        return new BankReportService(accounts, blockedAccounts::isBlocked);
    }

    @Bean
    public BankService bankService(AccountService accountService, TransferApplicationService transferService,
                                   BankReportService reportService) {
        return new BankService(accountService, transferService, reportService);
    }
}
