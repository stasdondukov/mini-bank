package bank;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoolBankDemoTest {
    @Test
    @Timeout(10)
    void processesAllRequestsWithReusableWorkersAndPreservesBalance() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            PoolBankDemo.run(output);
        }

        String text = buffer.toString(StandardCharsets.UTF_8);
        Matcher trace = Pattern.compile("Request (\\d+) worker=(\\S+)").matcher(text);
        Set<String> workers = new HashSet<>();
        Set<String> requestIds = new HashSet<>();
        int traced = 0;
        while (trace.find()) {
            traced++;
            requestIds.add(trace.group(1));
            workers.add(trace.group(2));
        }
        assertEquals(12, traced);
        assertEquals(12, requestIds.size());
        assertTrue(workers.size() <= 4);
        assertTrue(traced > workers.size());

        assertTrue(text.contains("Received: 1000"));
        assertTrue(text.contains("Submitted: 1000"));
        assertTrue(text.contains("Completed: 1000"));
        assertTrue(text.contains("Results: 1000"));
        assertTrue(text.contains("Successful: 970"));
        assertTrue(text.contains("Failed: 30"));
        assertTrue(text.contains("Rejected: 30"));
        assertTrue(text.contains("Errors: 0"));
        assertTrue(text.contains("Overload rejected: 0"));
        assertTrue(text.contains("Initial total: 500000"));
        assertTrue(text.contains("Report status: COMPLETE"));
        assertTrue(text.contains("Accounts: 5"));
        assertTrue(text.contains("Final total: 500000"));
        assertTrue(text.contains("Bank invariant: OK"));
        assertTrue(text.contains("Executor terminated: true"));
        assertTrue(text.contains("Monitor cancelled: true"));
        assertTrue(text.contains("Scheduler terminated: true"));
        assertTrue(text.contains("Report executor terminated: true"));
        assertTrue(text.contains("All requests accounted for: true"));
        assertTrue(text.contains("All executors terminated: true"));
        assertTrue(text.contains("InvalidAmountException"));
        assertTrue(text.contains("Destination account not found"));
        assertTrue(text.contains("TransferLimitExceededException"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "fixed", "cached"})
    @Timeout(15)
    void eachModeProcessesTheSameWorkload(String mode) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            PoolBankDemo.run(mode, output);
        }
        String text = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("Mode: " + mode));
        assertTrue(text.contains("Submitted: 1000"));
        assertTrue(text.contains("Completed: 1000"));
        assertTrue(text.contains("Successful: 970"));
        assertTrue(text.contains("Failed: 30"));
        assertTrue(text.contains("Bank invariant: OK"));
        assertTrue(text.contains("Executor terminated: true"));

        Matcher workers = Pattern.compile("Unique workers: (\\d+)").matcher(text);
        assertTrue(workers.find());
        int count = Integer.parseInt(workers.group(1));
        if (mode.equals("single")) {
            assertEquals(1, count);
        } else if (mode.equals("fixed")) {
            assertEquals(4, count);
        } else {
            assertTrue(count >= 1 && count <= 1_000);
        }
        assertTrue(Pattern.compile("Elapsed ms: \\d+\\.\\d+").matcher(text).find());
        assertTrue(Pattern.compile("Peak waiting: \\d+").matcher(text).find());
    }

    @Test
    void rejectsUnknownExecutorMode() {
        assertThrows(IllegalArgumentException.class, () -> PoolBankDemo.run("unknown", System.out));
    }

    @Test
    @Timeout(15)
    void boundedPoolReportsOverloadApartFromRejectedTransfers() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            PoolBankDemo.run("bounded", output);
        }
        String text = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("Request 33 rejected: executor queue is full"));
        assertTrue(text.contains("Received: 1000"));
        assertTrue(text.contains("Submitted: 32"));
        assertTrue(text.contains("Completed: 32"));
        assertTrue(text.contains("Results: 32"));
        assertTrue(text.contains("Successful: 29"));
        assertTrue(text.contains("Failed: 3"));
        assertTrue(text.contains("Rejected: 3"));
        assertTrue(text.contains("Errors: 0"));
        assertTrue(text.contains("Overload rejected: 968"));
        assertTrue(text.contains("Peak waiting: 32"));
        assertTrue(text.contains("Bank invariant: OK"));
        assertTrue(text.contains("Executor terminated: true"));
        assertTrue(text.contains("Monitor cancelled: true"));
        assertTrue(text.contains("Scheduler terminated: true"));
        assertTrue(text.contains("All requests accounted for: true"));
        assertTrue(text.contains("All executors terminated: true"));
    }

    @Test
    @Timeout(15)
    void scheduledMonitorReportsProgressAndTerminates() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            PoolBankDemo.run("fixed", true, output);
        }
        String text = buffer.toString(StandardCharsets.UTF_8);
        Matcher reports = Pattern.compile(
            "\\[POOL MONITOR\\] received=(\\d+) completed=(\\d+) waiting=(\\d+) invariant=pending"
        ).matcher(text);
        int count = 0;
        int previousCompleted = 0;
        boolean progressWhileRunning = false;
        while (reports.find()) {
            int completed = Integer.parseInt(reports.group(2));
            assertTrue(completed >= previousCompleted);
            if (completed > 0 && completed < 1_000) {
                progressWhileRunning = true;
            }
            previousCompleted = completed;
            count++;
        }
        assertTrue(count >= 3);
        assertTrue(progressWhileRunning);
        assertTrue(text.contains("Completed: 1000"));
        assertTrue(text.contains("Bank invariant: OK"));
        assertTrue(text.contains("Executor terminated: true"));
        assertTrue(text.contains("Monitor cancelled: true"));
        assertTrue(text.contains("Scheduler terminated: true"));
        assertTrue(text.lastIndexOf("[POOL MONITOR]") < text.indexOf("=== DISPATCH REPORT ==="));
    }
}
