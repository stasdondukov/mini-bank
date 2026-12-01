package bank;

import bank.application.TransferResult;
import bank.application.TransferResultStatus;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class TransferResultCollector {
    static List<TransferResult> collect(Map<Long, Future<TransferResult>> futures,
                                        long timeoutMillis, PrintStream output) {
        List<TransferResult> results = new ArrayList<>();
        boolean interrupted = false;

        try {
            for (Map.Entry<Long, Future<TransferResult>> entry : futures.entrySet()) {
                long id = entry.getKey();
                Future<TransferResult> future = entry.getValue();
                while (true) {
                    try {
                        results.add(future.get(timeoutMillis, TimeUnit.MILLISECONDS));
                        break;
                    } catch (TimeoutException e) {
                        output.printf("Request %d timed out while waiting; retrying%n", id);
                    } catch (InterruptedException e) {
                        interrupted = true;
                        output.printf("Request %d waiting interrupted; retrying%n", id);
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();
                        String message = cause.getClass().getSimpleName() + ": " + cause.getMessage();
                        output.printf("Request %d failed: %s%n", id, message);
                        results.add(new TransferResult(id, TransferResultStatus.ERROR, message));
                        break;
                    } catch (CancellationException e) {
                        output.printf("Request %d cancelled%n", id);
                        results.add(new TransferResult(id, TransferResultStatus.ERROR, "Cancelled"));
                        break;
                    }
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        return results;
    }
}
