package bank;

import bank.application.TransferJob;

import java.io.PrintStream;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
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

    void submit(TransferJob job) {
        received.incrementAndGet();
        executor.execute(() -> execute(job));
        submitted.incrementAndGet();
    }

    private void execute(TransferJob job) {
        String worker = Thread.currentThread().getName();
        workers.add(worker);
        if (started.getAndIncrement() < 12) {
            output.printf("Request %d worker=%s%n", job.id(), worker);
        }
        try {
            bank.transfer(job.from(), job.to(), job.amount());
        } catch (RuntimeException e) {
            output.printf("Request %d failed: %s: %s%n", job.id(),
                e.getClass().getSimpleName(), e.getMessage());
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
