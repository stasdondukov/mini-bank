package bank;

import bank.adapters.InMemoryAccountRepository;
import bank.application.BankReportService;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferApplicationService;
import bank.application.TransferEventPublisher;
import bank.application.TransferJob;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.domain.NoCommission;
import bank.ports.AccountRepository;

import java.io.PrintStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PoolBankDemo {
    private static final int REQUEST_COUNT = 1_000;
    private static final int WORKER_COUNT = 4;

    public static void main(String[] args) {
        run(System.out);
    }

    static void run(PrintStream output) {
        List<AccountNumber> numbers = List.of(
            new AccountNumber("0000000001"),
            new AccountNumber("0000000002"),
            new AccountNumber("0000000003"),
            new AccountNumber("0000000004"),
            new AccountNumber("0000000005")
        );
        AccountRepository accounts = new InMemoryAccountRepository();
        for (int i = 0; i < numbers.size(); i++) {
            accounts.save(new DebitAccount(numbers.get(i), String.valueOf((char) ('A' + i)), 100_000));
        }

        BlockedAccountRegistry blockedAccounts = new BlockedAccountRegistry();
        TransferService transfers = new TransferService(
            new NoCommission(), new TransferEventPublisher(), blockedAccounts, new TransactionJournal()
        );
        ConcurrentBank bank = new ConcurrentBank(
            new TransferApplicationService(accounts, transfers),
            new BankReportService(accounts, blockedAccounts::isBlocked),
            false
        );

        double initialTotal = bank.totalBalance();
        ExecutorService executor = Executors.newFixedThreadPool(WORKER_COUNT);
        TransferDispatcher dispatcher = new TransferDispatcher(bank, executor, output);
        try (executor) {
            AccountNumber missing = new AccountNumber("9999999999");
            for (int i = 0; i < REQUEST_COUNT; i++) {
                AccountNumber from = numbers.get(i % numbers.size());
                AccountNumber to = numbers.get((i + 1) % numbers.size());
                double amount = 100;
                if (i % 100 == 0) {
                    amount = -10;
                } else if (i % 100 == 1) {
                    to = missing;
                } else if (i % 100 == 2) {
                    amount = 50_001;
                }
                dispatcher.submit(new TransferJob(i + 1L, from, to, amount));
            }
        }

        TransferStatistics statistics = bank.statistics();
        double finalTotal = bank.totalBalance();
        output.println("=== DISPATCH REPORT ===");
        output.println("Received: " + dispatcher.received());
        output.println("Submitted: " + dispatcher.submitted());
        output.println("Completed: " + statistics.totalAttempts());
        output.println("Successful: " + statistics.successfulTransfers());
        output.println("Failed: " + statistics.failedTransfers());
        output.printf(Locale.ROOT, "Initial total: %.0f%nFinal total: %.0f%n", initialTotal, finalTotal);
        output.println("Bank invariant: " + (initialTotal == finalTotal ? "OK" : "ERROR"));
        output.println("Executor terminated: " + executor.isTerminated());
    }
}
