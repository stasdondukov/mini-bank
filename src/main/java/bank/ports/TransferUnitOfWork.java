package bank.ports;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;

import java.util.function.BiConsumer;

@FunctionalInterface
public interface TransferUnitOfWork {
    void execute(AccountNumber from, AccountNumber to, BiConsumer<BankAccount, BankAccount> changeBalances);
}
