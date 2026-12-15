package bank.adapters.web;

import bank.BankService;
import bank.adapters.dto.TransactionDto;
import bank.adapters.dto.TransferRequestDto;
import bank.domain.AccountNotFoundException;
import bank.domain.AccountNumber;
import bank.domain.BlockedAccountException;
import bank.domain.InsufficientFundsException;
import bank.domain.InvalidAmountException;
import bank.domain.InvalidTransferException;
import bank.domain.TransferLimitExceededException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {
    private final BankService bank;

    public TransferController(BankService bank) {
        this.bank = bank;
    }

    @PostMapping
    public TransactionDto transfer(@Valid @RequestBody TransferRequestDto request) {
        try {
            return TransactionDto.fromDomain(bank.transfer(
                new AccountNumber(request.fromId()),
                new AccountNumber(request.toId()),
                request.amount()
            ));
        } catch (AccountNotFoundException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage());
        } catch (InsufficientFundsException | BlockedAccountException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, exception.getMessage());
        } catch (InvalidAmountException | InvalidTransferException | TransferLimitExceededException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }
}
