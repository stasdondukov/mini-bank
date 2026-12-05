package bank;

import bank.adapters.InMemoryAccountRepository;
import bank.application.BankReportService;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferApplicationService;
import bank.application.TransferEventPublisher;
import bank.application.TransferJob;
import bank.application.TransferResult;
import bank.application.TransferResultStatus;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.domain.NoCommission;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransferResultTest {
    @Test
    @Timeout(10)
    void stopsAcceptingJobsAndCollectsEveryAcceptedResultIncludingTechnicalFailure() {
        AccountNumber from = new AccountNumber("0000000001");
        AccountNumber to = new AccountNumber("0000000002");
        InMemoryAccountRepository accounts = new InMemoryAccountRepository();
        accounts.save(new DebitAccount(from, "A", 1_000));
        accounts.save(new DebitAccount(to, "B", 1_000));
        BlockedAccountRegistry blocked = new BlockedAccountRegistry();
        blocked.block(to);
        TransactionJournal journal = new TransactionJournal();
        TransferService transferService = new TransferService(
            new NoCommission(), new TransferEventPublisher(), blocked, journal
        );
        TransferApplicationService transfers = new TransferApplicationService(accounts, transferService) {
            @Override
            public void transfer(AccountNumber source, AccountNumber destination, double amount) {
                if (amount == 123) {
                    throw new IllegalArgumentException("Simulated technical failure");
                }
                super.transfer(source, destination, amount);
            }
        };
        ConcurrentBank bank = new ConcurrentBank(
            transfers, new BankReportService(accounts, blocked::isBlocked), false
        );
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        List<TransferResult> results;
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8);
             ExecutorService executor = Executors.newFixedThreadPool(2)) {
            TransferDispatcher dispatcher = new TransferDispatcher(bank, executor, output, 0);
            List<TransferJob> jobs = List.of(
                new TransferJob(1, from, to, 100),
                new TransferJob(2, from, to, -10),
                new TransferJob(3, from, new AccountNumber("9999999999"), 100),
                new TransferJob(4, from, to, 123),
                new TransferJob(5, from, to, 10_000),
                new TransferJob(6, from, from, 100),
                new TransferJob(7, to, from, 100)
            );
            Map<Long, Future<TransferResult>> futures = new LinkedHashMap<>();
            for (TransferJob job : jobs) {
                futures.put(job.id(), dispatcher.submit(job));
            }
            dispatcher.stopAccepting();
            assertThrows(RejectedExecutionException.class,
                () -> dispatcher.submit(new TransferJob(8, from, to, 100)));
            results = TransferResultCollector.collect(futures, 1_000, output);
            assertEquals(jobs.size(), dispatcher.submitted());
            assertEquals(jobs.size(), dispatcher.completed());
        }

        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L),
            results.stream().map(TransferResult::requestId).toList());
        assertEquals(List.of(TransferResultStatus.SUCCESS, TransferResultStatus.REJECTED,
                TransferResultStatus.REJECTED, TransferResultStatus.ERROR, TransferResultStatus.REJECTED,
                TransferResultStatus.REJECTED, TransferResultStatus.REJECTED),
            results.stream().map(TransferResult::status).toList());
        assertTrue(results.get(3).message().contains("Simulated technical failure"));
        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("Request 4 failed: IllegalArgumentException"));
        assertEquals(1, journal.size());
        assertEquals(2_000.0, bank.totalBalance());
    }

    @Test
    @Timeout(10)
    void retriesTimeoutAndInterruptionWithoutLosingResult() throws InterruptedException {
        TransferResult expected = new TransferResult(1, TransferResultStatus.SUCCESS, "Transfer completed");
        FutureTask<TransferResult> task = new FutureTask<>(() -> expected);
        Map<Long, Future<TransferResult>> futures = Map.of(1L, task);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        AtomicReference<List<TransferResult>> collected = new AtomicReference<>();
        AtomicBoolean interruptRestored = new AtomicBoolean();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            Thread collector = new Thread(() -> {
                Thread.currentThread().interrupt();
                collected.set(TransferResultCollector.collect(futures, 10, output));
                interruptRestored.set(Thread.currentThread().isInterrupted());
            });
            collector.setDaemon(true);
            collector.start();

            try {
                long deadline = System.nanoTime() + 5_000_000_000L;
                while (!buffer.toString(StandardCharsets.UTF_8).contains("timed out")
                        && System.nanoTime() < deadline) {
                    Thread.sleep(1);
                }
                assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("timed out"));
                assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("waiting interrupted"));
            } finally {
                task.run();
                collector.join(5_000);
            }
            assertFalse(collector.isAlive());
        }

        assertEquals(List.of(expected), collected.get());
        assertTrue(interruptRestored.get());
    }
}
