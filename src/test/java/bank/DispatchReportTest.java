package bank;

import bank.application.AccountSummary;
import bank.application.TransferResult;
import bank.application.TransferResultStatus;
import bank.domain.AccountNumber;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchReportTest {
    private static final List<TransferResult> RESULTS = List.of(
        new TransferResult(1, TransferResultStatus.SUCCESS, "Transfer completed"),
        new TransferResult(2, TransferResultStatus.REJECTED, "Invalid amount"),
        new TransferResult(3, TransferResultStatus.ERROR, "Task failed")
    );
    private static final List<AccountSummary> ACCOUNTS = List.of(
        new AccountSummary(new AccountNumber("0000000001"), "DebitAccount", 500)
    );

    @Test
    @Timeout(10)
    void startsBothCalculationsBeforeCombiningThem() {
        CountDownLatch started = new CountDownLatch(2);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            String report = DispatchReport.build(
                () -> {
                    awaitBothCalculations(started);
                    return RESULTS;
                },
                () -> {
                    awaitBothCalculations(started);
                    return ACCOUNTS;
                },
                500, executor
            ).join();

            assertTrue(report.contains("Report status: COMPLETE"));
            assertTrue(report.contains("Successful: 1"));
            assertTrue(report.contains("Rejected: 1"));
            assertTrue(report.contains("Errors: 1"));
            assertTrue(report.contains("Final total: 500"));
            assertTrue(report.contains("Bank invariant: OK"));
        }
    }

    @Test
    @Timeout(10)
    void keepsStatisticsWhenBankSnapshotFails() {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            String report = DispatchReport.build(
                () -> RESULTS,
                () -> { throw new IllegalStateException("Snapshot failed"); },
                500, executor
            ).join();

            assertTrue(report.contains("Report status: INCOMPLETE"));
            assertTrue(report.contains("Results: 3"));
            assertTrue(report.contains("Bank snapshot unavailable: IllegalStateException: Snapshot failed"));
            assertFalse(report.contains("Final total:"));
            assertFalse(report.contains("Bank invariant:"));
        }
    }

    @Test
    @Timeout(10)
    void keepsBankSnapshotWhenStatisticsFail() {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            String report = DispatchReport.build(
                () -> { throw new IllegalStateException("Statistics failed"); },
                () -> ACCOUNTS,
                500, executor
            ).join();

            assertTrue(report.contains("Report status: INCOMPLETE"));
            assertTrue(report.contains("Transfer statistics unavailable: IllegalStateException: Statistics failed"));
            assertTrue(report.contains("Final total: 500"));
            assertTrue(report.contains("Bank invariant: OK"));
            assertFalse(report.contains("Successful:"));
        }
    }

    private static void awaitBothCalculations(CountDownLatch started) {
        started.countDown();
        try {
            if (!started.await(3, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Report calculations did not start in parallel");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Report calculation interrupted", e);
        }
    }
}
