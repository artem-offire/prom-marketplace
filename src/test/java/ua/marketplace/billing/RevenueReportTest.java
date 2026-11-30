package ua.marketplace.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.marketplace.billing.AccountCodes.PLATFORM_CLEARING;
import static ua.marketplace.billing.AccountCodes.REVENUE_ADS;
import static ua.marketplace.billing.AccountCodes.REVENUE_COMMISSION;
import static ua.marketplace.billing.AccountCodes.REVENUE_PAYMENT_FEE;
import static ua.marketplace.billing.AccountCodes.REVENUE_SUBSCRIPTION;
import static ua.marketplace.billing.AccountCodes.sellerBalance;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import ua.marketplace.billing.dto.RevenueReportDto;
import ua.marketplace.common.money.Money;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

/**
 * Проводки переносяться в окремий день минулого (унікальний для тесту), щоб звіт за цей день
 * не залежав від інших тестів у спільній базі.
 */
@IntegrationTest
class RevenueReportTest {

    private final RevenueReportService reportService;
    private final LedgerService ledger;
    private final JdbcTemplate jdbc;
    private final TestFixtures fx;

    RevenueReportTest(RevenueReportService reportService, LedgerService ledger, JdbcTemplate jdbc, TestFixtures fx) {
        this.reportService = reportService;
        this.ledger = ledger;
        this.jdbc = jdbc;
        this.fx = fx;
    }

    @Test
    void totalsBySourceForPeriod() {
        LocalDate day = isolatedDay();
        long s = fx.registerSeller();
        revenue(day, s, TransactionType.SUBSCRIPTION_CHARGE, REVENUE_SUBSCRIPTION, "2490.00");
        revenue(day, s, TransactionType.AD_CLICK_CHARGE, REVENUE_ADS, "360.00");
        revenue(day, s, TransactionType.ORDER_COMMISSION, REVENUE_COMMISSION, "100.00");
        paymentFee(day, "70.00");

        RevenueReportDto report = reportService.revenue(day, day);

        assertThat(report.total()).isEqualByComparingTo("3020.00");
        assertThat(byAccount(report)).containsEntry(REVENUE_SUBSCRIPTION, "2490.00")
            .containsEntry(REVENUE_ADS, "360.00").containsEntry(REVENUE_COMMISSION, "100.00")
            .containsEntry(REVENUE_PAYMENT_FEE, "70.00");
        assertThat(report.lines()).extracting(RevenueReportDto.Line::account).containsExactly(
            REVENUE_SUBSCRIPTION, REVENUE_ADS, REVENUE_COMMISSION, REVENUE_PAYMENT_FEE);
    }

    @Test
    void commissionRefundReducesCommissionRevenue() {
        LocalDate day = isolatedDay();
        long s = fx.registerSeller();
        revenue(day, s, TransactionType.ORDER_COMMISSION, REVENUE_COMMISSION, "100.00");
        PostedTransaction refund = ledger.post(new Posting(TransactionType.ORDER_COMMISSION_REFUND,
            "TEST-REFUND-" + UUID.randomUUID(), "TEST", "1", "test", true,
            List.of(PostingLine.debit(REVENUE_COMMISSION, Money.of("30.00")),
                PostingLine.credit(sellerBalance(s), Money.of("30.00")))));
        moveTo(day, refund);

        RevenueReportDto report = reportService.revenue(day, day);

        assertThat(byAccount(report)).containsEntry(REVENUE_COMMISSION, "70.00");
        assertThat(report.total()).isEqualByComparingTo("70.00");
    }

    @Test
    void emptyPeriodGivesZeros() {
        LocalDate day = isolatedDay();

        RevenueReportDto report = reportService.revenue(day, day);

        assertThat(report.total()).isEqualByComparingTo("0.00");
        assertThat(report.lines()).hasSize(4).allSatisfy(l -> assertThat(l.amount()).isEqualByComparingTo("0.00"));
    }

    @Test
    void periodBoundariesAreInclusiveDates() {
        LocalDate day = isolatedDay();
        long s = fx.registerSeller();
        revenue(day, s, TransactionType.AD_CLICK_CHARGE, REVENUE_ADS, "10.00");
        revenue(day.plusDays(1), s, TransactionType.AD_CLICK_CHARGE, REVENUE_ADS, "5.00");

        assertThat(reportService.revenue(day, day).total()).isEqualByComparingTo("10.00");
        assertThat(reportService.revenue(day, day.plusDays(1)).total()).isEqualByComparingTo("15.00");
        assertThat(reportService.revenue(day.plusDays(1), day.plusDays(1)).total()).isEqualByComparingTo("5.00");
    }

    private static LocalDate isolatedDay() {
        return LocalDate.of(1990, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(0, 9000) * 2L);
    }

    private void revenue(LocalDate day, long seller, TransactionType type, String account, String amount) {
        PostedTransaction tx = ledger.post(new Posting(type, "TEST-REV-" + UUID.randomUUID(), "TEST", "1", "test",
            true, List.of(PostingLine.debit(sellerBalance(seller), Money.of(amount)),
                PostingLine.credit(account, Money.of(amount)))));
        moveTo(day, tx);
    }

    private void paymentFee(LocalDate day, String amount) {
        PostedTransaction tx = ledger.post(new Posting(TransactionType.ONLINE_PAYMENT_CAPTURE,
            "TEST-FEE-" + UUID.randomUUID(), "TEST", "1", "test", true,
            List.of(PostingLine.debit(PLATFORM_CLEARING, Money.of(amount)),
                PostingLine.credit(REVENUE_PAYMENT_FEE, Money.of(amount)))));
        moveTo(day, tx);
    }

    private void moveTo(LocalDate day, PostedTransaction tx) {
        Timestamp at = Timestamp.from(day.atTime(12, 0).atZone(ZoneId.of("Europe/Kyiv")).toInstant());
        jdbc.update("update ledger_transaction set created_at = ? where id = ?", at, tx.transactionId());
    }

    private static Map<String, String> byAccount(RevenueReportDto report) {
        return report.lines().stream().collect(Collectors.toMap(RevenueReportDto.Line::account,
            l -> l.amount().setScale(2).toPlainString()));
    }
}
