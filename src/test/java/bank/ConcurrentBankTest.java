package bank;

import bank.adapters.InMemoryAccountRepository;
import bank.application.AccountSummary;
import bank.application.BankReportService;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferApplicationService;
import bank.application.TransferEventPublisher;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.domain.NoCommission;
import bank.ports.AccountRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrentBankTest {
    private final List<AccountNumber> numbers = List.of(
        new AccountNumber("0000000001"),
        new AccountNumber("0000000002"),
        new AccountNumber("0000000003"),
        new AccountNumber("0000000004"),
        new AccountNumber("0000000005")
    );
    private final TransactionJournal journal = new TransactionJournal();
    private final ConcurrentBank bank = createBank();

    @Test
    void clientContinuesAfterRejectedTransfer() throws InterruptedException {
        BankClient client = new BankClient(bank, numbers.get(0), numbers.get(1), 2);
        Thread thread = new Thread(client);
        thread.start();
        thread.join(5_000);

        assertFalse(thread.isAlive());
        assertEquals(1, client.rejected());
        assertEquals(1, client.succeeded());
        assertEquals(0, client.errors());
        assertEquals(1, journal.size());
        assertStatistics(bank, 1, 1, 2);
        assertEquals(500_000.0, totalBalance());
    }

    @Test
    void concurrentTransfersPreserveTotalInEverySnapshot() throws InterruptedException {
        double initialTotal = bank.totalBalance();
        assertEquals(500_000.0, initialTotal);
        List<BankClient> clients = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < numbers.size(); i++) {
            AccountNumber from = numbers.get(i);
            AccountNumber to = numbers.get((i + 1) % numbers.size());
            BankClient client = new BankClient(bank, from, to, 2_000);
            clients.add(client);
            threads.add(new Thread(client));
        }

        synchronized (bank) {
            for (Thread thread : threads) {
                thread.start();
            }
        }
        try {
            for (int i = 0; i < 100; i++) {
                assertEquals(500_000.0, totalBalance());
            }
            for (Thread thread : threads) {
                thread.join(5_000);
                assertFalse(thread.isAlive());
            }

            int successful = clients.stream().mapToInt(BankClient::succeeded).sum();
            int rejected = clients.stream().mapToInt(BankClient::rejected).sum();
            assertEquals(0, clients.stream().mapToInt(BankClient::errors).sum());
            assertTrue(rejected >= 40);
            assertEquals(successful, journal.size());
            assertStatistics(bank, successful, rejected, 10_000);
            assertEquals(500_000.0, totalBalance());
            assertEquals(initialTotal, bank.totalBalance());
        } finally {
            for (Thread thread : threads) {
                thread.interrupt();
            }
        }
    }

    @Test
    void unsynchronizedModePreservesTotalForSingleClient() throws InterruptedException {
        ConcurrentBank unsafeBank = createBank(false);
        double initialTotal = unsafeBank.totalBalance();
        BankClient client = new BankClient(unsafeBank, numbers.get(0), numbers.get(1), 2);
        Thread thread = new Thread(client);
        thread.start();
        thread.join(5_000);

        assertFalse(thread.isAlive());
        assertEquals(1, client.succeeded());
        assertEquals(1, client.rejected());
        assertEquals(0, client.errors());
        assertStatistics(unsafeBank, 1, 1, 2);
        assertEquals(initialTotal, unsafeBank.totalBalance());
    }

    @Test
    void statisticsCountConcurrentAttemptsWithoutOuterLock() throws InterruptedException {
        ConcurrentBank unsafeBank = createBank(false);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < numbers.size(); i++) {
            AccountNumber from = numbers.get(i);
            AccountNumber to = numbers.get((i + 1) % numbers.size());
            threads.add(new Thread(new BankClient(unsafeBank, from, to, 1_000)));
        }

        for (Thread thread : threads) {
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join(5_000);
            assertFalse(thread.isAlive());
        }

        assertStatistics(unsafeBank, 4_980, 20, 5_000);
        assertEquals(4_980, journal.size());
        assertEquals(500_000.0, unsafeBank.totalBalance());
    }

    @Test
    void unexpectedTransferErrorIsCountedAsFailed() throws InterruptedException {
        AccountNumber missing = new AccountNumber("9999999999");
        BankClient client = new BankClient(bank, numbers.get(0), missing, 2);
        Thread thread = new Thread(client);
        thread.start();
        thread.join(5_000);

        assertFalse(thread.isAlive());
        assertEquals(2, client.errors());
        assertEquals(0, journal.size());
        assertStatistics(bank, 0, 2, 2);
    }

    private void assertStatistics(ConcurrentBank bank, int succeeded, int failed, int attempts) {
        TransferStatistics statistics = bank.statistics();
        assertEquals(succeeded, statistics.successfulTransfers());
        assertEquals(failed, statistics.failedTransfers());
        assertEquals(attempts, statistics.totalAttempts());
        assertEquals(statistics.totalAttempts(), statistics.successfulTransfers() + statistics.failedTransfers());
    }

    private ConcurrentBank createBank() {
        return createBank(true);
    }

    private ConcurrentBank createBank(boolean synchronizedTransfers) {
        AccountRepository accounts = new InMemoryAccountRepository();
        for (AccountNumber number : numbers) {
            accounts.save(new DebitAccount(number, "Owner", 100_000));
        }
        BlockedAccountRegistry blockedAccounts = new BlockedAccountRegistry();
        TransferService service = new TransferService(
            new NoCommission(), new TransferEventPublisher(), blockedAccounts, journal
        );
        return new ConcurrentBank(
            new TransferApplicationService(accounts, service),
            new BankReportService(accounts, blockedAccounts::isBlocked),
            synchronizedTransfers
        );
    }

    private double totalBalance() {
        return bank.snapshot().stream().mapToDouble(AccountSummary::balance).sum();
    }
}
