package bank;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertTrue(text.contains("Successful: 970"));
        assertTrue(text.contains("Failed: 30"));
        assertTrue(text.contains("Initial total: 500000"));
        assertTrue(text.contains("Final total: 500000"));
        assertTrue(text.contains("Bank invariant: OK"));
        assertTrue(text.contains("Executor terminated: true"));
        assertTrue(text.contains("InvalidAmountException"));
        assertTrue(text.contains("Destination account not found"));
        assertTrue(text.contains("TransferLimitExceededException"));
    }
}
