package bank.config;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.JdbcTransactionJournal;
import bank.adapters.jdbc.JdbcTransferUnitOfWork;
import bank.application.BlockedAccountRegistry;
import bank.application.TransferEventPublisher;
import bank.application.TransferNotificationListener;
import bank.application.TransferService;
import bank.domain.CommissionPolicy;
import bank.ports.AccountRepository;
import bank.ports.NotificationService;
import bank.ports.TransactionHistory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import javax.sql.DataSource;

@Configuration
@Profile("postgres")
public class PersistentBankConfig {
    @Bean
    public AccountRepository accountRepository(DataSource dataSource) {
        return new JdbcAccountRepository(dataSource);
    }

    @Bean
    public TransactionHistory transactionHistory(DataSource dataSource) {
        return new JdbcTransactionJournal(dataSource);
    }

    @Bean
    public TransferService transferService(CommissionPolicy commissionPolicy,
                                           NotificationService notificationService,
                                           BlockedAccountRegistry blockedAccounts,
                                           DataSource dataSource) {
        TransferEventPublisher events = new TransferEventPublisher();
        events.subscribe(new TransferNotificationListener(notificationService));
        return new TransferService(commissionPolicy, events, blockedAccounts, new JdbcTransferUnitOfWork(dataSource));
    }
}
