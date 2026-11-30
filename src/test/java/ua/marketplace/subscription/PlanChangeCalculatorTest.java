package ua.marketplace.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.marketplace.common.money.Money;

class PlanChangeCalculatorTest {

    @ParameterizedTest
    @CsvSource({
        "2490.00, 15, 30, 5990.00, 1245.00, 4745.00",
        "2490.00, 30, 30, 5990.00, 2490.00, 3500.00",
        "2490.00, 0, 30, 5990.00, 0.00, 5990.00",
        "990.00, 10, 31, 2490.00, 319.35, 2170.65",
        "24900.00, 360, 365, 5990.00, 24558.90, 0.00"
    })
    void creditAndCharge(String paid, long remaining, long total, String newPrice, String credit, String charge) {
        Money c = PlanChangeCalculator.credit(Money.of(paid), remaining, total);

        assertThat(c).isEqualTo(Money.of(credit));
        assertThat(PlanChangeCalculator.charge(Money.of(newPrice), c)).isEqualTo(Money.of(charge));
    }

    @Test
    void creditFromDatesUsesRemainingDays() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate end = LocalDate.of(2026, 1, 31);

        assertThat(PlanChangeCalculator.credit(Money.of("2490.00"), start, end, LocalDate.of(2026, 1, 16)))
            .isEqualTo(Money.of("1245.00"));
        assertThat(PlanChangeCalculator.credit(Money.of("2490.00"), start, end, LocalDate.of(2026, 2, 5)))
            .isEqualTo(Money.ZERO);
        assertThat(PlanChangeCalculator.credit(Money.of("2490.00"), start, null, start)).isEqualTo(Money.ZERO);
    }

    @Test
    void chargeIsNeverNegative() {
        assertThat(PlanChangeCalculator.charge(Money.of("100.00"), Money.of("150.00"))).isEqualTo(Money.ZERO);
    }
}
