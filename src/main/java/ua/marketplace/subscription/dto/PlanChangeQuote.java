package ua.marketplace.subscription.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import ua.marketplace.subscription.BillingPeriod;
import ua.marketplace.subscription.PlanCode;

/**
 * Розрахунок зміни пакета. deferred = true: зниження, застосовується з effectiveDate без списання.
 */
public record PlanChangeQuote(PlanCode currentPlan, PlanCode planCode, BillingPeriod period, BigDecimal newPrice,
                              BigDecimal credit, BigDecimal charge, boolean deferred, LocalDate effectiveDate) {
}
