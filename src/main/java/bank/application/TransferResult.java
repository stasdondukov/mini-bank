package bank.application;

public record TransferResult(long requestId, TransferResultStatus status, String message) {
}
