package ua.marketplace.billing;

import static ua.marketplace.billing.AccountCodes.REVENUE_ADS;
import static ua.marketplace.billing.AccountCodes.REVENUE_COMMISSION;
import static ua.marketplace.billing.AccountCodes.REVENUE_PAYMENT_FEE;
import static ua.marketplace.billing.AccountCodes.REVENUE_SUBSCRIPTION;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.marketplace.billing.dto.RevenueReportDto;
import ua.marketplace.common.money.Money;

/** Звіт доходів за джерелами: агрегатний запит по проводках, без завантаження всіх записів. */
@Service
public class RevenueReportService {

    /** Порядок рядків звіту. */
    public static final List<String> ACCOUNTS =
        List.of(REVENUE_SUBSCRIPTION, REVENUE_ADS, REVENUE_COMMISSION, REVENUE_PAYMENT_FEE);

    private static final Instant FAR_FUTURE = Instant.parse("9999-12-31T00:00:00Z");

    private static final String SQL = """
        select a.code as code,
               sum(case when e.direction = 'CREDIT' then e.amount else -e.amount end) as amount
        from ledger_entry e
        join ledger_account a on a.id = e.account_id
        join ledger_transaction t on t.id = e.transaction_id
        where a.code in (:codes) and t.created_at >= :from and t.created_at < :to
        group by a.code
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    public RevenueReportService(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RevenueReportDto revenue(LocalDate from, LocalDate to) {
        Instant start = from == null ? Instant.EPOCH : from.atStartOfDay(clock.getZone()).toInstant();
        Instant end = to == null ? FAR_FUTURE : to.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        MapSqlParameterSource params = new MapSqlParameterSource()
            .addValue("codes", ACCOUNTS)
            .addValue("from", Timestamp.from(start))
            .addValue("to", Timestamp.from(end));
        Map<String, BigDecimal> sums = new HashMap<>();
        jdbc.query(SQL, params, rs -> {
            sums.put(rs.getString("code"), rs.getBigDecimal("amount"));
        });
        List<RevenueReportDto.Line> lines = new ArrayList<>();
        Money total = Money.ZERO;
        for (String code : ACCOUNTS) {
            Money amount = Money.of(sums.getOrDefault(code, BigDecimal.ZERO));
            lines.add(new RevenueReportDto.Line(code, amount.amount()));
            total = total.plus(amount);
        }
        return new RevenueReportDto(from, to, lines, total.amount());
    }
}
