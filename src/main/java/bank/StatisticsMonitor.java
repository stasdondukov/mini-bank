package bank;

import java.io.PrintStream;
import java.util.Locale;

final class StatisticsMonitor implements Runnable {
    private final TransferStatistics statistics;
    private final long intervalMillis;
    private final PrintStream output;
    private volatile boolean stopRequested;

    StatisticsMonitor(TransferStatistics statistics, long intervalMillis, PrintStream output) {
        this.statistics = statistics;
        this.intervalMillis = intervalMillis;
        this.output = output;
    }

    void requestStop() {
        stopRequested = true;
    }

    @Override
    public void run() {
        long previousCompleted = (long) statistics.successfulTransfers() + statistics.failedTransfers();
        long previousTime = System.nanoTime();

        while (!stopRequested && !Thread.currentThread().isInterrupted()) {
            int successful = statistics.successfulTransfers();
            int failed = statistics.failedTransfers();
            long completed = (long) successful + failed;
            long now = System.nanoTime();
            long elapsed = now - previousTime;
            double operationsPerSecond = elapsed > 0
                ? (completed - previousCompleted) * 1_000_000_000.0 / elapsed
                : 0;

            output.printf(Locale.ROOT,
                "[STATISTICS]%nsuccess = %d%nfailed = %d%noperations/sec ~= %.1f%n",
                successful, failed, operationsPerSecond);

            previousCompleted = completed;
            previousTime = now;

            try {
                Thread.sleep(intervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        output.println("[STATISTICS] stopped");
    }
}
