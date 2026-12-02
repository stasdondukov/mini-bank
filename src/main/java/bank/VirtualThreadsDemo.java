package bank;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class VirtualThreadsDemo {
    private static final int WORKERS = 4;
    private static final int TASK_COUNT = 1_000;
    private static final long DELAY_MILLIS = 10;

    public static void main(String[] args) throws InterruptedException, ExecutionException {
        run(TASK_COUNT, DELAY_MILLIS, System.out);
    }

    static void run(int taskCount, long delayMillis, PrintStream output)
            throws InterruptedException, ExecutionException {
        output.printf(Locale.ROOT, "Tasks per executor: %d, blocking delay: %d ms%n",
            taskCount, delayMillis);
        Callable<Boolean> task = () -> {
            Thread.sleep(delayMillis);
            return Thread.currentThread().isVirtual();
        };
        measure("Fixed (" + WORKERS + " workers)", Executors.newFixedThreadPool(WORKERS),
            task, taskCount, output);
        measure("Virtual", Executors.newVirtualThreadPerTaskExecutor(), task, taskCount, output);
    }

    private static void measure(String label, ExecutorService executor,
                                Callable<Boolean> task, int taskCount, PrintStream output)
            throws InterruptedException, ExecutionException {
        long start = System.nanoTime();
        int virtualTasks = 0;
        try (executor) {
            List<Future<Boolean>> results = new ArrayList<>(taskCount);
            for (int i = 0; i < taskCount; i++) {
                results.add(executor.submit(task));
            }
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    virtualTasks++;
                }
            }
        }
        double elapsedMillis = (System.nanoTime() - start) / 1_000_000.0;
        output.printf(Locale.ROOT, "%s: completed=%d virtual=%d elapsed=%.3f ms%n",
            label, taskCount, virtualTasks, elapsedMillis);
    }
}
