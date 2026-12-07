package bank.ports;

import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.Transaction;

import java.math.BigDecimal;
import java.util.function.BiConsumer;

@FunctionalInterface
public interface TransferUnitOfWork {
    Transaction execute(AccountNumber from, AccountNumber to, BigDecimal amount,
                        BiConsumer<BankAccount, BankAccount> changeBalances);
}
