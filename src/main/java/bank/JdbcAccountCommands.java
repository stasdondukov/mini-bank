package bank;

import bank.adapters.jdbc.JdbcAccountRepository;
import bank.adapters.jdbc.PostgresConnections;
import bank.application.AccountService;
import bank.domain.AccountNumber;
import bank.domain.AccountType;
import bank.domain.BankAccount;
import bank.domain.DefaultAccountFactory;

final class JdbcAccountCommands {
    private static final String USAGE = """
        Usage:
          Main --jdbc open <DEBIT|SAVINGS|CREDIT> <number> <owner> <balance>
          Main --jdbc find <number>
          Main --jdbc list
          Main --jdbc close <number>
        """;

    private JdbcAccountCommands() {
    }

    static void run(String[] args) {
        if (args.length < 2) {
            throw new IllegalArgumentException(USAGE);
        }
        AccountService accounts = new AccountService(new JdbcAccountRepository(PostgresConnections.fromEnvironment()));
        switch (args[1]) {
            case "open" -> {
                requireLength(args, 6);
                BankAccount account = new DefaultAccountFactory().create(
                    AccountType.valueOf(args[2]), new AccountNumber(args[3]), args[4], Double.parseDouble(args[5])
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
