package ua.marketplace.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Доходи платформи за період (дати включно, null без обмеження): кредити мінус дебети REVENUE-рахунків. */
public record RevenueReportDto(LocalDate from, LocalDate to, List<Line> lines, BigDecimal total) {

    public record Line(String account, BigDecimal amount) {
    }
}
