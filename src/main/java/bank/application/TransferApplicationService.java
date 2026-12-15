package bank.application;

import bank.domain.AccountNotFoundException;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.Transaction;
import bank.ports.AccountLookup;

import java.math.BigDecimal;

public class TransferApplicationService {
    private final AccountLookup accounts;
    private final TransferService transferService;

    public TransferApplicationService(AccountLookup accounts, TransferService transferService) {
        this.accounts = accounts;
        this.transferService = transferService;
    }

    public void transfer(AccountNumber fromNumber, AccountNumber toNumber, double amount) {
        BankAccount source = requireAccount(fromNumber, "Source account not found");
        BankAccount destination = requireAccount(toNumber, "Destination account not found");
        if (transferService.usesUnitOfWork()) {
            transferService.transfer(fromNumber, toNumber, amount);
        } else {
            transferService.transfer(source, destination, amount);
        }
    }

    public Transaction transfer(AccountNumber fromNumber, AccountNumber toNumber, BigDecimal amount) {
        if (transferService.usesUnitOfWork()) {
            return transferService.transfer(fromNumber, toNumber, amount);
        }

        BankAccount source = requireAccount(fromNumber, "Source account not found");
        BankAccount destination = requireAccount(toNumber, "Destination account not found");
        return transferService.transfer(source, destination, amount);
    }

    private BankAccount requireAccount(AccountNumber number, String message) {
        return accounts.findById(number).orElseThrow(() -> new AccountNotFoundException(message));
    }
}
