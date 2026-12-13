package bank.adapters.web;

import bank.BankService;
import bank.adapters.dto.AccountDto;
import bank.adapters.dto.CreateAccountRequest;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {
    private final BankService bank;

    public AccountController(BankService bank) {
        this.bank = bank;
    }

    @GetMapping
    public List<AccountDto> findAll() {
        return bank.sortedByNumber().stream()
            .map(AccountDto::fromDomain)
            .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountDto> findById(@PathVariable("id") String id) {
        AccountNumber number;
        try {
            number = new AccountNumber(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
        return ResponseEntity.of(Optional.ofNullable(bank.findAccount(number)).map(AccountDto::fromDomain));
    }

    @PostMapping
    public ResponseEntity<AccountDto> create(@Valid @RequestBody CreateAccountRequest request) {
        BankAccount account = bank.createAccount(request.type(), request.owner(), request.initialBalance());
        AccountDto result = AccountDto.fromDomain(account);
        URI location = URI.create("/api/accounts/" + result.number());
        return ResponseEntity.created(location).body(result);
    }
}
