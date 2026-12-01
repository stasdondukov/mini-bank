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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class PoolBankDemo {
    private static final int REQUEST_COUNT = 1_000;
    private static final int WORKER_COUNT = 4;
    private static final long DEMO_DELAY_MILLIS = 12;

    public static void main(String[] args) {
        String mode = args.length == 0 ? "fixed" : args[0];
        boolean monitorDemo = args.length > 1 && args[1].equals("--monitor-demo");
        run(mode, monitorDemo, System.out);
    }

    static void run(PrintStream output) {
        run("fixed", output);
    }

    static void run(String mode, PrintStream output) {
        run(mode, false, output);
    }

    static void run(String mode, boolean monitorDemo, PrintStream output) {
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
        ExecutorService executor = createExecutor(mode);
        TransferDispatcher dispatcher = new TransferDispatcher(
            bank, executor, output, monitorDemo ? DEMO_DELAY_MILLIS : 0
        );
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        ScheduledFuture<?> monitorTask;
        int peakWaiting = 0;
        List<Integer> waitingSamples = new ArrayList<>();
        long startTime = System.nanoTime();
        try (scheduler) {
            monitorTask = scheduler.scheduleAtFixedRate(
                new ScheduledBankMonitor(dispatcher, output), 0, 1, TimeUnit.SECONDS
            );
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
                    int waiting = dispatcher.waiting();
                    peakWaiting = Math.max(peakWaiting, waiting);
                    if ((i + 1) % 250 == 0) {
                        waitingSamples.add(waiting);
                    }
                }
            } finally {
                monitorTask.cancel(false);
            }
        }
        double elapsedMillis = (System.nanoTime() - startTime) / 1_000_000.0;

        TransferStatistics statistics = bank.statistics();
        double finalTotal = bank.totalBalance();
        output.println("=== DISPATCH REPORT ===");
        output.println("Mode: " + mode);
        output.println("Received: " + dispatcher.received());
        output.println("Submitted: " + dispatcher.submitted());
        output.println("Completed: " + dispatcher.completed());
        output.println("Successful: " + statistics.successfulTransfers());
        output.println("Failed: " + statistics.failedTransfers());
        output.printf(Locale.ROOT, "Elapsed ms: %.3f%n", elapsedMillis);
        output.println("Unique workers: " + dispatcher.workerCount());
        output.println("Peak waiting: " + peakWaiting);
        output.println("Waiting after 250/500/750/1000 submissions: " + waitingSamples);
        output.printf(Locale.ROOT, "Initial total: %.0f%nFinal total: %.0f%n", initialTotal, finalTotal);
        output.println("Bank invariant: " + (initialTotal == finalTotal ? "OK" : "ERROR"));
        output.println("Executor terminated: " + executor.isTerminated());
        output.println("Monitor cancelled: " + monitorTask.isCancelled());
        output.println("Scheduler terminated: " + scheduler.isTerminated());
    }

    private static ExecutorService createExecutor(String mode) {
        return switch (mode) {
            case "single" -> Executors.newSingleThreadExecutor();
            case "fixed" -> Executors.newFixedThreadPool(WORKER_COUNT);
            case "cached" -> Executors.newCachedThreadPool();
            default -> throw new IllegalArgumentException("Unknown executor mode: " + mode);
        };
    }
}
