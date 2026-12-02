package bank;

import bank.application.AccountSummary;
import bank.application.TransferResult;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

final class DispatchReport {
    static CompletableFuture<String> build(Supplier<List<TransferResult>> results,
                                           Supplier<List<AccountSummary>> accounts,
                                           double initialTotal, Executor executor) {
        CompletableFuture<Section> statistics = calculate(
            "Transfer statistics", () -> formatStatistics(results.get()), executor
        );
        CompletableFuture<Section> balances = calculate(
            "Bank snapshot", () -> formatBalances(accounts.get(), initialTotal), executor
        );

        return statistics.thenCombine(balances, (stats, bank) -> String.format(
            "Report status: %s%n%s%s",
            stats.complete() && bank.complete() ? "COMPLETE" : "INCOMPLETE", stats.text(), bank.text()
        ));
    }

    private static CompletableFuture<Section> calculate(String name, Supplier<String> content,
                                                        Executor executor) {
        return CompletableFuture.supplyAsync(() -> new Section(content.get(), true), executor)
            .exceptionally(error -> {
                Throwable cause = error instanceof CompletionException && error.getCause() != null
                    ? error.getCause()
                    : error;
                return new Section(String.format("%s unavailable: %s: %s%n",
                    name, cause.getClass().getSimpleName(), cause.getMessage()), false);
            });
    }

    private static String formatStatistics(List<TransferResult> results) {
        int successful = 0;
        int rejected = 0;
        int errors = 0;
        for (TransferResult result : results) {
            switch (result.status()) {
                case SUCCESS -> successful++;
                case REJECTED -> rejected++;
                case ERROR -> errors++;
            }
        }
        return String.format(Locale.ROOT,
            "Results: %d%nSuccessful: %d%nFailed: %d%nRejected: %d%nErrors: %d%n",
            results.size(), successful, rejected + errors, rejected, errors
        );
    }

    private static String formatBalances(List<AccountSummary> accounts, double initialTotal) {
        double finalTotal = accounts.stream().mapToDouble(AccountSummary::balance).sum();
        return String.format(Locale.ROOT,
            "Accounts: %d%nInitial total: %.0f%nFinal total: %.0f%nBank invariant: %s%n",
            accounts.size(), initialTotal, finalTotal, initialTotal == finalTotal ? "OK" : "ERROR"
        );
    }

    private record Section(String text, boolean complete) {
    }
}
