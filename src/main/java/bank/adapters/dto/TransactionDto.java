package bank.adapters.dto;

import bank.domain.AccountNumber;
import bank.domain.Transaction;

public record TransactionDto(long id, String from, String to, double amount, String status) {
    public static TransactionDto fromDomain(Transaction transaction) {
        return new TransactionDto(transaction.id(), numberValue(transaction.source()),
            numberValue(transaction.recipient()), transaction.amount(), transaction.status().name());
    }

    private static String numberValue(AccountNumber number) {
        return number == null ? null : number.value();
    }
}
