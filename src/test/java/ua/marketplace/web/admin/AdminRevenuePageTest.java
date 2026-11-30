package ua.marketplace.web.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ua.marketplace.billing.AccountCodes.PLATFORM_CLEARING;
import static ua.marketplace.billing.AccountCodes.REVENUE_ADS;
import static ua.marketplace.billing.AccountCodes.REVENUE_COMMISSION;
import static ua.marketplace.billing.AccountCodes.REVENUE_PAYMENT_FEE;
import static ua.marketplace.billing.AccountCodes.REVENUE_SUBSCRIPTION;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.billing.LedgerService;
import ua.marketplace.billing.PostedTransaction;
import ua.marketplace.billing.Posting;
import ua.marketplace.billing.PostingLine;
import ua.marketplace.billing.TransactionType;
import ua.marketplace.common.money.Money;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;

@IntegrationTest
@AutoConfigureMockMvc
class AdminRevenuePageTest {

    private static final LocalDate DAY = LocalDate.of(1985, 6, 15);
    private static final LocalDate EMPTY_DAY = LocalDate.of(1985, 6, 20);

    private final MockMvc mvc;
    private final LedgerService ledger;
    private final JdbcTemplate jdbc;

    AdminRevenuePageTest(MockMvc mvc, LedgerService ledger, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.ledger = ledger;
        this.jdbc = jdbc;
    }

    @Test
    void reportShowsTotalAndCssBarsWithTextValues() throws Exception {
        post(REVENUE_SUBSCRIPTION, "2490.00");
        post(REVENUE_COMMISSION, "360.00");
        post(REVENUE_ADS, "100.00");
        post(REVENUE_PAYMENT_FEE, "70.00");

        String html = Html.body(mvc.perform(get("/admin/revenue").param("from", DAY.toString())
            .param("to", DAY.toString())).andExpect(status().isOk()).andReturn());

        assertThat(html).contains(Html.uah("3 020,00")).contains(Html.uah("2 490,00")).contains(Html.uah("360,00"))
            .contains("Тарифні пакети").contains("Комісія за онлайн-оплату")
            .contains("style=\"width: 100%\"").contains("data-test=\"revenue-chart\"")
            .doesNotContain("<script");
        Html.assertClean(html);
    }

    @Test
    void emptyPeriodShowsZero() throws Exception {
        String html = Html.body(mvc.perform(get("/admin/revenue").param("from", EMPTY_DAY.toString())
            .param("to", EMPTY_DAY.toString())).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("data-test=\"revenue-total\">" + Html.uah("0,00")).contains("style=\"width: 0%\"");
    }

    @Test
    void reportWithoutPeriodRenders() throws Exception {
        String html = Html.body(mvc.perform(get("/admin/revenue")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("за весь час").contains("Розподіл за джерелами");
    }

    private void post(String account, String amount) {
        PostedTransaction tx = ledger.post(new Posting(TransactionType.ADJUSTMENT, "TEST-ADMIN-REV-" + UUID.randomUUID(),
            "TEST", "1", "test", true, List.of(PostingLine.debit(PLATFORM_CLEARING, Money.of(amount)),
                PostingLine.credit(account, Money.of(amount)))));
        jdbc.update("update ledger_transaction set created_at = ? where id = ?",
            Timestamp.from(DAY.atTime(12, 0).atZone(ZoneId.of("Europe/Kyiv")).toInstant()), tx.transactionId());
    }
}
