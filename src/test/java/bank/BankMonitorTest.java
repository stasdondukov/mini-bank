package bank;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankMonitorTest {
    @Test
    void periodicallyReportsInvariantAndStopsAfterInterrupt() throws InterruptedException {
        AtomicInteger total = new AtomicInteger(500_000);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        BankMonitor monitor = new BankMonitor(total::get, 500_000, 5, output);
        Thread thread = new Thread(monitor);
        thread.setDaemon(true);
        thread.start();
        try {
            awaitLines(buffer, "[MONITOR] total=500000 OK", 2);
            total.set(499_998);
            awaitLines(buffer, "[MONITOR] total=499998 ERROR", 1);
        } finally {
            thread.interrupt();
            thread.join(5_000);
        }
        assertFalse(thread.isAlive());
    }

    private void awaitLines(ByteArrayOutputStream buffer, String expected, int count)
            throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (matchingLines(buffer, expected) < count && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertTrue(matchingLines(buffer, expected) >= count);
    }

    private long matchingLines(ByteArrayOutputStream buffer, String expected) {
        return buffer.toString(StandardCharsets.UTF_8).lines()
            .filter(expected::equals)
            .count();
    }
}
