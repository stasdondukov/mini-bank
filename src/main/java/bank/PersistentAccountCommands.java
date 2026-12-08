package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.JdbcTransactionJournal;
import bank.adapters.jdbc.JdbcTransferUnitOfWork;
import bank.adapters.jdbc.PostgresConnections;
import bank.adapters.jpa.JpaAccountRepository;
import bank.adapters.jpa.JpaPersistence;
import bank.application.AccountService;
import bank.application.BankReports;
import bank.application.BlockedAccountRegistry;
import bank.application.TransferEventPublisher;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.DefaultAccountFactory;
import bank.domain.NoCommission;
import bank.domain.Transaction;
import bank.ports.TransactionHistory;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.List;

final class PersistentAccountCommands {
    private static final String USAGE = """
        Usage: Main <--jdbc|--jpa> <command>
          open <DEBIT|SAVINGS|CREDIT> <number> <owner> <balance>
          find <number>
          list
          deposit <number> <amount>
          withdraw <number> <amount>
          transfer <from> <to> <amount> (JDBC mode)
          history [number]
          total [number]
          close <number>
        """;

    private PersistentAccountCommands() {
    }

    static void run(String[] args) {
        if (args.length < 2) {
            throw new IllegalArgumentException(USAGE);
        }
        boolean jpa = args[0].equals("--jpa");
        if (jpa && args[1].equals("transfer")) {
            throw new IllegalArgumentException("Transfers are available in --jdbc mode");
        }
        DataSource database = PostgresConnections.fromEnvironment();
        if (args[1].equals("history") || args[1].equals("total")) {
            showHistory(args, new JdbcTransactionJournal(database));
        } else if (jpa) {
            try (var factory = JpaPersistence.open(database)) {
                runAccountCommand(args, new AccountService(new JpaAccountRepository(factory)), database);
            }
        } else {
            runAccountCommand(args, new AccountService(new JdbcAccountRepository(database)), database);
        }
    }

    private static void runAccountCommand(String[] args, AccountService accounts, DataSource database) {
        switch (args[1]) {
            case "open" -> {
                requireLength(args, 6);
                BankAccount account = new DefaultAccountFactory().create(
                    AccountType.valueOf(args[2]), new AccountNumber(args[3]), args[4], new BigDecimal(args[5])
                );
                accounts.open(account);
                System.out.println("Account opened: " + account.getId().value());
            }
            case "find" -> {
                requireLength(args, 3);
                accounts.find(new AccountNumber(args[2])).ifPresentOrElse(
                    System.out::println, () -> System.out.println("Account not found")
                );
            }
            case "list" -> {
                requireLength(args, 2);
                accounts.sortedByNumber().forEach(System.out::println);
            }
            case "deposit", "withdraw" -> {
                requireLength(args, 4);
                AccountNumber number = new AccountNumber(args[2]);
                BigDecimal amount = new BigDecimal(args[3]);
                if (args[1].equals("deposit")) {
                    accounts.deposit(number, amount);
                } else {
                    accounts.withdraw(number, amount);
                }
                accounts.find(number).ifPresent(System.out::println);
            }
            case "transfer" -> {
                requireLength(args, 5);
                TransferService transfers = new TransferService(new NoCommission(), new TransferEventPublisher(),
                    new BlockedAccountRegistry(), new JdbcTransferUnitOfWork(database));
                transfers.transfer(new AccountNumber(args[2]), new AccountNumber(args[3]), new BigDecimal(args[4]));
                System.out.println("Transfer completed");
            }
            case "close" -> {
                requireLength(args, 3);
                boolean closed = accounts.close(new AccountNumber(args[2]));
                System.out.println(closed ? "Account closed" : "Account not found");
            }
            default -> throw new IllegalArgumentException(USAGE);
        }
    }

    private static void showHistory(String[] args, TransactionHistory journal) {
        if (args.length > 3) {
            throw new IllegalArgumentException(USAGE);
        }
        List<Transaction> transactions = args.length == 3
            ? journal.findByAccount(new AccountNumber(args[2])) : journal.findAll();
        if (args[1].equals("total")) {
            System.out.println("Total amount: " + new BankReports().totalAmount(transactions).toPlainString());
        } else if (transactions.isEmpty()) {
            System.out.println("No transactions");
        } else {
            transactions.forEach(PersistentAccountCommands::printTransaction);
        }
    }

    private static void printTransaction(Transaction transaction) {
        System.out.printf("%d %s %s from=%s to=%s amount=%s %s%n",
            transaction.id(), transaction.createdAt(), transaction.type(), number(transaction.source()),
            number(transaction.recipient()), transaction.amountDecimal().toPlainString(), transaction.status());
    }

    private static String number(AccountNumber number) {
        return number == null ? "-" : number.value();
    }

    private static void requireLength(String[] args, int length) {
        if (args.length != length) {
            throw new IllegalArgumentException(USAGE);
        }
    }
}
