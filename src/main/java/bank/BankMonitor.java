package bank;

import java.io.PrintStream;
import java.util.Locale;
import java.util.function.DoubleSupplier;

final class BankMonitor implements Runnable {
    private final DoubleSupplier totalBalance;
    private final double expectedTotal;
    private final long intervalMillis;
    private final PrintStream output;
    private volatile boolean stopRequested;

    BankMonitor(DoubleSupplier totalBalance, double expectedTotal, long intervalMillis,
                PrintStream output) {
        this.totalBalance = totalBalance;
        this.expectedTotal = expectedTotal;
        this.intervalMillis = intervalMillis;
        this.output = output;
    }

    void requestStop() {
        stopRequested = true;
    }

    @Override
    public void run() {
        while (!stopRequested && !Thread.currentThread().isInterrupted()) {
            double total = totalBalance.getAsDouble();
            String status = total == expectedTotal ? "OK" : "ERROR";
            output.printf(Locale.ROOT, "[MONITOR] total=%.0f %s%n", total, status);

            try {
                Thread.sleep(intervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        output.println("[MONITOR] stopped");
    }
}
