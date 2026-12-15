package bank.domain;

public class AccountNotFoundException extends InvalidTransferException {
    public AccountNotFoundException(String message) {
        super(message);
    }
}
