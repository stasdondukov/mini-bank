package bank.application;

import bank.domain.AccountNumber;

public record TransferJob(long id, AccountNumber from, AccountNumber to, double amount) {
}
