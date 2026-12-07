package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.PostgresConnections;
import bank.adapters.jdbc.JdbcTransferUnitOfWork;
import bank.application.AccountService;
import bank.application.BlockedAccountRegistry;
import bank.application.TransactionJournal;
import bank.application.TransferEventPublisher;
import bank.application.TransferService;
import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.DefaultAccountFactory;
import bank.domain.NoCommission;

import javax.sql.DataSource;
import java.math.BigDecimal;

final class JdbcAccountCommands {
    private static final String USAGE = """
        Usage:
          Main --jdbc open <DEBIT|SAVINGS|CREDIT> <number> <owner> <balance>
          Main --jdbc find <number>
          Main --jdbc list
          Main --jdbc deposit <number> <amount>
          Main --jdbc withdraw <number> <amount>
          Main --jdbc transfer <from> <to> <amount>
          Main --jdbc close <number>
        """;

    private JdbcAccountCommands() {
    }

    static void run(String[] args) {
        if (args.length < 2) {
            throw new IllegalArgumentException(USAGE);
        }
        DataSource database = PostgresConnections.fromEnvironment();
        AccountService accounts = new AccountService(new JdbcAccountRepository(database));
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
                    new BlockedAccountRegistry(), new TransactionJournal(), new JdbcTransferUnitOfWork(database));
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

    private static void requireLength(String[] args, int length) {
        if (args.length != length) {
            throw new IllegalArgumentException(USAGE);
        }
    }
}
