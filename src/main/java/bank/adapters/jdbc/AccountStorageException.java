package bank.adapters.jdbc;

public final class AccountStorageException extends RuntimeException {
    public AccountStorageException(String message) {
        super(message);
    }

    public AccountStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
