package bank;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class StatisticsMonitorTest {
    @Test
    void reportsUpdatedCountsAndPositiveRateThenStops() throws InterruptedException {
        TransferStatistics statistics = new TransferStatistics();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        StatisticsMonitor monitor = new StatisticsMonitor(statistics, 5, output);
        Thread thread = new Thread(monitor);
        thread.setDaemon(true);
        thread.start();

        try {
            awaitReport(buffer, 0, 0, false);
            for (int i = 0; i < 3; i++) {
                statistics.recordAttempt();
                statistics.recordSuccess();
            }
            for (int i = 0; i < 2; i++) {
                statistics.recordAttempt();
                statistics.recordFailure();
            }

            awaitReport(buffer, 3, 2, true);
        } finally {
            monitor.requestStop();
            thread.interrupt();
            thread.join(5_000);
        }

        assertFalse(thread.isAlive());
        assertTrue(buffer.toString(StandardCharsets.UTF_8).contains("[STATISTICS] stopped"));
    }

    private void awaitReport(ByteArrayOutputStream buffer, int success, int failed,
                             boolean positiveRate) throws InterruptedException {
        Pattern pattern = Pattern.compile(
            "\\[STATISTICS\\]\\Rsuccess = " + success + "\\Rfailed = " + failed
                + "\\Roperations/sec ~= (\\d+\\.\\d+)"
        );
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            Matcher matcher = pattern.matcher(buffer.toString(StandardCharsets.UTF_8));
            while (matcher.find()) {
                if (!positiveRate || Double.parseDouble(matcher.group(1)) > 0) {
                    return;
                }
            }
            Thread.sleep(1);
        }

        fail("Expected statistics report was not printed");
    }
}
