package bank;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertEquals(1L, matchingLines(buffer, "[MONITOR] stopped"));
    }

    @Test
    void stopRequestEndsMonitorWithoutInterrupt() throws InterruptedException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        BankMonitor monitor = new BankMonitor(() -> 500_000, 500_000, 5, output);
        Thread thread = new Thread(monitor);
        thread.setDaemon(true);
        thread.start();
        try {
            awaitLines(buffer, "[MONITOR] total=500000 OK", 1);
            monitor.requestStop();
            thread.join(5_000);
            assertFalse(thread.isAlive());
            assertEquals(1L, matchingLines(buffer, "[MONITOR] stopped"));
        } finally {
            thread.interrupt();
            thread.join(5_000);
        }
    }

    @Test
    void interruptWakesMonitorDuringLongSleep() throws InterruptedException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        BankMonitor monitor = new BankMonitor(() -> 500_000, 500_000, 60_000, output);
        Thread thread = new Thread(monitor);
        thread.setDaemon(true);
        thread.start();
        try {
            awaitLines(buffer, "[MONITOR] total=500000 OK", 1);
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (thread.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertEquals(Thread.State.TIMED_WAITING, thread.getState());

            monitor.requestStop();
            thread.interrupt();
            thread.join(5_000);
            assertFalse(thread.isAlive());
            assertEquals(1L, matchingLines(buffer, "[MONITOR] stopped"));
        } finally {
            thread.interrupt();
            thread.join(5_000);
        }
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
