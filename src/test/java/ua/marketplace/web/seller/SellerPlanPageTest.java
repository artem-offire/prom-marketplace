package ua.marketplace.web.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.subscription.BillingPeriod;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.subscription.SubscriptionService;
import ua.marketplace.subscription.dto.PlanChangeQuote;
import ua.marketplace.web.support.UiFormat;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class SellerPlanPageTest {

    private final MockMvc mvc;
    private final TestFixtures fx;
    private final SubscriptionService subscriptionService;
    private final UiFormat fmt;

    SellerPlanPageTest(MockMvc mvc, TestFixtures fx, SubscriptionService subscriptionService, UiFormat fmt) {
        this.mvc = mvc;
        this.fx = fx;
        this.subscriptionService = subscriptionService;
        this.fmt = fmt;
    }

    @Test
    void plansPageListsAllPlans() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.FREE);

        String html = Html.body(mvc.perform(get("/cabinet/" + seller + "/plan")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("FREE").contains("START").contains("PRO").contains("BUSINESS")
            .contains(Html.uah("990,00"));
        Html.assertClean(html);
    }

    @Test
    void purchaseFromFreeActivatesPlan() throws Exception {
        long seller = fx.registerSeller();
        fx.topUp(seller, "1000.00");

        mvc.perform(post("/cabinet/" + seller + "/plan/purchase").param("planCode", "START").param("period", "MONTHLY"))
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/cabinet/" + seller + "/plan"))
            .andExpect(flash().attributeExists("flashSuccess"));

        assertThat(subscriptionService.getActive(seller).planCode()).isEqualTo(PlanCode.START);
    }

    @Test
    void purchaseWithoutMoneyFlashesError() throws Exception {
        long seller = fx.registerSeller();

        mvc.perform(post("/cabinet/" + seller + "/plan/purchase").param("planCode", "START").param("period", "MONTHLY"))
            .andExpect(flash().attributeExists("flashError"));

        assertThat(subscriptionService.getActive(seller).planCode()).isEqualTo(PlanCode.FREE);
    }

    @Test
    void paidPlanPageOffersChangeButtons() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);

        String html = Html.body(mvc.perform(get("/cabinet/" + seller + "/plan")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("data-test=\"change-monthly\"")
            .contains("/cabinet/" + seller + "/plan/change?planCode=BUSINESS&amp;period=MONTHLY")
            .doesNotContain("disabled>Купити");
        Html.assertClean(html);
    }

    @Test
    void changePreviewShowsCreditAndCharge() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        PlanChangeQuote quote = subscriptionService.quoteChange(seller, PlanCode.BUSINESS, BillingPeriod.MONTHLY);

        String html = Html.body(mvc.perform(get("/cabinet/" + seller + "/plan/change")
            .param("planCode", "BUSINESS").param("period", "MONTHLY")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("Кредит за невикористані дні").contains("До списання")
            .contains(fmt.money(quote.credit())).contains(fmt.money(quote.charge()))
            .contains(Html.uah("5 990,00"));
        assertThat(quote.credit().add(quote.charge())).isEqualByComparingTo("5990.00");
        Html.assertClean(html);
    }

    @Test
    void confirmedUpgradeChangesPlan() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        fx.topUp(seller, "5990.00");

        mvc.perform(post("/cabinet/" + seller + "/plan/change").param("planCode", "BUSINESS").param("period", "MONTHLY"))
            .andExpect(redirectedUrl("/cabinet/" + seller + "/plan"))
            .andExpect(flash().attribute("flashSuccess", "Пакет змінено на BUSINESS"));

        assertThat(subscriptionService.getActive(seller).planCode()).isEqualTo(PlanCode.BUSINESS);
    }

    @Test
    void upgradeWithoutMoneyShowsErrorAndKeepsPlan() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);

        mvc.perform(post("/cabinet/" + seller + "/plan/change").param("planCode", "BUSINESS").param("period", "MONTHLY"))
            .andExpect(flash().attribute("flashError", "Недостатньо коштів на балансі"));

        assertThat(subscriptionService.getActive(seller).planCode()).isEqualTo(PlanCode.PRO);
    }

    @Test
    void downgradeIsScheduled() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);

        String preview = Html.body(mvc.perform(get("/cabinet/" + seller + "/plan/change")
            .param("planCode", "START").param("period", "MONTHLY")).andExpect(status().isOk()).andReturn());
        assertThat(preview).contains("data-test=\"deferred\"");

        mvc.perform(post("/cabinet/" + seller + "/plan/change").param("planCode", "START").param("period", "MONTHLY"))
            .andExpect(flash().attributeExists("flashSuccess"));

        assertThat(subscriptionService.getActive(seller).planCode()).isEqualTo(PlanCode.PRO);
        String html = Html.body(mvc.perform(get("/cabinet/" + seller + "/plan")).andExpect(status().isOk()).andReturn());
        assertThat(html).contains("Заплановано перехід на");
    }

    @Test
    void purchaseFromPaidPlanRedirectsToChangePreview() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);

        mvc.perform(post("/cabinet/" + seller + "/plan/purchase").param("planCode", "PRO").param("period", "MONTHLY"))
            .andExpect(redirectedUrl("/cabinet/" + seller + "/plan/change?planCode=PRO&period=MONTHLY"));
    }
}
