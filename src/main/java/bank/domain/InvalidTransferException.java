package bank.domain;

public class InvalidTransferException extends IllegalArgumentException {
    public InvalidTransferException(String message) {
        super(message);
    }
}
