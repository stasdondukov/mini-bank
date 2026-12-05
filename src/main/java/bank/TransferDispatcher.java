package bank;

import bank.application.TransferJob;
import bank.application.TransferResult;
import bank.application.TransferResultStatus;
import bank.domain.BlockedAccountException;
import bank.domain.InsufficientFundsException;
import bank.domain.InvalidAmountException;
import bank.domain.InvalidTransferException;
import bank.domain.TransferLimitExceededException;

import java.io.PrintStream;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

final class TransferDispatcher {
    private final ConcurrentBank bank;
    private final ExecutorService executor;
    private final PrintStream output;
    private final long delayMillis;
    private final AtomicInteger received = new AtomicInteger();
    private final AtomicInteger submitted = new AtomicInteger();
    private final AtomicInteger started = new AtomicInteger();
    private final AtomicInteger completed = new AtomicInteger();
    private final Set<String> workers = ConcurrentHashMap.newKeySet();

    TransferDispatcher(ConcurrentBank bank, ExecutorService executor, PrintStream output,
                       long delayMillis) {
        this.bank = bank;
        this.executor = executor;
        this.output = output;
        this.delayMillis = delayMillis;
    }

    Future<TransferResult> submit(TransferJob job) {
        received.incrementAndGet();
        Callable<TransferResult> task = () -> execute(job);
        Future<TransferResult> future = executor.submit(task);
        submitted.incrementAndGet();
        return future;
    }

    void stopAccepting() {
        executor.shutdown();
    }

    private TransferResult execute(TransferJob job) {
        String worker = Thread.currentThread().getName();
        workers.add(worker);
        if (started.getAndIncrement() < 12) {
            output.printf("Request %d worker=%s%n", job.id(), worker);
        }
        try {
            bank.transfer(job.from(), job.to(), job.amount());
            return new TransferResult(job.id(), TransferResultStatus.SUCCESS, "Transfer completed");
        } catch (InvalidAmountException | InsufficientFundsException | TransferLimitExceededException
                 | InvalidTransferException | BlockedAccountException e) {
            String message = e.getClass().getSimpleName() + ": " + e.getMessage();
            output.printf("Request %d failed: %s%n", job.id(), message);
            return new TransferResult(job.id(), TransferResultStatus.REJECTED, message);
        } finally {
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            completed.incrementAndGet();
        }
    }

    int received() {
        return received.get();
    }

    int submitted() {
        return submitted.get();
    }

    int waiting() {
        return Math.max(0, submitted.get() - started.get());
    }

    int completed() {
        return completed.get();
    }

    int workerCount() {
        return workers.size();
    }
}
