package ua.marketplace.subscription;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import ua.marketplace.common.money.Money;

/** Перерахунок при підвищенні пакета: кредит за невикористані дні і сума до списання. */
public final class PlanChangeCalculator {

    private PlanChangeCalculator() {
    }

    /** credit = round(pricePaid x remainingDays / totalDays), HALF_UP. */
    public static Money credit(Money pricePaid, LocalDate start, LocalDate end, LocalDate today) {
        if (end == null || pricePaid.isZero()) {
            return Money.ZERO;
        }
        long total = ChronoUnit.DAYS.between(start, end);
        if (total <= 0) {
            return Money.ZERO;
        }
        long remaining = Math.max(0, Math.min(total, ChronoUnit.DAYS.between(today, end)));
        return credit(pricePaid, remaining, total);
    }

    public static Money credit(Money pricePaid, long remainingDays, long totalDays) {
        BigDecimal value = pricePaid.amount().multiply(BigDecimal.valueOf(remainingDays))
            .divide(BigDecimal.valueOf(totalDays), 2, RoundingMode.HALF_UP);
        return Money.of(value);
    }

    /** charge = max(0, newPrice - credit). */
    public static Money charge(Money newPrice, Money credit) {
        return Money.max(Money.ZERO, newPrice.minus(credit));
    }
}
