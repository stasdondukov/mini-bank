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

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class ConcurrentBankDemo {
    private static final int OPERATIONS_PER_CLIENT = 2_000;
    private static final long MONITOR_INTERVAL_MILLIS = 5;

    public static void main(String[] args) {
        run(args, System.out);
    }

    static void run(String[] args, PrintStream output) {
        boolean synchronizedTransfers = args.length == 0 || !args[0].equals("--unsafe");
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
        TransferService transferService = new TransferService(
            new NoCommission(), new TransferEventPublisher(), blockedAccounts, new TransactionJournal()
        );
        ConcurrentBank bank = new ConcurrentBank(
            new TransferApplicationService(accounts, transferService),
            new BankReportService(accounts, blockedAccounts::isBlocked),
            synchronizedTransfers
        );
        double initialTotal = bank.totalBalance();
        output.println("Synchronized transfers: " + synchronizedTransfers);
        output.printf(Locale.ROOT, "INITIAL_TOTAL = %.0f%n", initialTotal);
        BankMonitor monitor = new BankMonitor(
            bank::totalBalance, initialTotal, MONITOR_INTERVAL_MILLIS, output
        );
        Thread monitorThread = new Thread(monitor, "Bank Monitor");
        TransferStatistics statistics = bank.statistics();
        StatisticsMonitor statisticsMonitor = new StatisticsMonitor(
            statistics, MONITOR_INTERVAL_MILLIS, output
        );
        Thread statisticsThread = new Thread(statisticsMonitor, "Statistics Monitor");

        List<BankClient> clients = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < numbers.size(); i++) {
            AccountNumber from = numbers.get(i);
            AccountNumber to = numbers.get((i + 1) % numbers.size());
            BankClient client = new BankClient(bank, from, to, OPERATIONS_PER_CLIENT);
            clients.add(client);
            threads.add(new Thread(client, "Client " + (i + 1)));
        }

        try {
            monitorThread.start();
            statisticsThread.start();
            synchronized (bank) {
                for (Thread thread : threads) {
                    thread.start();
                }
            }
            waitForThreads(threads);
        } finally {
            monitor.requestStop();
            statisticsMonitor.requestStop();
            monitorThread.interrupt();
            statisticsThread.interrupt();
            waitForThreads(List.of(monitorThread, statisticsThread));
        }
        double finalTotal = bank.totalBalance();
        int successfulTransfers = statistics.successfulTransfers();
        int failedTransfers = statistics.failedTransfers();
        int totalAttempts = statistics.totalAttempts();

        output.println("=== FINAL REPORT ===");
        output.printf(Locale.ROOT, "Initial total: %.0f%n", initialTotal);
        output.printf(Locale.ROOT, "Final total: %.0f%n", finalTotal);
        output.println("Successful transfers: " + successfulTransfers);
        output.println("Failed transfers: " + failedTransfers);
        output.println("Total attempts: " + totalAttempts);
        output.println("Transfer statistics: " +
            (successfulTransfers + failedTransfers == totalAttempts ? "OK" : "ERROR"));
        output.println("Bank invariant: " + (initialTotal == finalTotal ? "OK" : "ERROR"));

        for (int i = 0; i < clients.size(); i++) {
            BankClient client = clients.get(i);
            output.printf("%s: %d completed, %d rejected, %d errors%n",
                threads.get(i).getName(), client.succeeded(), client.rejected(), client.errors());
        }

        List<AccountSummary> balances = bank.snapshot().stream()
            .sorted(Comparator.comparing(account -> account.number().value()))
            .toList();
        for (int i = 0; i < balances.size(); i++) {
            AccountSummary account = balances.get(i);
            output.printf(Locale.ROOT, "Account %c (%s) = %.0f%n",
                'A' + i, account.number().value(), account.balance());
        }
        boolean allWorkersStopped = threads.stream()
            .allMatch(thread -> thread.getState() == Thread.State.TERMINATED)
            && monitorThread.getState() == Thread.State.TERMINATED
            && statisticsThread.getState() == Thread.State.TERMINATED;
        output.println(allWorkersStopped ? "All workers stopped." : "Some workers are still running.");
    }

    private static void waitForThreads(List<Thread> threads) {
        boolean interrupted = false;
        for (Thread thread : threads) {
            while (true) {
                try {
                    thread.join();
                    break;
                } catch (InterruptedException e) {
                    interrupted = true;
                    for (Thread client : threads) {
                        client.interrupt();
                    }
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
