package bank.domain;

import java.math.BigDecimal;

public final class Money {
    private Money() {
    }

    public static BigDecimal requireCentPrecision(BigDecimal amount) {
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidAmountException("Amount must have at most two decimal places");
        }
        return amount;
    }
}
