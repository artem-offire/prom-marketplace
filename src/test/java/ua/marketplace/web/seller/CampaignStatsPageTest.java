package ua.marketplace.web.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.advertising.AdClick;
import ua.marketplace.advertising.AdClickRepository;
import ua.marketplace.advertising.AdImpression;
import ua.marketplace.advertising.AdImpressionRepository;
import ua.marketplace.advertising.CampaignService;
import ua.marketplace.advertising.ClickStatus;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class CampaignStatsPageTest {

    private final MockMvc mvc;
    private final TestFixtures fx;
    private final CampaignService campaignService;
    private final AdImpressionRepository impressionRepo;
    private final AdClickRepository clickRepo;
    private final Clock clock;

    CampaignStatsPageTest(MockMvc mvc, TestFixtures fx, CampaignService campaignService,
                          AdImpressionRepository impressionRepo, AdClickRepository clickRepo, Clock clock) {
        this.mvc = mvc;
        this.fx = fx;
        this.campaignService = campaignService;
        this.impressionRepo = impressionRepo;
        this.clickRepo = clickRepo;
        this.clock = clock;
    }

    @Test
    void campaignPageShowsCtrAndSpend() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        long product = fx.createProduct(seller, category, "Стат-сторінка-" + UUID.randomUUID(), "100.00");
        long campaign = fx.createCampaign(seller, "100.00");
        fx.bid(campaign, product, "3.00");
        long bid = campaignService.listBids(campaign).get(0).id();
        Instant now = Instant.now(clock);
        for (int i = 0; i < 100; i++) {
            UUID imp = impressionRepo.save(new AdImpression(bid, campaign, product, category, 1,
                new BigDecimal("1.0000"), Money.of("3.00"), "s", now)).getId();
            if (i < 3) {
                clickRepo.save(new AdClick(imp, "s", Money.of("3.00"), ClickStatus.CHARGED, null, now));
            } else if (i < 5) {
                clickRepo.save(new AdClick(imp, "s", Money.ZERO, ClickStatus.UNCHARGED_NO_FUNDS, null, now));
            }
        }

        String html = page(seller, campaign);

        assertThat(html).contains(Html.percent("5,00")).contains(Html.uah("9,00"))
            .contains("<caption>Покази, кліки, CTR і витрати кампанії")
            .contains("<th scope=\"col\" class=\"num\">CTR</th>")
            .contains("<td class=\"num\" data-test=\"impressions\">100</td>");
        assertThat(html).contains("data-test=\"bid-stats\"").contains(Html.uah("3,00"));
        Html.assertClean(html);
    }

    @Test
    void campaignWithoutImpressionsShowsZeroCtrAndDefaultQuality() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        long product = fx.createProduct(seller, category, "Нова-" + UUID.randomUUID(), "100.00");
        long campaign = fx.createCampaign(seller, "100.00");
        fx.bid(campaign, product, "2.00");

        String html = page(seller, campaign);

        assertThat(html).contains(Html.percent("0,00")).contains("Ще немає кліків")
            .contains("<td class=\"num\">0,50</td>")
            .contains("data-test=\"auction-explanation\"").contains("Фактична ціна").contains("Ставка");
    }

    @Test
    void periodFilterIsAccepted() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long campaign = fx.createCampaign(seller, "100.00");

        String html = Html.body(mvc.perform(get("/cabinet/" + seller + "/campaigns/" + campaign)
            .param("from", "2026-01-01").param("to", "2026-01-31")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("за обраний період").contains("value=\"2026-01-01\"");
    }

    private String page(long seller, long campaign) throws Exception {
        return Html.body(mvc.perform(get("/cabinet/" + seller + "/campaigns/" + campaign))
            .andExpect(status().isOk()).andReturn());
    }
}
