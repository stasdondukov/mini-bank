package bank.ports;

import bank.domain.AccountNumber;
import bank.domain.Transaction;

import java.util.List;

public interface TransactionHistory {
    List<Transaction> findAll();

    List<Transaction> findByAccount(AccountNumber number);
}
