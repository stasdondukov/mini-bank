package bank;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertTrue;

class VirtualThreadsDemoTest {
    @Test
    @Timeout(10)
    void runsTheSameTasksOnPlatformAndVirtualThreads() throws InterruptedException, ExecutionException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            VirtualThreadsDemo.run(20, 1, output);
        }
        String text = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("Fixed (4 workers): completed=20 virtual=0 elapsed="));
        assertTrue(text.contains("Virtual: completed=20 virtual=20 elapsed="));
    }
}
