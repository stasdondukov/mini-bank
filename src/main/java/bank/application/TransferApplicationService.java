package bank.application;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.InvalidTransferException;
import bank.ports.AccountLookup;

import java.util.Optional;

public class TransferApplicationService {
    private final AccountLookup accounts;
    private final TransferService transferService;

    public TransferApplicationService(AccountLookup accounts, TransferService transferService) {
        this.accounts = accounts;
        this.transferService = transferService;
    }

    public void transfer(AccountNumber fromNumber, AccountNumber toNumber, double amount) {
        Optional<BankAccount> from = accounts.findById(fromNumber);
        Optional<BankAccount> to = accounts.findById(toNumber);
        BankAccount source = from.orElseThrow(() -> new InvalidTransferException("Source account not found"));
        BankAccount destination = to.orElseThrow(() -> new InvalidTransferException("Destination account not found"));
        if (transferService.usesUnitOfWork()) {
            transferService.transfer(fromNumber, toNumber, amount);
        } else {
            transferService.transfer(source, destination, amount);
        }
    }
}
