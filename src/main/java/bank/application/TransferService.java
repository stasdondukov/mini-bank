package bank.application;

import bank.application.annotation.Audited;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.BlockedAccountException;
import bank.domain.CommissionPolicy;
import bank.domain.InvalidAmountException;
import bank.domain.InvalidTransferException;
import bank.domain.Money;
import bank.domain.Transaction;
import bank.domain.TransactionStatus;
import bank.domain.TransactionType;
import bank.domain.TransferLimitExceededException;
import bank.ports.NotificationService;
import bank.ports.TransferUnitOfWork;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

@Audited
public class TransferService {
    private static final BigDecimal TRANSFER_LIMIT = BigDecimal.valueOf(50_000);
    private static final System.Logger LOGGER = System.getLogger(TransferService.class.getName());

    private final CommissionPolicy commissionPolicy;
    private final TransferEventPublisher events;
    private final BlockedAccountRegistry blockedAccounts;
    private final TransactionJournal journal;
    private final TransferUnitOfWork unitOfWork;

    public TransferService(CommissionPolicy commissionPolicy, NotificationService notificationService,
                           BlockedAccountRegistry blockedAccounts, TransactionJournal journal) {
        this(commissionPolicy, new TransferEventPublisher(), blockedAccounts, journal);
        events.subscribe(new TransferNotificationListener(notificationService));
    }

    public TransferService(CommissionPolicy commissionPolicy, TransferEventPublisher events,
                           BlockedAccountRegistry blockedAccounts, TransactionJournal journal) {
        this(commissionPolicy, events, blockedAccounts, Objects.requireNonNull(journal), null);
    }

    public TransferService(CommissionPolicy commissionPolicy, TransferEventPublisher events,
                           BlockedAccountRegistry blockedAccounts, TransferUnitOfWork unitOfWork) {
        this(commissionPolicy, events, blockedAccounts, null, Objects.requireNonNull(unitOfWork));
    }

    private TransferService(CommissionPolicy commissionPolicy, TransferEventPublisher events,
                           BlockedAccountRegistry blockedAccounts, TransactionJournal journal,
                           TransferUnitOfWork unitOfWork) {
        this.commissionPolicy = commissionPolicy;
        this.events = events;
        this.blockedAccounts = blockedAccounts;
        this.journal = journal;
        this.unitOfWork = unitOfWork;
    }

    public boolean usesUnitOfWork() {
        return unitOfWork != null;
    }

    public boolean isAccountBlocked(AccountNumber number) {
        return blockedAccounts.isBlocked(number);
    }

    public void transfer(BankAccount from, BankAccount to, double amount) {
        if (journal == null) {
            throw new IllegalStateException("Transfer accounts by number when using persistent storage");
        }
        BigDecimal decimal = decimalAmount(amount);
        validateTransfer(from, to, decimal);
        from.transferTo(to, amount, commissionPolicy.calculate(amount));
        events.publish(recordSuccess(from.getNumber(), to.getNumber(), decimal));
    }

    public Transaction transfer(BankAccount from, BankAccount to, BigDecimal amount) {
        if (journal == null) {
            throw new IllegalStateException("Transfer accounts by number when using persistent storage");
        }
        Money.requireCentPrecision(amount);
        validateTransfer(from, to, amount);
        from.transferTo(to, amount, commissionFor(amount));
        return publishSuccess(recordSuccess(from.getNumber(), to.getNumber(), amount));
    }

    public void transfer(AccountNumber from, AccountNumber to, double amount) {
        transfer(from, to, decimalAmount(amount));
    }

    public Transaction transfer(AccountNumber from, AccountNumber to, BigDecimal amount) {
        Objects.requireNonNull(from);
        Objects.requireNonNull(to);
        if (unitOfWork == null) {
            throw new IllegalStateException("Transfer unit of work is not configured");
        }
        Money.requireCentPrecision(amount);
        Transaction transaction = unitOfWork.execute(from, to, amount, (source, destination) -> {
            validateTransfer(source, destination, amount);
            source.transferTo(destination, amount, commissionFor(amount));
        });
        return publishSuccess(transaction);
    }

    private BigDecimal commissionFor(BigDecimal amount) {
        double commission = commissionPolicy.calculate(amount.doubleValue());
        if (!Double.isFinite(commission) || commission < 0) {
            throw new InvalidAmountException("Commission must be finite and non-negative");
        }
        return BigDecimal.valueOf(commission).setScale(2, RoundingMode.HALF_UP);
    }

    private Transaction publishSuccess(Transaction transaction) {
        try {
            events.publish(transaction);
        } catch (RuntimeException failure) {
            LOGGER.log(System.Logger.Level.WARNING, "Transfer completed but a listener failed", failure);
        }
        return transaction;
    }

    private static BigDecimal decimalAmount(double amount) {
        if (!Double.isFinite(amount)) {
            throw new InvalidAmountException("Transfer amount must be positive");
        }
        return BigDecimal.valueOf(amount);
    }

    private void validateTransfer(BankAccount from, BankAccount to, BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new InvalidAmountException("Transfer amount must be positive");
        }
        if (from.equals(to)) {
            throw new InvalidTransferException("Cannot transfer to the same account");
        }
        if (amount.compareTo(TRANSFER_LIMIT) > 0) {
            throw new TransferLimitExceededException("Transfer limit exceeded");
        }
        if (isAccountBlocked(from.getNumber())) {
            throw new BlockedAccountException("Source account is blocked");
        }
    }

    private Transaction recordSuccess(AccountNumber from, AccountNumber to, BigDecimal amount) {
        synchronized (journal) {
            Transaction transaction = new Transaction(
                journal.size() + 1L,
                TransactionType.TRANSFER,
                from,
                to,
                amount,
                TransactionStatus.SUCCESS,
                null
            );
            journal.add(transaction);
            return transaction;
        }
    }
}
