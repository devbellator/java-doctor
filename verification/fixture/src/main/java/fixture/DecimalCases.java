package fixture;

import java.math.BigDecimal;
import java.math.MathContext;

public class DecimalCases {
    void discarded(BigDecimal amount) {
        amount.add(BigDecimal.ONE); // expect DiscardedBigDecimalResult
        amount.subtract(BigDecimal.ONE); // expect DiscardedBigDecimalResult
        amount.multiply(BigDecimal.TEN); // expect DiscardedBigDecimalResult
    }

    BigDecimal used(BigDecimal amount) {
        amount = amount.add(BigDecimal.ONE);
        amount.multiply(BigDecimal.TEN, MathContext.DECIMAL32);
        return amount.subtract(BigDecimal.ONE);
    }

    void unrelated() {
        new MutableAmount().add(BigDecimal.ONE);
    }

    static class MutableAmount {
        void add(BigDecimal amount) { }
    }
}
