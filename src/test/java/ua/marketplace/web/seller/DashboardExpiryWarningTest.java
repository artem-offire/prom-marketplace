package ua.marketplace.web.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.subscription.SubscriptionService;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class DashboardExpiryWarningTest {

    private final MockMvc mvc;
    private final TestFixtures fx;
    private final SubscriptionService subscriptionService;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    DashboardExpiryWarningTest(MockMvc mvc, TestFixtures fx, SubscriptionService subscriptionService,
                               JdbcTemplate jdbc, Clock clock) {
        this.mvc = mvc;
        this.fx = fx;
        this.subscriptionService = subscriptionService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Test
    void warningShownWhenPlanEndsWithinThreeDays() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        LocalDate end = LocalDate.now(clock).plusDays(3);
        moveEndDate(seller, end);

        String html = dashboard(seller);

        assertThat(html).contains("data-test=\"plan-expiry-warning\"")
            .contains("Пакет завершується <span>" + end.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) + "</span>");
        Html.assertClean(html);
    }

    @Test
    void noWarningWhenMoreThanThreeDaysLeft() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        moveEndDate(seller, LocalDate.now(clock).plusDays(4));

        assertThat(dashboard(seller)).doesNotContain("plan-expiry-warning");
    }

    @Test
    void noWarningOnFreePlan() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.FREE);

        assertThat(dashboard(seller)).doesNotContain("plan-expiry-warning");
    }

    private void moveEndDate(long seller, LocalDate end) {
        long id = subscriptionService.getActive(seller).id();
        jdbc.update("update subscription set end_date = ? where id = ?", java.sql.Date.valueOf(end), id);
    }

    private String dashboard(long seller) throws Exception {
        return Html.body(mvc.perform(get("/cabinet/" + seller)).andExpect(status().isOk()).andReturn());
    }
}
