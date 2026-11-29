package bank;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrentBankDemoTest {
    @Test
    @Timeout(10)
    void printsFinalReportAfterBothMonitorsHaveStopped() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            ConcurrentBankDemo.run(new String[0], output);
        }

        String text = buffer.toString(StandardCharsets.UTF_8);
        int reportStart = text.indexOf("=== FINAL REPORT ===");
        int bankStopped = text.indexOf("[MONITOR] stopped");
        int statisticsStopped = text.indexOf("[STATISTICS] stopped");
        assertTrue(bankStopped >= 0 && bankStopped < reportStart);
        assertTrue(statisticsStopped >= 0 && statisticsStopped < reportStart);

        String report = text.substring(reportStart);
        assertTrue(report.contains("Initial total: 500000"));
        assertTrue(report.contains("Final total: 500000"));
        assertTrue(report.contains("Bank invariant: OK"));
        assertTrue(report.contains("Transfer statistics: OK"));
        assertTrue(report.stripTrailing().endsWith("All workers stopped."));
        assertFalse(report.contains("[MONITOR]"));
        assertFalse(report.contains("[STATISTICS]"));

        Matcher counts = Pattern.compile(
            "Successful transfers: (\\d+)\\RFailed transfers: (\\d+)\\RTotal attempts: (\\d+)"
        ).matcher(report);
        assertTrue(counts.find());
        int success = Integer.parseInt(counts.group(1));
        int failed = Integer.parseInt(counts.group(2));
        int attempts = Integer.parseInt(counts.group(3));
        assertEquals(10_000, attempts);
        assertEquals(attempts, success + failed);
    }
}
