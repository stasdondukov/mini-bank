package bank.adapters.dto;

import bank.domain.AccountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateAccountRequest(
    @NotBlank @Size(max = 100) String owner,
    @NotNull AccountType type,
    @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal initialBalance
) {
}
