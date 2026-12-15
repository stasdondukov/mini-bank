package bank.adapters.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

public record TransferRequestDto(
    @NotBlank @Pattern(regexp = "[0-9]{10}") String fromId,
    @NotBlank @Pattern(regexp = "[0-9]{10}") String toId,
    @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount
) {
}
